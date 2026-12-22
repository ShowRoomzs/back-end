-- 반려 이의 처리 중 기한 멈춤(1220 수정계획 4-2 · 요청 N-4 · 기준서 8-6 · 소비자 약관 제24조④).
-- 재발송비 청구가 박스(요청) 단위라 멈춤도 박스 단위다.
ALTER TABLE `order_claim_collection`
    ADD COLUMN `dispute_paused_at` DATETIME(6) NULL COMMENT '재발송비 결제 기한 · 고지 · 보관 기한을 멈춘 시각 — 반려 이의 처리 중. 아니면 NULL';

ALTER TABLE `order_claim`
    ADD COLUMN `dispute_paused_days` INT NOT NULL DEFAULT 0 COMMENT '마지막 고지 뒤 이의로 멈췄던 일수 — 다음 고지일 · 보관 기한에 더한다' AFTER `disputed_at`,
    MODIFY COLUMN `reject_legal_basis` VARCHAR(20) NULL COMMENT 'ART17_1, ART17_2_1, ART17_2_2, ART17_2_3, ART17_2_5 — 반려 사유에서 자동으로 정한다';

-- 지금 이의가 걸린 반려 보류 건 — 이의 접수 시각부터 멈춘 것으로 본다. 결제 기한은 판정 종료 때 생기므로 그보다 앞설 수 없다.
UPDATE `order_claim_collection` k
    JOIN (SELECT c.`collection_id`, MIN(c.`disputed_at`) AS disputed_at
            FROM `order_claim` c
           WHERE c.`status` = 'REJECT_HOLD' AND c.`dispute_inquiry_id` IS NOT NULL AND c.`disputed_at` IS NOT NULL
           GROUP BY c.`collection_id`) d ON d.`collection_id` = k.`collection_id`
   SET k.`dispute_paused_at` = GREATEST(d.disputed_at, COALESCE(k.`finalized_at`, d.disputed_at));

-- 처리 이력 「소비자 이의 제기」 — 이력이 없던 기존 이의(가장 최근 것)를 채운다.
INSERT INTO `order_claim_history` (`claim_id`, `event_type`, `actor_type`, `actor_id`, `detail`, `occurred_at`)
SELECT c.`claim_id`, 'DISPUTE_FILED', 'CONSUMER', c.`user_id`, NULL, c.`disputed_at`
  FROM `order_claim` c
 WHERE c.`dispute_inquiry_id` IS NOT NULL AND c.`disputed_at` IS NOT NULL;
