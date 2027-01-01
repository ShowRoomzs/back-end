package showroomz.api.seller.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.api.common.settlement.service.SettlementClawbackViews;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.api.seller.settlement.dto.SellerSettlementDto;
import showroomz.domain.order.repository.OrderClaimChargeRepository;
import showroomz.domain.order.type.ClaimChargeStatus;
import showroomz.domain.order.type.ClaimChargeType;
import showroomz.domain.settlement.adjustment.type.SettlementParty;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.ClawbackSide;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.global.config.properties.SettlementProperties;

import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/**
 * 파트너 상세의 연계 블록 — 조정 내역(이슈 스레드 모듈) · SHOWROOMZ 발행 세금계산서(증빙) · 차감 반영(클로백). 블록마다 원천 모듈이
 * 달라 조회 서비스에서 떼어 둔다. 해당 행이 없으면 null · [] 이다 — 서버가 안 내리는 것이지 FE 가 숨기는 것이 아니다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerSettlementBlocks {

    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("MM.dd");

    private final SettlementPartyViews views;
    private final SettlementTaxDocumentRepository documentRepository;
    private final SettlementClawbackViews clawbackViews;
    private final SettlementProperties properties;
    private final OrderClaimChargeRepository chargeRepository;

    /**
     * 정산 금액 분해 — 브랜드 축(계산 순서). 성과 관리(48 파트너 설계서 3-4 정산 연결)도 이 값을 그대로 싣는다 — 같은 숫자를 두 화면에서
     * 따로 조립하지 않는다(§41-4).
     */
    public SellerSettlementDto.Breakdown breakdownOf(Settlement s) {
        return new SellerSettlementDto.Breakdown(s.getGrossOrderAmount(),
                new SettlementPartyDto.AmountCount(s.getCancelDeduction(), s.getCancelCount()),
                new SettlementPartyDto.AmountCount(s.getReturnDeduction(), s.getReturnCount()),
                new SettlementPartyDto.AmountCount(s.getDeliveryExceptionDeduction(), s.getDeliveryExceptionCount()),
                s.getConfirmedSalesAmount(),
                new SellerSettlementDto.RateAmount(s.getPgFeeRate(), s.getPgFeeAmount()),
                new SellerSettlementDto.PlatformFee(s.getPlatformFeeRate(), s.getPlatformFeeAmount(),
                        properties.getPlatformFeeNormalRate()),
                s.getOriginalRewardAmount(), s.getRewardAmount(),
                new SellerSettlementDto.RateAmount(s.getRewardVatRate(), s.getRewardVatAmount()),
                reshipFeeOf(s),
                s.getConsumerDeliveryFeeAmount(),
                new SettlementPartyDto.AmountCount(s.getReturnDeductionFeeAmount(), s.getReturnDeductionCount()),
                new SettlementPartyDto.AmountCount(s.getFreightAdjustmentAmount(), s.getFreightAdjustmentCount()),
                s.getBrandPayoutBeforeClawback(), clawbacksOf(s),
                s.getBrandClawbackAmount(), s.getBrandPayoutAmount(), s.getWithholdingAmount(),
                s.getBrandDepositAmount(), views.unitRewardsOf(s.getId()));
    }

    /** 재발송비 — 정산 행은 합계 건수만 들어 종류별 건수는 조회 때 센다(어드민 정산 상세와 같은 식 · 생성과 같은 결제 · 차감 상태). */
    private SellerSettlementDto.ReshipFee reshipFeeOf(Settlement s) {
        Map<ClaimChargeType, Long> byType = new EnumMap<>(ClaimChargeType.class);
        for (Object[] row : chargeRepository.countByGroupBuyAndType(s.getGroupBuyId(),
                EnumSet.of(ClaimChargeStatus.PAID, ClaimChargeStatus.DEDUCTED))) {
            byType.put((ClaimChargeType) row[0], ((Number) row[1]).longValue());
        }
        return new SellerSettlementDto.ReshipFee(s.getReshipFeeAmount(), s.getReshipCount(),
                byType.getOrDefault(ClaimChargeType.EXCHANGE_RESHIP, 0L), byType.getOrDefault(ClaimChargeType.REJECT_RESHIP, 0L),
                byType.getOrDefault(ClaimChargeType.OVERTURN_RESHIP, 0L));
    }

    /** 조정 내역(D4) — 협의가 없으면 null. */
    public SettlementPartyDto.AdjustmentBlock adjustmentOf(Settlement settlement) {
        return views.adjustmentOf(settlement.getId(), SettlementParty.SELLER);
    }

    /** 조정 협의 차례 — MY_TURN · OPEN_FLOOR. */
    public boolean canRespond(SettlementPartyDto.AdjustmentBlock adjustment) {
        return adjustment != null && ("MY_TURN".equals(adjustment.turn()) || "OPEN_FLOOR".equals(adjustment.turn()));
    }

    /**
     * SHOWROOMZ 발행 세금계산서 — 확정 뒤에만 부른다. 수수료 세금계산서 1행 + 차감이 있으면 수정세금계산서 N행. 행은 확정 시점에 생기므로
     * 합의로 리워드가 바뀌어도 수정세금계산서가 생기지 않는다(확인 기간 중 발행하지 않는 이유 · §41-6).
     */
    public List<SellerSettlementDto.TaxDocument> taxDocumentsOf(Settlement settlement) {
        List<SellerSettlementDto.TaxDocument> rows = new java.util.ArrayList<>(brandInvoicesOf(settlement));
        SellerSettlementDto.TaxDocument receipt = withholdingReceiptOf(settlement);
        if (receipt != null) {
            rows.add(receipt);
        }
        return rows;
    }

    /**
     * 원천징수영수증(발행자 보관용 · 수정요청 R-1) — 비사업자 인플루언서 정산만. 인플루언서 몫 지급 완료 뒤 비동기로 만들어지므로 그 전에는
     * 문서 ID 없이 「지급 완료 뒤 발급」 행을 둔다. 파일은 인플루언서가 받는 것과 같다(R-2 · 새 문서를 만들지 않는다).
     */
    private SellerSettlementDto.TaxDocument withholdingReceiptOf(Settlement settlement) {
        if (settlement.isBusinessCreator()) {
            return null;
        }
        String label = showroomz.domain.settlement.type.TaxDocumentType.WITHHOLDING_RECEIPT.getLabel();
        return documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlement.getId(),
                        showroomz.domain.settlement.type.TaxDocumentType.WITHHOLDING_RECEIPT)
                .map(d -> {
                    boolean ready = d.getStatus() == TaxDocumentStatus.GENERATED && d.hasFile();
                    return new SellerSettlementDto.TaxDocument(d.getId(), d.getType().name(), label, d.getSupplyAmount(),
                            0, d.getTotalAmount(), ready ? TaxDocumentStatus.GENERATED.name() : "NOT_ISSUED",
                            ready ? "발급 완료" : "지급 완료 뒤 발급", null, ready && d.getGeneratedAt() != null ? showroomz.global.utils.KstDates.toKstDate(d.getGeneratedAt()) : null,
                            null, ready, settlement.getWithholdingIncomeAmount(), settlement.getWithholdingLocalAmount());
                })
                .orElseGet(() -> new SellerSettlementDto.TaxDocument(null,
                        showroomz.domain.settlement.type.TaxDocumentType.WITHHOLDING_RECEIPT.name(), label,
                        settlement.getRewardAmount(), 0, settlement.getRewardAmount(), "NOT_ISSUED", "지급 완료 뒤 발급",
                        null, null, null, false, settlement.getWithholdingIncomeAmount(),
                        settlement.getWithholdingLocalAmount()));
    }

    private List<SellerSettlementDto.TaxDocument> brandInvoicesOf(Settlement settlement) {
        return documentRepository.findBySettlementIdOrderByIdAsc(settlement.getId()).stream()
                .filter(d -> d.getType().isBrandInvoice())
                .map(d -> new SellerSettlementDto.TaxDocument(d.getId(), d.getType().name(), d.getType().getLabel(),
                        d.getSupplyAmount(), d.getVatAmount(), d.getTotalAmount(), d.getStatus().name(),
                        d.getStatus() == TaxDocumentStatus.PENDING_ISSUE && d.getDueDate() != null
                                ? "발행 대기 · 운영팀이 %s까지 발행합니다".formatted(d.getDueDate().format(DUE))
                                : d.getStatus().getLabel(),
                        d.getDueDate(), d.getIssuedDate(), d.getApprovalNumber(),
                        d.getStatus() == TaxDocumentStatus.ISSUED && d.hasFile(), null, null))
                .toList();
    }

    /** 인플루언서 현금영수증(2026-12-10 2-2) — 증빙 = 현금영수증 ∧ 확정 뒤에만 부른다. 문서 행이 없으면(0원 리워드) null. */
    public SellerSettlementDto.CashReceipt cashReceiptOf(Settlement settlement) {
        return documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlement.getId(),
                        showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT)
                .map(d -> {
                    boolean submitted = d.getStatus() == TaxDocumentStatus.SUBMITTED;
                    boolean overdue = d.isSubmitOverdue(showroomz.global.utils.KstDates.today());
                    String label = switch (d.getStatus()) {
                        case SUBMITTED -> "확인 대기";
                        case REJECTED -> "반려 · 재제출 대기";
                        case VERIFIED -> d.getConfirmedBy() == null ? "확인 완료" : d.getConfirmedBy().getLabel();
                        default -> overdue ? SettlementTaxDocument.SUBMIT_OVERDUE_LABEL : "인플루언서 발급 대기";
                    };
                    return new SellerSettlementDto.CashReceipt(d.getId(),
                            d.getStatus() == TaxDocumentStatus.SUBMITTED || d.getStatus() == TaxDocumentStatus.REJECTED
                                    || d.getStatus() == TaxDocumentStatus.VERIFIED ? d.getStatus().name()
                                    : TaxDocumentStatus.PENDING_INPUT.name(),
                            label, "지출증빙용", d.getTotalAmount(), d.getSubmittedAt(), d.getFileName(),
                            d.hasFile() ? d.fileContentTypeOrPdf() : null, submitted ? d.getAutoConfirmAt() : null,
                            d.rejectReasonText(), d.getRejectedAt(), d.getVerifiedAt(),
                            d.getConfirmedBy() == null ? null : d.getConfirmedBy().name(),
                            d.getConfirmedBy() == null ? null : d.getConfirmedBy().getLabel(), submitted,
                            d.getDueDate(), overdue);
                })
                .orElse(null);
    }

    /** 차감 반영(D3) — 이 정산에 반영된 브랜드 측 차감. */
    public List<SellerSettlementDto.Clawback> clawbacksOf(Settlement settlement) {
        return clawbackViews.appliedTo(settlement.getId(), ClawbackSide.BRAND).stream()
                .map(row -> new SellerSettlementDto.Clawback(row.clawback().getClawbackNumber(),
                        row.origin() == null ? null : row.origin().getSettlementNumber(),
                        row.origin() == null ? null : row.origin().getContract().getTitle(), row.orderNumber(),
                        row.reasonLabel(), row.clawback().getAmount(),
                        row.creditInvoice() == null ? null : row.creditInvoice().getStatus().name(), row.refundedAt()))
                .toList();
    }
}
