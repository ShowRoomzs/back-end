-- 반품 · 교환 배송비 고정 금액 · 전부 착불(1220 수정계획 4-4 · 요청 W · 기준서 v2.1 8-5).
-- 결제 시점 값을 주문에 고정한다 — NULL 이면 배포 전 주문이라 종전 규칙(기본 배송비 기준 · 소비자 귀책 선불)으로 계산한다.
ALTER TABLE `order_delivery_group`
    ADD COLUMN `return_delivery_fee` INT NULL COMMENT '결제 시점 반품 배송비(편도 고정) — NULL 이면 고정 금액 도입 전 주문' AFTER `region_surcharge`,
    ADD COLUMN `exchange_delivery_fee` INT NULL COMMENT '결제 시점 교환 배송비(왕복 고정) — NULL 이면 고정 금액 도입 전 주문' AFTER `return_delivery_fee`;

ALTER TABLE `order_claim_collection`
    ADD COLUMN `return_fee_deduction` INT NOT NULL DEFAULT 0 COMMENT '환불액에서 뺀 반품 배송비(고정 + 권역 추가비) — 최초 배송비 차감(return_deduction)과 따로' AFTER `return_deduction`,
    ADD COLUMN `paid_fee_refund` INT NOT NULL DEFAULT 0 COMMENT '전부 취소 · 반품돼 돌려준 최초 결제 배송비' AFTER `return_fee_deduction`;

ALTER TABLE `order_claim_freight_adjustment`
    ADD COLUMN `return_fee_restored` INT NOT NULL DEFAULT 0 COMMENT '차감했던 반품 배송비 환원 — 표시 · 이의 인용 환급. 정산 금액(amount)에는 넣지 않는다' AFTER `initial_fee_restored`;
