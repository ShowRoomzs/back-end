-- 68 계획 9단계 E(AJ-48 · AJ-56) — 운영자가 브랜드 · 인플루언서 스레드를 열어 본 기록. 2년 이상 보관한다(지우지 않는다 · admin_privacy_access_log 와 같다).
-- 1행 = 열람 1번(이 운영자 · 이 스레드 · 사유 하나 · 10분). 스레드의 대화가 지워진 뒤에도 기록은 남는다.

CREATE TABLE `thread_view_log` (
    `log_id` BIGINT NOT NULL AUTO_INCREMENT,
    `thread_id` BIGINT NOT NULL,
    `operator_id` BIGINT NOT NULL,
    `reason` VARCHAR(40) NOT NULL COMMENT 'ThreadViewReason',
    `viewed_at` DATETIME(6) NOT NULL,
    `expires_at` DATETIME(6) NOT NULL COMMENT '이 시각까지 메시지 · 첨부를 읽을 수 있다',
    `ip_address` VARCHAR(64) NULL,
    PRIMARY KEY (`log_id`),
    KEY `idx_thread_view_log_thread` (`thread_id`, `log_id`),
    KEY `idx_thread_view_log_session` (`operator_id`, `thread_id`, `expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
