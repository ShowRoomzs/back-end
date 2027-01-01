-- 보낸 제안서를 고치면 기다리는 건의 내용도 바뀐다(71 계획 3-10 · 요청서 AK-120) — 마지막으로 바뀐 때. 카드의 「12.15 수정」.
ALTER TABLE `proposal_send`
    ADD COLUMN `content_modified_at` DATETIME(6) NULL COMMENT '보낸 뒤 브랜드가 내용을 고친 때' AFTER `last_sent_at`;
