-- 연결 요청을 건마다 한 행으로(dev/제안서/61_제안서_연결요청_BE_설계서.md 0-1 · 2-6 · 2-8 · P0).
--
-- 지금까지 connection 은 쌍(브랜드 × 인플루언서)마다 한 행이고, 거절 · 해제 뒤 다시 요청하면 같은 행을 되살렸다. 그래서 요청 한 건의
-- 메시지 · 첨부 · 회신 기한을 담을 곳이 없고 보낸 요청 처리함(Y-6 — 기한 없이 모두 남김)도 지킬 수 없었다.
--   · connection_request            — 요청 1건. 쌍의 상태(connection.status)는 그대로 두고, 기다리는 요청은 쌍마다 1건(서비스가 쌍 행 잠금으로 지킨다).
--   · connection_request_attachment — 요청 첨부(PDF · JPG · PNG · 20MB · 최대 3개). presign 때 PENDING 행 → complete(HeadObject) → 요청에 붙임.
--   · connection.status 에 CLOSED(요청 마감 — 취소 · 기한 지남)가 더해진다. VARCHAR(20) 이라 DDL 없음.
--   · proposal_send_id 는 제안서(P1 · P2)가 붙을 자리다. 제안서 표가 아직 없어 FK 는 걸지 않는다.

CREATE TABLE `connection_request` (
    `request_id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `connection_id`          BIGINT       NOT NULL,
    `market_id`              BIGINT       NOT NULL,
    `creator_id`             BIGINT       NOT NULL,
    `status`                 VARCHAR(20)  NOT NULL COMMENT 'PENDING, ACCEPTED, REJECTED, EXPIRED, CANCELED',
    `origin`                 VARCHAR(20)  NOT NULL COMMENT 'BRAND(브랜드가 보냄), INVITE(미가입 초대에서 생김)',
    `message`                VARCHAR(200) NULL COMMENT '요청 메시지(B3)',
    `proposal_send_id`       BIGINT       NULL COMMENT '붙은 제안서 보낸 건(P2부터)',
    `reply_deadline_at`      DATETIME(6)  NULL COMMENT '제안서가 붙었을 때만 — 그 건 기한과 같다',
    `accepted_with_proposal` BIT(1)       NOT NULL DEFAULT 0,
    `requested_at`           DATETIME(6)  NOT NULL,
    `responded_at`           DATETIME(6)  NULL,
    `canceled_at`            DATETIME(6)  NULL,
    `expired_at`             DATETIME(6)  NULL,
    `created_at`             DATETIME(6)  NOT NULL,
    `modified_at`            DATETIME(6)  NOT NULL,
    PRIMARY KEY (`request_id`),
    KEY `idx_connection_request_market` (`market_id`, `status`, `requested_at`),
    KEY `idx_connection_request_creator` (`creator_id`, `status`, `requested_at`),
    KEY `idx_connection_request_deadline` (`status`, `reply_deadline_at`),
    KEY `idx_connection_request_connection` (`connection_id`, `status`),
    CONSTRAINT `fk_connection_request_connection` FOREIGN KEY (`connection_id`)
        REFERENCES `connection` (`connection_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `connection_request_attachment` (
    `attachment_id` BIGINT       NOT NULL AUTO_INCREMENT,
    `request_id`    BIGINT       NULL COMMENT '요청에 붙기 전에는 NULL',
    `market_id`     BIGINT       NOT NULL COMMENT '올린 브랜드',
    `status`        VARCHAR(20)  NOT NULL COMMENT 'PENDING, UPLOADED, REJECTED, MOVED',
    `s3_key`        VARCHAR(512) NOT NULL COMMENT 'connection-requests/{marketId}/{yyyyMM}/{uuid}.{ext} — 비공개',
    `original_name` VARCHAR(255) NOT NULL,
    `extension`     VARCHAR(10)  NOT NULL,
    `content_type`  VARCHAR(64)  NOT NULL,
    `size_bytes`    BIGINT       NOT NULL,
    `sort_order`    INT          NULL,
    `uploaded_at`   DATETIME(6)  NULL,
    `created_at`    DATETIME(6)  NOT NULL,
    `modified_at`   DATETIME(6)  NOT NULL,
    PRIMARY KEY (`attachment_id`),
    KEY `idx_connection_request_attachment_request` (`request_id`, `sort_order`),
    KEY `idx_connection_request_attachment_orphan` (`status`, `created_at`),
    CONSTRAINT `fk_connection_request_attachment_request` FOREIGN KEY (`request_id`)
        REFERENCES `connection_request` (`request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 이관 — 지금 기다리는 요청(REQUESTED 쌍)마다 1행. 이미 처리된 이력은 옮기지 않는다(처리함은 이번 배포 뒤부터 쌓인다).
INSERT INTO `connection_request`
    (`connection_id`, `market_id`, `creator_id`, `status`, `origin`, `accepted_with_proposal`, `requested_at`,
     `created_at`, `modified_at`)
SELECT c.`connection_id`, c.`market_id`, c.`creator_id`, 'PENDING', 'BRAND', 0, c.`requested_at`,
       NOW(6), NOW(6)
FROM `connection` c
WHERE c.`type` = 'PAIR' AND c.`status` = 'REQUESTED'
  AND c.`market_id` IS NOT NULL AND c.`creator_id` IS NOT NULL;

-- 옛 연결 요청 알림의 target_id 는 connection_id 다. 새 화면은 request_id 로 읽는다(2-8).
-- ① 옮기지 않은(이미 처리된) 연결을 가리키는 알림은 id 를 비운다 — 요청함 목록으로만 열린다. 아직 connection_id 일 때 판정해야 한다.
UPDATE `notification` n
SET n.`target_id` = NULL
WHERE n.`type` = 'CONNECTION_REQUESTED' AND n.`recipient_type` = 'CREATOR' AND n.`target_type` = 'CONNECTION_REQUESTS'
  AND n.`target_id` IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `connection_request` r
                  WHERE r.`connection_id` = n.`target_id` AND r.`creator_id` = n.`recipient_id`);

-- ② 남은 것(기다리는 요청의 알림)은 connection_id → request_id. ①보다 먼저 하면 바뀐 id 와 옛 id 가 섞인다.
UPDATE `notification` n
JOIN `connection_request` r ON r.`connection_id` = n.`target_id` AND r.`creator_id` = n.`recipient_id`
SET n.`target_id` = r.`request_id`
WHERE n.`type` = 'CONNECTION_REQUESTED' AND n.`recipient_type` = 'CREATOR' AND n.`target_type` = 'CONNECTION_REQUESTS';
