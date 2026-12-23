package showroomz.domain.settlement.repository;

import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;

import java.time.LocalDateTime;

/**
 * 현금영수증 미제출 1건(1222 S-4 ⑦ · 어드민 정산 목록).
 *
 * @param settlement 계약 · 마켓 · 인플루언서까지 읽은 정산
 * @param paidAt     인플루언서 몫 입금 시각 — 제출 기한의 기준
 */
public record OverdueCashReceipt(Settlement settlement, SettlementTaxDocument document, LocalDateTime paidAt) {
}
