-- 원천세를 브랜드에게(68 계획 3-1 · 요청서 AI-31 · 결정 7-40) — 비사업자 인플루언서에게서 뗀 원천징수액을 브랜드 정산금과 함께 보낸다.
-- 브랜드 지급 행 금액 = 브랜드 몫(brand_payout_amount) + 원천징수액(withholding_amount).
--
-- 아직 지시하지 않은 브랜드 행만 고친다(확정 전 · 보류 · 예정 · 실패). 지시 중(REQUESTED)이거나 지급이 끝난(PAID) 행은 이미 보낸 금액이
-- 원본이라 바꾸지 않는다 — 지난 지급분의 원천징수액은 기획 확인(68 계획 6-2 Q2) 뒤에 따로 처리한다.
UPDATE `settlement_payout` p
    JOIN `settlement` s ON s.`settlement_id` = p.`settlement_id`
SET p.`amount` = s.`brand_payout_amount` + s.`withholding_amount`
WHERE p.`payee` = 'BRAND'
  AND p.`status` IN ('WAITING', 'HELD', 'BLOCKED', 'SCHEDULED', 'FAILED')
  AND s.`withholding_amount` > 0
  AND p.`amount` = s.`brand_payout_amount`;

-- 브랜드 몫이 0원이라 「해당 없음」이 된 행도 원천징수액이 있으면 지급 예정으로 되살린다(AI-31 ③ — 브랜드 몫이 0원이어도 원천징수액은 보낸다).
UPDATE `settlement_payout` p
    JOIN `settlement` s ON s.`settlement_id` = p.`settlement_id`
SET p.`amount` = s.`withholding_amount`,
    p.`status` = 'SCHEDULED',
    p.`due_date` = s.`payout_due_date`
WHERE p.`payee` = 'BRAND'
  AND p.`status` = 'NOT_APPLICABLE'
  AND p.`amount` = 0
  AND s.`withholding_amount` > 0
  AND s.`status` IN ('PAYOUT_SCHEDULED', 'PAYOUT_FAILED')
  AND s.`payout_due_date` IS NOT NULL;
