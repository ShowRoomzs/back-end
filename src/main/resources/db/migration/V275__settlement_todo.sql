-- 68 계획 3-11 — 어드민 정산 「처리할 일」.

-- AI-27 ① 현금영수증 요청(운영자) — 요청한 날부터 14일이 지나도 없으면 다시 할 일로 나온다.
ALTER TABLE settlement_tax_document
    ADD COLUMN receipt_requested_at DATETIME(6) NULL COMMENT '운영자가 마지막으로 현금영수증을 요청한 시각',
    ADD COLUMN receipt_requested_by BIGINT      NULL;

-- AI-26 · AI-4 지급 실패 뒤 계좌가 바뀐 시각 — 기한과 다시 보내기 횟수를 이때부터 다시 센다.
ALTER TABLE settlement_payout
    ADD COLUMN account_changed_at DATETIME(6) NULL COMMENT '지급 실패 뒤 수취자 계좌가 바뀐 시각';

-- AI-25 이미 생긴 차감(브랜드 측 첫 행)의 수정세금계산서를 「발행 전」으로 — 금액은 돌려준 수수료의 음수, 공급가액 = ÷ 1.1 버림,
-- 발행 기한 = 환불한 다음 달 10일. 공급받는자는 당초 세금계산서의 스냅샷을 쓴다 — 탈퇴한 브랜드는 판매자 행의 상호가 비고 사업자등록번호가
-- 해시(20자 초과)라 그대로 옮길 수 없다.
INSERT INTO settlement_tax_document (settlement_id, type, clawback_id, status, supply_amount, vat_amount, total_amount,
                                     counterparty_name, counterparty_reg_number, counterparty_email, due_date, created_at)
SELECT f.settlement_id, 'BRAND_TAX_INVOICE_CREDIT', f.clawback_id, 'PENDING_ISSUE',
       -FLOOR(f.fee * 10 / 11), -(f.fee - FLOOR(f.fee * 10 / 11)), -f.fee,
       COALESCE(o.counterparty_name, se.COMPANY_NAME, m.MARKET_NAME),
       COALESCE(o.counterparty_reg_number, IF(CHAR_LENGTH(se.BUSINESS_REG_NUMBER) <= 20, se.BUSINESS_REG_NUMBER, NULL)),
       COALESCE(o.counterparty_email, IF(CHAR_LENGTH(se.TAX_EMAIL) <= 255, se.TAX_EMAIL, NULL)),
       DATE_ADD(LAST_DAY(f.created_at), INTERVAL 10 DAY), f.created_at
FROM (SELECT c.clawback_id, c.origin_settlement_id AS settlement_id, c.market_id, c.created_at,
             FLOOR(c.refund_amount * COALESCE(s.pg_fee_rate, 0))
                 + FLOOR(c.refund_amount * COALESCE(s.platform_fee_rate, 0)) AS fee
      FROM settlement_clawback c
               JOIN settlement s ON s.settlement_id = c.origin_settlement_id
      WHERE c.side = 'BRAND' AND c.seq = 1) f
         JOIN MARKET m ON m.MARKET_ID = f.market_id
         LEFT JOIN SELLER se ON se.SELLER_ID = m.SELLER_ID
         LEFT JOIN settlement_tax_document o ON o.document_id =
             (SELECT MIN(x.document_id) FROM settlement_tax_document x
              WHERE x.settlement_id = f.settlement_id AND x.type = 'BRAND_TAX_INVOICE' AND x.clawback_id IS NULL)
WHERE f.fee > 0
  AND NOT EXISTS (SELECT 1 FROM settlement_tax_document d
                  WHERE d.clawback_id = f.clawback_id AND d.type = 'BRAND_TAX_INVOICE_CREDIT');
