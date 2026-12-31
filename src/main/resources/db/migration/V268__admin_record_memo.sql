-- 68 계획 3-10 · AH-20 · AH-27 · AH-33 · AI-28 — 주문 · 반품·교환 · 환불 · 정산 운영자 메모(한 테이블). 쌓이기만 하고 고치거나 지울 수 없다.
CREATE TABLE admin_record_memo
(
    memo_id     BIGINT       NOT NULL AUTO_INCREMENT,
    target_type VARCHAR(16)  NOT NULL COMMENT 'ORDER(하위주문) · CLAIM · REFUND · SETTLEMENT',
    target_id   BIGINT       NOT NULL,
    author_id   BIGINT       NOT NULL,
    author_name VARCHAR(64)  NOT NULL COMMENT '작성 당시 운영자 이름',
    content     VARCHAR(300) NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (memo_id),
    KEY idx_admin_record_memo_target (target_type, target_id, memo_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
