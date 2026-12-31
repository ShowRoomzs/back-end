-- 상품 재검토(1226 AG-2 · AF-55 · AF-56)
-- 1) 브랜드가 마지막으로 고친 시각 — 재검토 기한(+7일)의 기준. 재검토 대기일 때만 값이 있다.
ALTER TABLE product
    ADD COLUMN brand_edited_at DATETIME(6) NULL COMMENT '재검토 대기 중 브랜드가 마지막으로 고친 시각 — 재검토 기한 기준';

UPDATE product p
    LEFT JOIN (SELECT product_id, MAX(created_at) AS edited_at
                 FROM product_processing_history
                WHERE history_type IN ('PRODUCT_INFO_UPDATED', 'STOCK_UPDATED')
                GROUP BY product_id) h ON h.product_id = p.product_id
   SET p.brand_edited_at = COALESCE(h.edited_at, p.modified_at, p.created_at)
 WHERE p.display_status = 'PENDING_REVIEW';

-- 2) 운영자가 미진열한 순간의 상품 정보 — 재검토 때 전 · 후를 견준다. 상품마다 최신 1건.
CREATE TABLE product_hidden_snapshot
(
    product_id    BIGINT      NOT NULL,
    snapshot_json MEDIUMTEXT  NOT NULL COMMENT '상품명 · 정가 · 카테고리 · 이미지 · 옵션 · 설명 · 고시 · 단순 변심 반품',
    taken_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (product_id),
    CONSTRAINT fk_product_hidden_snapshot_product FOREIGN KEY (product_id) REFERENCES product (product_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='운영자 미진열 시점의 상품 정보';
