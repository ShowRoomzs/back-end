-- 68 계획 4단계 · AH-23 — 소비자 일부 취소에서도 최초 배송비를 뺀다(반품과 같은 규칙 · 하위주문당 한 번).
-- 남은 상품까지 모두 취소되면 마지막 환불에 돌려주고 금액을 0으로 돌린다. 정산은 반품 차감과 같은 브랜드 가산 칸에 더한다.
ALTER TABLE order_delivery_group
    ADD COLUMN shipping_fee_deducted_amount INT NOT NULL DEFAULT 0 COMMENT '일부 취소로 뺀 최초 배송비(AH-23)',
    ADD COLUMN shipping_fee_deducted_by VARCHAR(8) NULL COMMENT '최초 배송비를 뺀 경로 — CANCEL';
