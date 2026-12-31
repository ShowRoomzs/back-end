-- 개발전달 1226 2단계 — 탈퇴 회원 5년 분리 보관(AF-1) · 탈퇴한 인플루언서의 게시물 비공개(AF-16) · 수수료 세금계산서 금액(AI-6).

-- 1. 분리 보관소. 값(payload_enc)은 암호문 JSON 한 덩어리이고 읽는 API 가 없다.
CREATE TABLE `withdrawn_member_archive` (
    `archive_id`     BIGINT      NOT NULL AUTO_INCREMENT,
    `member_type`    VARCHAR(16) NOT NULL COMMENT 'BRAND = market_id, CREATOR = creator_id',
    `member_id`      BIGINT      NOT NULL,
    `payload_enc`    TEXT        NULL     COMMENT '사업자 · 정산 정보 암호문 — 이 기능 전에 탈퇴한 회원은 NULL',
    `file_urls`      TEXT        NULL     COMMENT '서류 원본 주소(줄바꿈 구분) — 파기 때 원본까지 지운다',
    `withdrawn_at`   DATETIME(6) NOT NULL,
    `purge_due_date` DATE        NOT NULL COMMENT '탈퇴 승인일 + 5년',
    `purged_at`      DATETIME(6) NULL,
    PRIMARY KEY (`archive_id`),
    KEY `idx_withdrawn_member_archive_member` (`member_type`, `member_id`),
    KEY `idx_withdrawn_member_archive_due` (`member_type`, `purged_at`, `purge_due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 이미 탈퇴한 브랜드 — 값은 승인 때 지워졌다. 지급 기록에 남은 계좌를 5년 뒤 지우도록 행만 만든다.
INSERT INTO `withdrawn_member_archive` (`member_type`, `member_id`, `withdrawn_at`, `purge_due_date`)
SELECT 'BRAND', r.`market_id`, MAX(r.`processed_at`), DATE_ADD(DATE(MAX(r.`processed_at`)), INTERVAL 5 YEAR)
  FROM `brand_withdrawal_request` r
 WHERE r.`status` = 'APPROVED' AND r.`processed_at` IS NOT NULL
 GROUP BY r.`market_id`;

-- 2. 인플루언서 업무 이메일은 탈퇴 승인 때 파기한다 — 이미 탈퇴한 회원의 업무 이메일 · 프로필도 지금 지운다.
ALTER TABLE `creator` MODIFY COLUMN `business_email` VARCHAR(512) NULL COMMENT '업무용 이메일(탈퇴하면 파기)';
UPDATE `creator` SET `business_email` = NULL, `profile_image_url` = NULL, `introduction` = NULL WHERE `status` = 'WITHDRAWN';

-- 3. 탈퇴한 인플루언서의 게시중 게시물 → 비공개.
UPDATE `post` p JOIN `creator` c ON c.`creator_id` = p.`creator_id`
   SET p.`status` = 'PRIVATE'
 WHERE c.`status` = 'WITHDRAWN' AND p.`status` = 'PUBLISHED';

-- 4. 아직 발행하지 않은 SHOWROOMZ 세금계산서 — 리워드가 아니라 수수료(플랫폼 + 결제 · 부가세 포함)로 다시 계산한다. 발행한 것은 두고,
--    수수료가 0원이면 발행할 것이 없으므로 행을 지운다(확정 때 만들지 않는 규칙과 같다).
UPDATE `settlement_tax_document` d JOIN `settlement` s ON s.`settlement_id` = d.`settlement_id`
   SET d.`supply_amount` = FLOOR((s.`platform_fee_amount` + s.`pg_fee_amount`) * 10 / 11),
       d.`vat_amount`    = (s.`platform_fee_amount` + s.`pg_fee_amount`)
                           - FLOOR((s.`platform_fee_amount` + s.`pg_fee_amount`) * 10 / 11),
       d.`total_amount`  = s.`platform_fee_amount` + s.`pg_fee_amount`
 WHERE d.`type` = 'BRAND_TAX_INVOICE' AND d.`status` = 'PENDING_ISSUE';
DELETE d FROM `settlement_tax_document` d
 WHERE d.`type` = 'BRAND_TAX_INVOICE' AND d.`status` = 'PENDING_ISSUE' AND d.`total_amount` = 0;
