-- 68 계획 3-9 · AH-32 — 환불계좌 다시 요청(사유 3종)과 7일마다 재알림(모두 3번). 송금 기한 = 요청 뒤 계좌를 받은 날 + 3영업일.
ALTER TABLE order_refund_task
    ADD COLUMN account_requested_at    DATETIME(6) NULL COMMENT '마지막 계좌 (다시) 요청 시각',
    ADD COLUMN account_request_reason  VARCHAR(32) NULL COMMENT 'HOLDER_MISMATCH · ACCOUNT_INVALID · UNRECEIVABLE',
    ADD COLUMN account_notice_count    INT         NOT NULL DEFAULT 0 COMMENT '요청 뒤 보낸 알림 수(최대 3)',
    ADD COLUMN account_last_noticed_at DATETIME(6) NULL;
