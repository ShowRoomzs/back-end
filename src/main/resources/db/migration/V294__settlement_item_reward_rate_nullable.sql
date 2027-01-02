-- 금액으로 적은 계약의 정산 명세에는 리워드율이 없다(71 계획 3-8 · 요청서 AK-117). unit_reward · reward_amount 는 그대로 쓴다.
ALTER TABLE `settlement_item`
    MODIFY COLUMN `reward_rate` DECIMAL(4, 1) NULL COMMENT '%로 서명한 계약의 리워드율 — 1개당 금액 계약이면 NULL';
