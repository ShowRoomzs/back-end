-- 쇼룸 스튜디오 개편정리 업데이트(2026-12-10) — 과세유형 · 정산별 증빙 유형 · 현금영수증 · 원천징수 분리 저장 · 정산 정보 변경 요청 ·
-- 소통 스레드 자동 안내.

-- ── 2-1 과세유형 ───────────────────────────────────────────────────────
-- 사업자 인플루언서만 값이 있다(비사업자 NULL). 인플루언서가 직접 고르고 운영팀이 홈택스로 확인한다(국세청 상태조회 API 쓰지 않음).
-- 기존 사업자는 NULL 이다 — 증빙 판정은 NULL 을 일반과세자(세금계산서)로 읽어 지금 동작을 유지한다.
ALTER TABLE creator
    ADD COLUMN tax_type                VARCHAR(24)  NULL COMMENT 'GENERAL, SIMPLIFIED_INVOICE, SIMPLIFIED_RECEIPT — 사업자만',
    ADD COLUMN tax_type_status         VARCHAR(16)  NULL COMMENT 'PENDING, VERIFIED, REJECTED — 운영팀 홈택스 확인',
    ADD COLUMN tax_type_verified_at    DATETIME(6)  NULL COMMENT '운영팀 확인(승인) 시각',
    ADD COLUMN tax_type_reject_note    VARCHAR(500) NULL COMMENT '확인 반려 사유',
    ADD COLUMN tax_type_effective_from DATE         NULL COMMENT '변경 요청 승인으로 바뀐 과세유형의 적용 시작일(KST)';

-- ── 2-2 정산별 증빙 유형 · 원천징수 분리 ────────────────────────────────
-- evidence_type · creator_tax_type 은 생성 때 잠정값을 적고 확정 때 그 시점의 승인된 값으로 다시 스냅샷한다(이후 변경은 그 정산에 영향 없음).
-- 원천징수는 소득세 · 지방소득세를 각각 절사해 따로 저장한다. withholding_amount 는 두 값의 합으로 남긴다.
ALTER TABLE settlement
    ADD COLUMN creator_tax_type          VARCHAR(24) NULL COMMENT '확정 시점 과세유형 스냅샷 — 사업자만' AFTER creator_business_type,
    ADD COLUMN evidence_type             VARCHAR(16) NOT NULL DEFAULT 'WITHHOLDING' COMMENT 'WITHHOLDING, TAX_INVOICE, CASH_RECEIPT' AFTER creator_tax_type,
    ADD COLUMN tax_profile_snapshot_at   DATETIME(6) NULL COMMENT '확정 시점 스냅샷 시각 — NULL 이면 생성 시점 잠정값' AFTER evidence_type,
    ADD COLUMN withholding_income_amount BIGINT      NOT NULL DEFAULT 0 COMMENT '원천징수 소득세 = floor(차감 후 리워드 × 3%)' AFTER withholding_amount,
    ADD COLUMN withholding_local_amount  BIGINT      NOT NULL DEFAULT 0 COMMENT '원천징수 지방소득세 = floor(차감 후 리워드 × 0.3%)' AFTER withholding_income_amount,
    ADD COLUMN withholding_agent         VARCHAR(16) NULL COMMENT '원천징수의무자 — BRAND(소득세법 127조②) · 비사업자만' AFTER withholding_local_amount;

UPDATE settlement
SET evidence_type = CASE WHEN creator_business_type = 'BUSINESS' THEN 'TAX_INVOICE' ELSE 'WITHHOLDING' END;

-- 기존 행 — 소득세는 저장된 요율로 다시 절사하고 지방소득세는 합계에서 뺀다(영수증 · 신고 자료가 쓰던 식 그대로).
UPDATE settlement
SET withholding_income_amount = FLOOR(GREATEST(reward_amount - reward_clawback_amount, 0) * withholding_income_rate),
    withholding_local_amount  = withholding_amount
        - FLOOR(GREATEST(reward_amount - reward_clawback_amount, 0) * withholding_income_rate),
    withholding_agent         = 'BRAND'
WHERE creator_business_type = 'INDIVIDUAL';

-- ── 2-2 현금영수증(간이과세자 · 세금계산서 발급 불가) ────────────────────
-- 문서 유형 CREATOR_CASH_RECEIPT 행을 쓴다. 확인 주체는 브랜드(운영팀 아님)이고, 제출 + 2영업일이 지나도 반려가 없으면 자동 확인한다.
ALTER TABLE settlement_tax_document
    MODIFY COLUMN `type`   VARCHAR(32)  NOT NULL COMMENT 'WITHHOLDING_RECEIPT, CREATOR_TAX_INVOICE, CREATOR_CASH_RECEIPT, BRAND_TAX_INVOICE, BRAND_TAX_INVOICE_CREDIT',
    ADD COLUMN `confirmed_by`    VARCHAR(8)  NULL COMMENT 'CREATOR_CASH_RECEIPT 확인 주체 — BRAND, AUTO' AFTER `verified_by`,
    ADD COLUMN `auto_confirm_at` DATETIME(6) NULL COMMENT 'CREATOR_CASH_RECEIPT 자동 확인 시각 = 제출일 + 2영업일 끝' AFTER `confirmed_by`,
    ADD KEY `idx_settlement_tax_document_auto_confirm` (`type`, `status`, `auto_confirm_at`);

-- ── 2-3 정산 정보 변경 요청 ─────────────────────────────────────────────
-- 열린 요청은 인플루언서당 「사업자 여부 · 과세유형」 1건 + 「계좌 변경」 1건 — 계좌 변경은 병행할 수 있다(V203 의 1건 제약을 둘로 나눈다).
-- 생성 컬럼은 CASE 로 쓴다(V96 — Flyway MySQL 파서가 IF( 를 조건 구문으로 오인한다).
ALTER TABLE brand_change_request
    DROP INDEX uk_brand_change_request_creator_pending,
    DROP COLUMN creator_pending_key;

ALTER TABLE brand_change_request
    MODIFY COLUMN `type` VARCHAR(20) NOT NULL COMMENT 'BUSINESS_INFO, SETTLEMENT_ACCOUNT, TO_BUSINESS, TO_INDIVIDUAL, CREATOR_ACCOUNT, CREATOR_TAX_TYPE',
    ADD COLUMN creator_pending_key VARCHAR(32) GENERATED ALWAYS AS (
        CASE WHEN `status` = 'PENDING' AND `creator_id` IS NOT NULL
             THEN CONCAT(`creator_id`, CASE WHEN `type` = 'CREATOR_ACCOUNT' THEN ':ACCOUNT' ELSE ':PROFILE' END)
             ELSE NULL END) STORED,
    ADD UNIQUE KEY uk_brand_change_request_creator_pending (creator_pending_key);

-- ── 2-4 소통 스레드 자동 안내 ──────────────────────────────────────────
-- 시스템 메시지에 이벤트 코드 · 할 일 여부를 붙인다. 링크 대상은 기존 ref_type · ref_id(CONTRACT · GROUP_BUY · SETTLEMENT)를 쓴다.
-- actionable 기본값 1 — 기존 메시지는 지금처럼 모두 안 읽음 수에 들어간다.
ALTER TABLE `message`
    ADD COLUMN `event_code` VARCHAR(40) NULL COMMENT '스레드 자동 안내 이벤트(ThreadEventCode)' AFTER `card_type`,
    ADD COLUMN `actionable` BIT         NOT NULL DEFAULT 1 COMMENT '0 이면 안 읽음 수 · 알림에서 뺀다(할 일 없는 안내)' AFTER `event_code`;
