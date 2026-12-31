-- 원천세 신고 자료 · 원천징수영수증 받기 전 비밀번호 다시 확인(68 계획 3-3 · 요청서 AI-32 ② · AI-35 · 결정 7-41).
-- 판매자마다 한 줄 — 틀린 횟수 · 잠금 · 5분짜리 확인 토큰의 해시.
CREATE TABLE `seller_password_confirmation`
(
    `seller_id`        BIGINT      NOT NULL COMMENT 'SELLER.SELLER_ID',
    `fail_count`       INT         NOT NULL DEFAULT 0 COMMENT '연속으로 틀린 횟수 — 5번이면 잠그고 0으로',
    `locked_until`     DATETIME(6) NULL COMMENT '이 시각까지 확인을 받지 않는다(10분)',
    `token_hash`       CHAR(64)    NULL COMMENT '확인 토큰 SHA-256(hex) — 원문은 저장하지 않는다',
    `token_expires_at` DATETIME(6) NULL COMMENT '토큰이 끝나는 시각(5분)',
    `modified_at`      DATETIME(6) NOT NULL,
    PRIMARY KEY (`seller_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='판매자 비밀번호 다시 확인 — 주민등록번호가 든 파일을 받기 전';

-- 주민등록번호가 든 파일을 브랜드가 받은 기록 — 받은 사람 · 시각 · IP. 2년 이상 둔다(지우는 배치 없음).
CREATE TABLE `tax_document_download_log`
(
    `log_id`        BIGINT      NOT NULL AUTO_INCREMENT,
    `market_id`     BIGINT      NOT NULL,
    `seller_id`     BIGINT      NOT NULL,
    `kind`          VARCHAR(30) NOT NULL COMMENT 'WITHHOLDING_RECEIPT(대상 = 정산 id) · WITHHOLDING_REPORT(대상 = YYYY-MM)',
    `target_ref`    VARCHAR(40) NOT NULL,
    `ip_address`    VARCHAR(64) NULL,
    `downloaded_at` DATETIME(6) NOT NULL,
    PRIMARY KEY (`log_id`),
    KEY `idx_tax_document_download_log_market` (`market_id`, `downloaded_at`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='주민등록번호가 든 파일 다운로드 기록(AI-32 · AI-35)';
