-- 공용 링크 하나 · 회신 기한 「링크를 닫을 때까지」 · 링크 숫자(69 계획 3-5 ~ 3-7 · 요청서 AK-86 · 88 · 94).

ALTER TABLE `proposal_send`
    ADD COLUMN `reply_until_closed` BIT(1) NOT NULL DEFAULT 0
        COMMENT '「링크를 닫을 때까지」로 보낸 건 — 공용 링크를 닫으면 함께 마감한다(기한 없이 저장된 옛 건과 구분)' AFTER `reply_deadline_at`;

ALTER TABLE `proposal_invite_link`
    ADD COLUMN `reply_deadline_at` DATETIME(6) NULL COMMENT '회신 기한 — 비면 닫을 때까지 열려 있다' AFTER `message`;

-- 전용 링크는 묶여 있던 건의 기한을 그대로 쓴다. 공용 링크는 비워 두어 계속 열어 둔다.
UPDATE `proposal_invite_link` l
    JOIN `proposal_send` s ON s.`send_id` = l.`send_id`
SET l.`reply_deadline_at` = s.`reply_deadline_at`
WHERE l.`kind` = 'DEDICATED';

-- 링크를 연 브라우저 — 열람 · 거절 수를 센다. 누구인지 · 어느 건 · 어느 연락처인지는 담지 않는다.
CREATE TABLE `proposal_link_visitor` (
    `visitor_id`      BIGINT      NOT NULL AUTO_INCREMENT,
    `proposal_id`     BIGINT      NOT NULL,
    `visitor_hash`    VARCHAR(64) NOT NULL COMMENT '쿠키 임의 값의 SHA-256',
    `opened_at`       DATETIME(6) NOT NULL,
    `declined_at`     DATETIME(6) NULL COMMENT '링크에서 [거절] — 그 뒤 수락하면 비운다',
    `contact_left_at` DATETIME(6) NULL COMMENT '이 브라우저에서 연락처를 남긴 때',
    PRIMARY KEY (`visitor_id`),
    UNIQUE KEY `uk_proposal_link_visitor` (`proposal_id`, `visitor_hash`),
    CONSTRAINT `fk_proposal_link_visitor_proposal` FOREIGN KEY (`proposal_id`) REFERENCES `proposal` (`proposal_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
