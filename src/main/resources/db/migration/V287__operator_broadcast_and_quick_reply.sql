-- 운영팀 전체 메시지(68 계획 8-11 C · 요청서 AJ-52 · AK-48 ②) — 한 번 쓴 글을 여러 운영팀 채널에 「공지」 카드로 남긴다.
-- 본문은 여기 한 번만 저장하고 카드는 ref_id 로 읽는다. 고치거나 지우지 않는다.
CREATE TABLE `operator_broadcast` (
    `broadcast_id` BIGINT       NOT NULL AUTO_INCREMENT,
    `client_key`   VARCHAR(64)  NOT NULL COMMENT '화면이 만든 멱등키 — 같은 요청이 두 번 와도 한 번만 보낸다',
    `title`        VARCHAR(100) NOT NULL,
    `content`      MEDIUMTEXT   NOT NULL,
    `sent_by`      BIGINT       NOT NULL,
    `sent_at`      DATETIME(6)  NOT NULL,
    PRIMARY KEY (`broadcast_id`),
    UNIQUE KEY `uk_operator_broadcast_client_key` (`client_key`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 받는 채널 — message_id 가 비어 있으면 아직 보내지 않은 것이다.
CREATE TABLE `operator_broadcast_recipient` (
    `recipient_id` BIGINT      NOT NULL AUTO_INCREMENT,
    `broadcast_id` BIGINT      NOT NULL,
    `thread_id`    BIGINT      NOT NULL COMMENT '받는 회원의 운영팀 채널',
    `party`        VARCHAR(20) NOT NULL COMMENT 'SELLER · CREATOR',
    `message_id`   BIGINT      NULL COMMENT '채널에 남긴 공지 카드',
    `attempts`     INT         NOT NULL DEFAULT 0 COMMENT '보내다 실패한 횟수',
    PRIMARY KEY (`recipient_id`),
    UNIQUE KEY `uk_operator_broadcast_recipient` (`broadcast_id`, `thread_id`),
    KEY `idx_operator_broadcast_recipient_unsent` (`message_id`, `attempts`),
    CONSTRAINT `fk_operator_broadcast_recipient_broadcast` FOREIGN KEY (`broadcast_id`) REFERENCES `operator_broadcast` (`broadcast_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 첨부 — 받는 채널마다 message_attachment 행이 생기지만 S3 객체는 이 하나를 함께 쓴다.
CREATE TABLE `operator_broadcast_attachment` (
    `attachment_id`   BIGINT        NOT NULL AUTO_INCREMENT,
    `broadcast_id`    BIGINT        NULL COMMENT '보내기 전에는 비어 있다',
    `uploaded_by`     BIGINT        NOT NULL,
    `status`          VARCHAR(20)   NOT NULL COMMENT 'PENDING · UPLOADED · REJECTED',
    `attachment_type` VARCHAR(20)   NOT NULL,
    `s3_key`          VARCHAR(512)  NOT NULL,
    `original_name`   VARCHAR(255)  NOT NULL,
    `extension`       VARCHAR(16)   NOT NULL,
    `content_type`    VARCHAR(128)  NULL,
    `size_bytes`      BIGINT        NOT NULL,
    `sort_order`      INT           NULL,
    `created_at`      DATETIME(6)   NOT NULL,
    PRIMARY KEY (`attachment_id`),
    KEY `idx_operator_broadcast_attachment_broadcast` (`broadcast_id`, `created_at`),
    CONSTRAINT `fk_operator_broadcast_attachment_broadcast` FOREIGN KEY (`broadcast_id`) REFERENCES `operator_broadcast` (`broadcast_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 자주 쓰는 답변(AJ-53) — 운영자 모두가 함께 쓰는 목록 하나.
CREATE TABLE `operator_quick_reply` (
    `quick_reply_id` BIGINT        NOT NULL AUTO_INCREMENT,
    `name`           VARCHAR(100)  NOT NULL,
    `content`        VARCHAR(1000) NOT NULL,
    `updated_by`     BIGINT        NOT NULL COMMENT '마지막에 고친 운영자',
    `updated_at`     DATETIME(6)   NOT NULL,
    PRIMARY KEY (`quick_reply_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
