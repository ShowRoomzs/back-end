-- 68 계획 3-6 · AH-15 상품마다 다른 송장
-- 하위주문 아래에 송장을 여러 장 두고 주문 항목이 송장 하나를 가리킨다. 하위주문의 송장 칸은 대표 송장(가장 늦게 등록한 송장)으로
-- 남겨 둔다 — 읽는 곳을 모두 옮긴 뒤 다음 마이그레이션에서 지운다.

CREATE TABLE `order_shipment` (
    `shipment_id`               BIGINT       NOT NULL AUTO_INCREMENT,
    `delivery_group_id`         BIGINT       NOT NULL,
    `carrier`                   VARCHAR(30)  NOT NULL,
    `tracking_number`           VARCHAR(50)  NOT NULL,
    `shipped_at`                DATETIME(6)  NOT NULL COMMENT '송장 등록 시각 — 수정으로 바뀌지 않는다',
    `picked_up_at`              DATETIME(6)  NULL,
    `last_tracking_at`          DATETIME(6)  NULL,
    `last_location`             VARCHAR(100) NULL,
    `tracking_alert`            VARCHAR(30)  NULL,
    `return_detected_at`        DATETIME(6)  NULL,
    `delivered_at`              DATETIME(6)  NULL,
    `delivered_at_corrected_at` DATETIME(6)  NULL,
    `delivered_at_corrected_by` BIGINT       NULL,
    `created_at`                DATETIME(6)  NOT NULL,
    PRIMARY KEY (`shipment_id`),
    KEY `idx_order_shipment_group` (`delivery_group_id`),
    KEY `idx_order_shipment_invoice` (`carrier`, `tracking_number`),
    CONSTRAINT `fk_order_shipment_group` FOREIGN KEY (`delivery_group_id`)
        REFERENCES `order_delivery_group` (`delivery_group_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '송장 — 하위주문 아래 여러 장(AH-15)';

ALTER TABLE `order_product`
    ADD COLUMN `shipment_id` BIGINT NULL COMMENT '이 항목을 보낸 송장 — 보내기 전 NULL(AH-15)',
    ADD KEY `idx_order_product_shipment` (`shipment_id`),
    ADD CONSTRAINT `fk_order_product_shipment` FOREIGN KEY (`shipment_id`) REFERENCES `order_shipment` (`shipment_id`);

-- 이관: 송장이 있는 하위주문마다 송장 1장 — 지금 있는 주문은 송장 1개로 옮긴다(요청서 1번).
INSERT INTO `order_shipment` (`delivery_group_id`, `carrier`, `tracking_number`, `shipped_at`, `picked_up_at`,
                              `last_tracking_at`, `tracking_alert`, `return_detected_at`, `delivered_at`, `created_at`)
SELECT g.`delivery_group_id`, g.`carrier`, g.`tracking_number`, COALESCE(g.`shipped_at`, g.`created_at`),
       g.`picked_up_at`, g.`last_tracking_at`, g.`tracking_alert`, g.`return_detected_at`, g.`delivered_at`,
       COALESCE(g.`shipped_at`, g.`created_at`)
FROM `order_delivery_group` g
WHERE g.`tracking_number` IS NOT NULL AND g.`carrier` IS NOT NULL;

-- 그 하위주문의 항목이 송장을 가리킨다 — 취소된 항목은 보내지 않았으므로 빼되, 배송 뒤(반송 · 분실)로 취소된 항목은 보낸 것이다.
UPDATE `order_product` p
    JOIN `order_shipment` s ON s.`delivery_group_id` = p.`delivery_group_id`
    JOIN `order_delivery_group` g ON g.`delivery_group_id` = p.`delivery_group_id`
SET p.`shipment_id` = s.`shipment_id`
WHERE p.`status` <> 'CANCELLED'
   OR g.`status_at_cancel` IN ('SHIPPING', 'RETURNING', 'DELIVERED')
   OR g.`fulfillment_status` IN ('RETURNING', 'DELIVERED', 'CONFIRMED');
