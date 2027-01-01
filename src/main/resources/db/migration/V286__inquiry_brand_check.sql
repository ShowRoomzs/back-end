-- 소비자 1:1 문의를 브랜드에 확인(68 계획 8-11 B · 요청서 AJ-28 · AK-44). 문의 하나에 한 번, 브랜드는 운영팀 채널의 카드에서 한 번 답한다.
-- 문의는 소비자가 지울 수 있어 FK 를 걸지 않는다(지우면 close_reason = INQUIRY_DELETED).
CREATE TABLE `inquiry_brand_check` (
    `check_id`          BIGINT        NOT NULL AUTO_INCREMENT,
    `inquiry_id`        BIGINT        NOT NULL,
    `market_id`         BIGINT        NOT NULL COMMENT '확인을 부탁한 브랜드',
    `order_id`          BIGINT        NOT NULL,
    `thread_id`         BIGINT        NOT NULL COMMENT '그 브랜드의 운영팀 채널',
    `message_id`        BIGINT        NULL COMMENT '「소비자 문의 확인」 카드',
    `content`           VARCHAR(1000) NOT NULL COMMENT '브랜드에 보낸 글',
    `requested_by`      BIGINT        NOT NULL,
    `requested_at`      DATETIME(6)   NOT NULL,
    `answer_content`    VARCHAR(1000) NULL COMMENT '브랜드의 답 — 운영자만 본다',
    `answer_message_id` BIGINT        NULL,
    `answered_at`       DATETIME(6)   NULL,
    `closed_at`         DATETIME(6)   NULL COMMENT '브랜드의 답 없이 끝난 시각',
    `close_reason`      VARCHAR(20)   NULL COMMENT 'CONSUMER_ANSWERED · INQUIRY_DELETED',
    PRIMARY KEY (`check_id`),
    UNIQUE KEY `uk_inquiry_brand_check_inquiry` (`inquiry_id`),
    KEY `idx_inquiry_brand_check_market` (`market_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 브랜드에 물어본 문의는 답변 기한이 접수 + 3영업일로 늘어난다 — 기한을 계산하는 곳이 모두 문의 행만 읽게 둔다.
ALTER TABLE `one_to_one_inquiry`
    ADD COLUMN `brand_check_requested_at` DATETIME(6) NULL COMMENT '브랜드에 확인을 부탁한 시각';
