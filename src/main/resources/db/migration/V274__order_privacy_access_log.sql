-- 68 계획 5단계 AH-21 ④ — 주문 상세의 받는 사람 정보(연락처 · 주소 · 배송 메모) 해제 세션. 주문 1건 · 운영자 1명 · 10분.
CREATE TABLE `order_privacy_access_log` (
    `log_id`      BIGINT      NOT NULL AUTO_INCREMENT,
    `order_id`    BIGINT      NOT NULL,
    `operator_id` BIGINT      NOT NULL COMMENT '운영자 seller_id',
    `reason`      VARCHAR(40) NOT NULL COMMENT 'UserPrivacyAccessReason',
    `accessed_at` DATETIME(6) NOT NULL,
    `expires_at`  DATETIME(6) NOT NULL COMMENT 'accessed_at + 10분(고정)',
    `locked_at`   DATETIME(6) NULL     COMMENT '[지금 잠금]',
    PRIMARY KEY (`log_id`),
    KEY `idx_order_privacy_session` (`order_id`, `operator_id`, `accessed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
