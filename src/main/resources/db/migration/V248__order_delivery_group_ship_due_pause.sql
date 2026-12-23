-- 취소 요청 검토 중 발송기한 멈춤(1220 수정계획 3-1 · 요청 L-1 ~ L-4).
-- 남은 시간은 저장하지 않는다 — 멈춘 시각과 ship_due_at 사이의 영업 시간으로 계산한다.
ALTER TABLE `order_delivery_group`
    ADD COLUMN `ship_due_paused_at` DATETIME(6) NULL COMMENT '발송기한을 멈춘 시각 — 취소 요청 검토 중. 아니면 NULL' AFTER `ship_due_at`;

-- 지금 검토 중인 요청 — 요청 시각부터 멈춘 것으로 본다. 요청 뒤에 공구가 끝나 기한이 정해졌으면 그 종료 시각부터다.
UPDATE `order_delivery_group` g
    JOIN `order_cancel_request` r ON r.`delivery_group_id` = g.`delivery_group_id` AND r.`status` = 'PENDING'
    LEFT JOIN `group_buy` gb ON gb.`group_buy_id` = g.`group_buy_id`
   SET g.`ship_due_paused_at` = GREATEST(r.`requested_at`, COALESCE(gb.`ended_at`, r.`requested_at`));
