-- 계약의 리워드를 % 대신 옵션마다 1개당 금액으로 · 계약 입력값 정리(71 계획 3-1 · 3-5 · 요청서 AK-116 · AK-111 · AK-113).
--
--   · 구분 규칙: contract_item.reward_rate 가 있으면 %로 서명한 계약, 없으면 금액 계약이다. 새로 저장하는 계약은 늘 비운다.
--   · 작성 중 · 검토 반려 · 검토 대기 계약만 옮긴다. 서명 대기부터는 서명한(할) 문서의 값이라 건드리지 않는다.

ALTER TABLE `contract_item_option`
    ADD COLUMN `unit_reward` INT NULL COMMENT '1개당 리워드(원) — NULL 이면 %로 서명한 계약이거나 아직 적지 않음' AFTER `min_quantity`,
    ADD CONSTRAINT `ck_contract_item_option_unit_reward` CHECK (`unit_reward` IS NULL OR `unit_reward` >= 0);

-- 금액 = 옵션 판매가(공구가 + 옵션 추가금) × 리워드율을 10원 단위로 반올림. 판매가의 90% 를 넘으면 그 안쪽 10원 단위로 내리고,
-- 10원이 안 되거나 판매가를 모르면 비운다(브랜드가 적는다) — V289 제안서와 같은 식.
UPDATE `contract_item_option` o
  JOIN `contract_item` i ON i.`contract_item_id` = o.`contract_item_id`
  JOIN `contract` c ON c.`contract_id` = i.`contract_id`
   SET o.`unit_reward` = NULLIF(LEAST(
           ROUND((i.`group_buy_price` + o.`regular_price` - i.`regular_price`) * i.`reward_rate` / 1000) * 10,
           FLOOR((i.`group_buy_price` + o.`regular_price` - i.`regular_price`) * 9 / 100) * 10), 0)
 WHERE c.`status` IN ('DRAFT', 'REVIEW_REJECTED', 'REVIEW_PENDING')
   AND i.`reward_rate` IS NOT NULL
   AND i.`group_buy_price` + o.`regular_price` - i.`regular_price` > 0;

UPDATE `contract_item` i
  JOIN `contract` c ON c.`contract_id` = i.`contract_id`
   SET i.`reward_rate` = NULL
 WHERE c.`status` IN ('DRAFT', 'REVIEW_REJECTED', 'REVIEW_PENDING');

-- 게시 유지 30일 · 게시 완료 기한 = 공구 종료일(한국 날짜 · 저장 시각은 UTC) · 원고료 0원이면 지급 시점 없음.
UPDATE `contract`
   SET `post_retention_days` = 30,
       `content_due_date`    = DATE(DATE_ADD(`group_buy_end_at`, INTERVAL 9 HOUR)),
       `fixed_fee_trigger`   = CASE WHEN `fixed_fee_amount` = 0 THEN NULL ELSE `fixed_fee_trigger` END
 WHERE `status` IN ('DRAFT', 'REVIEW_REJECTED', 'REVIEW_PENDING');
