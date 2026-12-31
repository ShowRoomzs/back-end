-- 68 계획 3-11 · AI-5 — 차감할 다음 정산이 없는 반환 청구: 청구 전(옛 UNRECOVERABLE 그대로) → 입금 대기(CLAIMED) → 입금 완료(RECOVERED).
ALTER TABLE settlement_clawback
    ADD COLUMN claimed_on   DATE         NULL COMMENT '청구한 날',
    ADD COLUMN claim_method VARCHAR(100) NULL COMMENT '청구한 방법',
    ADD COLUMN claimed_by   BIGINT       NULL,
    ADD COLUMN claimed_at   DATETIME(6)  NULL,
    ADD COLUMN recovered_on DATE         NULL COMMENT '입금된 날',
    ADD COLUMN recovered_by BIGINT       NULL;
