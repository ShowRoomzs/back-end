-- 약관 동의 버전 기록(2026-11-26 통합 요청 C1 · C2).
--
-- 소비자 가입 · 브랜드 가입 · 크리에이터 신청이 불리언만 저장해 어드민이 가입일로 버전을 추정했다. 동의 시점에 시행 중인 문서 id · 버전을
-- 서버가 골라 행으로 남긴다(고치지 않는다 — 동의를 바꾸면 새 행). 시행 중인 문서가 없으면 문서 · 버전 칸은 비어 있다.
-- member_id: target USER · INFLUENCER = users.user_id, BRAND = seller.seller_id.
CREATE TABLE `terms_consent` (
    `terms_consent_id`  BIGINT       NOT NULL AUTO_INCREMENT,
    `target`            VARCHAR(32)  NOT NULL COMMENT 'USER · BRAND · INFLUENCER — 동의한 사람의 집단',
    `member_id`         BIGINT       NOT NULL,
    `context`           VARCHAR(32)  NOT NULL COMMENT 'USER_SIGNUP · BRAND_SIGNUP · CREATOR_APPLICATION · MARKETING_SETTING',
    `context_ref_id`    BIGINT       NULL COMMENT '크리에이터 신청 = creator_application_id',
    `terms_type`        VARCHAR(32)  NOT NULL COMMENT 'TERMS_OF_SERVICE · PRIVACY_POLICY · MARKETING_CONSENT · OPERATION_POLICY',
    `terms_document_id` BIGINT       NULL,
    `terms_version_id`  BIGINT       NULL,
    `version_number`    VARCHAR(20)  NULL COMMENT '접두 v 없는 버전 번호(동의 시점 값)',
    `terms_name`        VARCHAR(100) NULL COMMENT '문서 이름(동의 시점 값)',
    `agreed`            BIT(1)       NOT NULL COMMENT '1 = 동의 · 0 = 미동의(선택) 또는 철회',
    `agreed_at`         DATETIME(6)  NOT NULL,
    `created_at`        DATETIME(6)  NULL,
    `modified_at`       DATETIME(6)  NULL,
    PRIMARY KEY (`terms_consent_id`),
    KEY `idx_terms_consent_member` (`target`, `member_id`, `terms_type`),
    KEY `idx_terms_consent_context` (`context`, `context_ref_id`),
    CONSTRAINT `fk_terms_consent_version` FOREIGN KEY (`terms_version_id`) REFERENCES `terms_version` (`terms_version_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 크리에이터 신청 동의는 소비자 계정 동의(users 동의 열)와 따로 둔다(C1). 이전 신청은 비어 있다. 반려 정보 파기 때 함께 지운다.
ALTER TABLE creator_application
    ADD COLUMN agree_terms_of_service BIT(1) NULL COMMENT '신청 동의 — 서비스 이용약관',
    ADD COLUMN agree_operation_policy BIT(1) NULL COMMENT '신청 동의 — 서비스 운영정책',
    ADD COLUMN agree_privacy_policy   BIT(1) NULL COMMENT '신청 동의 — 개인정보 수집 · 이용',
    ADD COLUMN agree_marketing        BIT(1) NULL COMMENT '신청 동의 — 마케팅 목적 개인정보 수집 · 이용(선택)';
