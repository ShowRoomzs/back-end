-- 개발전달 1226 3단계 — 운영자의 개인정보 접근 기록(AF-42) · 정산 상세 계좌번호 마스킹 해제(AF-2).

-- 1. 접근 기록. 앱에는 저장 경로만 있고 수정 · 삭제가 없다. 최소 2년 보관(개인정보의 안전성 확보조치 기준 제8조) — 파기 배치를 두지 않는다.
CREATE TABLE `admin_privacy_access_log` (
    `log_id`       BIGINT       NOT NULL AUTO_INCREMENT,
    `operator_id`  BIGINT       NOT NULL COMMENT '운영자 seller_id',
    `accessed_at`  DATETIME(6)  NOT NULL,
    `ip`           VARCHAR(64)  NULL,
    `action`       VARCHAR(16)  NOT NULL COMMENT 'VIEW, DOWNLOAD, UPDATE',
    `target_type`  VARCHAR(32)  NOT NULL COMMENT 'PrivacyTarget — target_ids 가 가리키는 값의 종류',
    `target_ids`   TEXT         NULL     COMMENT '쉼표로 이은 id — 목록은 그 쪽에 나온 줄 전부',
    `http_method`  VARCHAR(8)   NOT NULL,
    `request_path` VARCHAR(255) NOT NULL,
    PRIMARY KEY (`log_id`),
    KEY `idx_admin_privacy_access_time` (`accessed_at`),
    KEY `idx_admin_privacy_access_operator` (`operator_id`, `accessed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 2. 정산 상세의 계좌번호 해제 세션 — 정산 1건 · 운영자 1명 · 10분.
CREATE TABLE `settlement_privacy_access_log` (
    `log_id`        BIGINT      NOT NULL AUTO_INCREMENT,
    `settlement_id` BIGINT      NOT NULL,
    `operator_id`   BIGINT      NOT NULL,
    `reason`        VARCHAR(40) NOT NULL COMMENT 'CreatorPrivacyAccessReason',
    `accessed_at`   DATETIME(6) NOT NULL,
    `expires_at`    DATETIME(6) NOT NULL COMMENT 'accessed_at + 10분(고정)',
    `locked_at`     DATETIME(6) NULL     COMMENT '[지금 잠금]',
    PRIMARY KEY (`log_id`),
    KEY `idx_settlement_privacy_session` (`settlement_id`, `operator_id`, `accessed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
