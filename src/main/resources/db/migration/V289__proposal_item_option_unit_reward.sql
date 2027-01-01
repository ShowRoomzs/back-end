-- 제안서의 리워드를 % 대신 옵션마다 1개당 금액으로(71 계획 3-2 · 요청서 AK-116).
--
--   · 옵션 이름 · 정가는 저장하지 않는다 — 원본은 늘 상품의 지금 옵션을 보고, 보낸 내용은 사본(proposal_snapshot)에 굳는다.
--   · reward_rate 는 더 쓰지 않는다. 열은 지우지 않고 NULL 만 허용한다(열 삭제는 다음 배포).
--   · 보낸 때 사본은 고치지 않는다. 읽을 때 지금 모양으로 옮긴다(ProposalSnapshotFactory#read).

CREATE TABLE `proposal_item_option` (
    `proposal_item_option_id` BIGINT NOT NULL AUTO_INCREMENT,
    `proposal_item_id`        BIGINT NOT NULL,
    `variant_id`              BIGINT NULL COMMENT '옵션이 지워지면 NULL — 읽을 때 빠진다',
    `unit_reward`             INT    NULL COMMENT '1개당 리워드(원) — 비면 보내기 전에 적어야 한다',
    `sort_order`              INT    NOT NULL DEFAULT 0,
    PRIMARY KEY (`proposal_item_option_id`),
    UNIQUE KEY `uk_proposal_item_option_variant` (`proposal_item_id`, `variant_id`),
    KEY `idx_proposal_item_option_variant` (`variant_id`),
    CONSTRAINT `fk_proposal_item_option_item` FOREIGN KEY (`proposal_item_id`)
        REFERENCES `proposal_item` (`proposal_item_id`) ON DELETE CASCADE,
    CONSTRAINT `fk_proposal_item_option_variant` FOREIGN KEY (`variant_id`)
        REFERENCES `product_variant` (`variant_id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 있는 제안서 전부 — 옵션 판매가(공구가 + 옵션 추가금) × 리워드율을 10원 단위로 반올림한다.
-- 판매가의 90% 를 넘으면 그 안쪽 10원 단위로 내리고, 10원이 안 되거나 판매가를 모르면 비운다(브랜드가 적는다).
INSERT INTO `proposal_item_option` (`proposal_item_id`, `variant_id`, `unit_reward`, `sort_order`)
SELECT s.`proposal_item_id`,
       s.`variant_id`,
       CASE WHEN s.`sale_price` > 0
            THEN NULLIF(LEAST(ROUND(s.`sale_price` * s.`reward_rate` / 1000) * 10, FLOOR(s.`sale_price` * 9 / 100) * 10), 0)
       END,
       s.`sort_order`
  FROM (SELECT i.`proposal_item_id`,
               v.`variant_id`,
               i.`reward_rate`,
               i.`group_buy_price` + COALESCE(v.`regular_price`, p.`regular_price`) - p.`regular_price` AS `sale_price`,
               ROW_NUMBER() OVER (PARTITION BY i.`proposal_item_id` ORDER BY v.`variant_id`) - 1 AS `sort_order`
          FROM `proposal_item` i
          JOIN `product` p ON p.`product_id` = i.`product_id`
          JOIN `product_variant` v ON v.`product_id` = i.`product_id`) s;

ALTER TABLE `proposal_item`
    MODIFY COLUMN `reward_rate` DECIMAL(4, 1) NULL COMMENT '[안 씀] proposal_item_option.unit_reward 로 옮김';
