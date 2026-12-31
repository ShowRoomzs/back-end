-- 68 계획 3-8 · AH-25 · AH-34 — 반려 이의 판정(받아들이기 · 반려 유지)을 기록한다. 판정되면 멈춘 기한이 다시 흐르고, 같은 반려에 이의를 다시 받지 않는다.
ALTER TABLE order_claim
    ADD COLUMN dispute_decision        VARCHAR(16)  NULL COMMENT 'ACCEPTED · REJECT_KEPT',
    ADD COLUMN dispute_decision_reason VARCHAR(500) NULL COMMENT '판정 사유 — 1:1 문의 답변으로도 등록',
    ADD COLUMN dispute_decided_at      DATETIME(6)  NULL,
    ADD COLUMN dispute_decided_by      BIGINT       NULL;

-- 지난 이의 가운데 이미 답변된 것은 판정이 끝난 것으로 본다(옛 「1:1 답변으로 유지」 경로). 인용으로 닫힌 건은 ACCEPTED.
UPDATE order_claim c
    JOIN one_to_one_inquiry q ON q.inquiry_id = c.dispute_inquiry_id
SET c.dispute_decision   = CASE WHEN c.status = 'COMPLETED' AND c.result = 'REFUNDED' AND c.rejected_at IS NOT NULL
                                    THEN 'ACCEPTED' ELSE 'REJECT_KEPT' END,
    c.dispute_decided_at = COALESCE(q.answered_at, NOW(6))
WHERE c.dispute_inquiry_id IS NOT NULL
  AND q.answered_at IS NOT NULL;
