-- 공구 전용 링크 제안을 연락처로 수락(69 계획 3-9 · 요청서 AK-93 · 94). 이름 · 번호 · 아이디는 암호문만 둔다. 같은 번호 찾기는 HMAC.
-- 수락한 날부터 6개월 뒤 행째 지운다(ProposalContactPurgeScheduler) — 지운 수는 proposal.purged_contact_count.
CREATE TABLE `proposal_contact` (
    `contact_id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `proposal_id`           BIGINT       NOT NULL,
    `market_id`             BIGINT       NOT NULL,
    `snapshot_id`           BIGINT       NOT NULL COMMENT '수락한 때 링크의 사본',
    `name_enc`              VARCHAR(512) NOT NULL COMMENT '이름(암호문)',
    `phone_enc`             VARCHAR(255) NOT NULL COMMENT '휴대폰 번호(암호문)',
    `instagram_id_enc`      VARCHAR(255) NOT NULL COMMENT '인스타그램 아이디(암호문)',
    `phone_hash`            VARCHAR(64)  NOT NULL COMMENT '번호 HMAC — 같은 번호 한 줄',
    `privacy_agreed_at`     DATETIME(6)  NOT NULL COMMENT '개인정보 수집 · 이용 동의',
    `third_party_agreed_at` DATETIME(6)  NOT NULL COMMENT '제3자 제공 동의',
    `consent_version`       VARCHAR(20)  NOT NULL COMMENT '동의 글의 판 번호',
    `accepted_at`           DATETIME(6)  NOT NULL,
    `purge_at`              DATETIME(6)  NOT NULL COMMENT '지울 때 — 수락 + 6개월',
    PRIMARY KEY (`contact_id`),
    UNIQUE KEY `uk_proposal_contact_phone` (`proposal_id`, `phone_hash`),
    KEY `idx_proposal_contact_market` (`market_id`),
    KEY `idx_proposal_contact_purge` (`purge_at`),
    CONSTRAINT `fk_proposal_contact_proposal` FOREIGN KEY (`proposal_id`) REFERENCES `proposal` (`proposal_id`),
    CONSTRAINT `fk_proposal_contact_snapshot` FOREIGN KEY (`snapshot_id`) REFERENCES `proposal_snapshot` (`snapshot_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
