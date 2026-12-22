-- 상품 삭제 = 숨김(1220 수정계획 6-1 · 요청 Y-1). 주문 · 계약 · 장바구니가 상품 옵션을 참조해 행을 지울 수 없다.
ALTER TABLE `product`
    ADD COLUMN `deleted_at` DATETIME(6) NULL COMMENT '브랜드가 삭제한 시각 — 브랜드 · 소비자 화면에서 숨긴다. 삭제 전이면 NULL';
