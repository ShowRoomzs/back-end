-- 68 계획 3-6 · AH-15 7 · 13번 — 배송 이상 처리를 송장마다.
-- 조회 멈춤에서 소비자가 고르는 재발송 · 환불과 반송 완료를 송장에 남긴다. 송장이 한 장인 하위주문은 지금처럼 하위주문의 칸을 쓴다.

ALTER TABLE `order_shipment`
    ADD COLUMN `stall_choice`         VARCHAR(16) NULL COMMENT '조회 멈춤 소비자 선택 — RESHIP · REFUND',
    ADD COLUMN `stall_choice_at`      DATETIME(6) NULL,
    ADD COLUMN `stall_choice_open_at` DATETIME(6) NULL COMMENT '선택 개방 시각 — 조회 멈춤 판정 + N일',
    ADD COLUMN `return_completed_at`  DATETIME(6) NULL COMMENT '반송 완료 시각 — 그 송장의 항목만 환불';
