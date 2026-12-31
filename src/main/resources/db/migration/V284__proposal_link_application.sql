-- 제안 링크로 온 가입 신청(69 계획 3-8 · 요청서 AK-94) — 승인되면 이 줄의 제안을 연결과 함께 수락한다. 반려돼도 남아 「가입 신청 인원」에 센다.
-- 회원 표(users · market · creator_application)를 가리키는 열에는 FK 를 걸지 않는다(V243 과 같은 방식).
CREATE TABLE `proposal_link_application` (
    `link_application_id`    BIGINT      NOT NULL AUTO_INCREMENT,
    `proposal_id`            BIGINT      NOT NULL,
    `market_id`              BIGINT      NOT NULL,
    `link_id`                BIGINT      NULL,
    `snapshot_id`            BIGINT      NOT NULL COMMENT '신청한 때 링크의 사본',
    `user_id`                BIGINT      NOT NULL,
    `creator_application_id` BIGINT      NOT NULL,
    `applied_at`             DATETIME(6) NOT NULL,
    PRIMARY KEY (`link_application_id`),
    UNIQUE KEY `uk_proposal_link_application` (`creator_application_id`, `proposal_id`),
    KEY `idx_proposal_link_application_proposal` (`proposal_id`, `user_id`),
    CONSTRAINT `fk_proposal_link_application_proposal` FOREIGN KEY (`proposal_id`) REFERENCES `proposal` (`proposal_id`),
    CONSTRAINT `fk_proposal_link_application_snapshot` FOREIGN KEY (`snapshot_id`) REFERENCES `proposal_snapshot` (`snapshot_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 예전에 링크로 신청한 건 — 가입 신청 인원에 들어가게 옮긴다(한 신청에 같은 제안서가 둘이면 먼저 것).
-- 심사 중(APPLIED)인 옛 건은 proposal_send 에도 그대로 있어, 승인되면 예전처럼 연결 요청으로 간다(「수락」을 누른 적이 없다).
INSERT INTO `proposal_link_application`
    (`proposal_id`, `market_id`, `link_id`, `snapshot_id`, `user_id`, `creator_application_id`, `applied_at`)
SELECT s.`proposal_id`, s.`market_id`, s.`invite_link_id`, s.`snapshot_id`, s.`applicant_user_id`, s.`creator_application_id`, s.`applied_at`
FROM `proposal_send` s
    JOIN (SELECT MIN(`send_id`) AS `send_id`
          FROM `proposal_send`
          WHERE `applied_at` IS NOT NULL AND `applicant_user_id` IS NOT NULL AND `creator_application_id` IS NOT NULL
          GROUP BY `creator_application_id`, `proposal_id`) f ON f.`send_id` = s.`send_id`;
