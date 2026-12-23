package showroomz.api.creator.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.settlement.dto.PayoutHoldView;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.api.common.settlement.service.BrandTaxInvoiceRecipient;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.api.creator.settlement.dto.CreatorSettlementDto;
import showroomz.domain.settlement.adjustment.type.SettlementParty;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.domain.settlement.type.PayoutBlockReason;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;

import java.util.Optional;

/**
 * 스튜디오 상세의 연계 블록 — 조정 내역(이슈 스레드 모듈) · 세금계산서 카드 · 원천징수영수증(증빙). 블록마다 원천
 * 모듈이 달라 조회 서비스에서 떼어 둔다. 해당 행이 없으면 null · [] 이다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CreatorSettlementBlocks {

    private final SettlementPartyViews views;
    private final SettlementTaxDocumentRepository documentRepository;
    private final SettlementRepository settlementRepository;

    /** 조정 내역(D2) — 협의가 없으면 null. */
    public SettlementPartyDto.AdjustmentBlock adjustmentOf(Settlement settlement) {
        return views.adjustmentOf(settlement.getId(), SettlementParty.CREATOR);
    }

    /** 세금계산서 카드(D5 ~ D5c) — 사업자 ∧ 확정 후에만 부른다. 문서 행이 없으면(0원 리워드) null. */
    public CreatorSettlementDto.TaxInvoice taxInvoiceOf(Settlement settlement) {
        return creatorInvoice(settlement).map(d -> taxInvoice(settlement, d)).orElse(null);
    }

    /** 제출 직후 카드 — 트랜잭션 밖(제출 커밋 뒤)에서 불리므로 정산 · 브랜드를 여기서 다시 읽는다. */
    public CreatorSettlementDto.TaxInvoice taxInvoiceAfterSubmit(Long settlementId, SettlementTaxDocument submitted) {
        Settlement settlement = settlementRepository.findDetailById(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        return taxInvoice(settlement, submitted);
    }

    /**
     * 카드 — 공급받는자 = 공구 브랜드(2026-12-08 · 개편정리 2026-12-09 2-1). 금액은 확정 때 만든 문서 행 스냅샷(공급가액 = 리워드 ÷ 1.1
     * 절사 · 세액 = 나머지)이고, 브랜드 사업자 정보는 현재 가입 정보다.
     */
    public CreatorSettlementDto.TaxInvoice taxInvoice(Settlement settlement, SettlementTaxDocument d) {
        BrandTaxInvoiceRecipient r = BrandTaxInvoiceRecipient.of(settlement.getMarket());
        return new CreatorSettlementDto.TaxInvoice(cardStatus(d.getStatus()),
                new CreatorSettlementDto.Recipient(r.name(), r.representative(), r.registrationNumber(), r.address(),
                        r.businessCondition(), r.taxEmail()),
                BrandTaxInvoiceRecipient.itemName(settlement.getContract().getTitle()),
                d.getSupplyAmount(), d.getVatAmount(), d.getTotalAmount(), d.getSubmittedAt(), d.getFileName(),
                d.hasFile() ? d.fileContentTypeOrPdf() : null, d.rejectReasonText(), d.getRejectedAt(),
                d.getVerifiedAt());
    }

    /** 현금영수증 카드(D6 ~ D6c · 2026-12-10) — 증빙 = 현금영수증 ∧ 확정 후에만 부른다. 문서 행이 없으면(0원 리워드) null. */
    public CreatorSettlementDto.CashReceipt cashReceiptOf(Settlement settlement) {
        return documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlement.getId(),
                TaxDocumentType.CREATOR_CASH_RECEIPT).map(d -> cashReceipt(settlement, d)).orElse(null);
    }

    /** 제출 직후 카드 — 제출 커밋 뒤에 불리므로 정산 · 브랜드를 다시 읽는다. */
    public CreatorSettlementDto.CashReceipt cashReceiptAfterSubmit(Long settlementId, SettlementTaxDocument submitted) {
        Settlement settlement = settlementRepository.findDetailById(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        return cashReceipt(settlement, submitted);
    }

    /** 카드 — 발급 대상 = 공구 브랜드 사업자번호 · 용도 = 지출증빙용 · 금액 = 리워드 전액(문서 행 스냅샷). */
    public CreatorSettlementDto.CashReceipt cashReceipt(Settlement settlement, SettlementTaxDocument d) {
        BrandTaxInvoiceRecipient r = BrandTaxInvoiceRecipient.of(settlement.getMarket());
        return new CreatorSettlementDto.CashReceipt(cardStatus(d.getStatus()),
                new CreatorSettlementDto.Recipient(r.name(), r.representative(), r.registrationNumber(), r.address(),
                        r.businessCondition(), r.taxEmail()),
                "지출증빙용", d.getTotalAmount(), d.getSubmittedAt(), d.getFileName(),
                d.hasFile() ? d.fileContentTypeOrPdf() : null,
                d.getStatus() == TaxDocumentStatus.SUBMITTED ? d.getAutoConfirmAt() : null,
                d.rejectReasonText(), d.getRejectedAt(), d.getVerifiedAt(),
                d.getConfirmedBy() == null ? null : d.getConfirmedBy().name(),
                d.getConfirmedBy() == null ? null : d.getConfirmedBy().getLabel(), d.getDueDate(),
                d.isSubmitOverdue(showroomz.global.utils.KstDates.today()));
    }

    /** 원천징수영수증을 내려받을 수 있는가 — 생성 완료(지급 완료 뒤 비동기로 만들어진다). */
    public boolean receiptAvailable(Settlement settlement) {
        return documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlement.getId(),
                        TaxDocumentType.WITHHOLDING_RECEIPT)
                .map(d -> d.getStatus() == TaxDocumentStatus.GENERATED && d.hasFile())
                .orElse(false);
    }

    /**
     * 내 보류 행의 상태 문구 — 세금계산서 사유면 카드 상태(발행 필요 · 확인 중 · 반려 · 재제출 필요), 그 밖의 사유면 사유 라벨(「계정 이용 정지 ·
     * 정산 정보 불일치」 · 「정산 계좌 확인 중」 · 1017 설계서 8-8). 사업자라도 정지 · 계좌 확인으로 보류됐거나 계산서가 이미 확인됐으면
     * 세금계산서 문구를 내지 않는다. 사유를 알 수 없으면(원인이 풀리고 재판정 전) 예전 문구.
     */
    public String blockedLabel(Settlement settlement, PayoutHoldView hold) {
        if (hold == null) {
            return "지급 보류";
        }
        if (!isTaxInvoiceHold(hold)) {
            return hold.label();
        }
        TaxDocumentStatus status = creatorEvidence(settlement).map(SettlementTaxDocument::getStatus).orElse(null);
        if (status == TaxDocumentStatus.SUBMITTED) {
            return settlement.requiresCashReceipt() ? "브랜드 확인 중" : "확인 중";
        }
        if (status == TaxDocumentStatus.REJECTED) {
            return "반려 · 재제출 필요";
        }
        return settlement.requiresCashReceipt() ? "현금영수증 발급 필요" : "발행 필요";
    }

    /**
     * 내 보류 행의 지급 예정 문장 — 세금계산서 사유면 「발행 확인 후 + 3영업일」 · 「확인 후 + 3영업일」 · 「재제출 확인 후 + 3영업일」, 그 밖의
     * 사유면 그 사유의 지급일 문구(「정지 해제 다음 영업일 지급」 · 「계좌 확인 후 지급」 — {@code payoutHold.scheduleLabel} 과 같다).
     */
    public String blockedNote(Settlement settlement, PayoutHoldView hold, int payoutBusinessDays) {
        if (hold == null) {
            return "보류 사유 해소 후 지급";
        }
        if (!isTaxInvoiceHold(hold)) {
            return hold.scheduleLabel();
        }
        TaxDocumentStatus status = creatorEvidence(settlement).map(SettlementTaxDocument::getStatus).orElse(null);
        String prefix = status == TaxDocumentStatus.SUBMITTED ? "확인 후"
                : status == TaxDocumentStatus.REJECTED ? "재제출 확인 후" : "발행 확인 후";
        return "%s + %d영업일".formatted(prefix, payoutBusinessDays);
    }

    private static boolean isTaxInvoiceHold(PayoutHoldView hold) {
        return PayoutBlockReason.TAX_INVOICE_UNVERIFIED.name().equals(hold.reason())
                || PayoutBlockReason.CASH_RECEIPT_UNCONFIRMED.name().equals(hold.reason());
    }

    /** GNB 배지 가산 — 세금계산서 입력 대기 · 반려 건수. */
    public long taxInvoiceAttentionCount(Long creatorId) {
        return documentRepository.countCreatorInvoicesToInput(creatorId);
    }

    /** 이 정산의 인플루언서 증빙 문서 — 세금계산서 또는 현금영수증(증빙 유형 스냅샷). */
    public Optional<SettlementTaxDocument> creatorEvidence(Settlement settlement) {
        return documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlement.getId(),
                settlement.requiresCashReceipt() ? TaxDocumentType.CREATOR_CASH_RECEIPT : TaxDocumentType.CREATOR_TAX_INVOICE);
    }

    public Optional<SettlementTaxDocument> creatorInvoice(Settlement settlement) {
        return documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlement.getId(),
                TaxDocumentType.CREATOR_TAX_INVOICE);
    }

    private static String cardStatus(TaxDocumentStatus status) {
        return switch (status) {
            case SUBMITTED, REJECTED, VERIFIED -> status.name();
            default -> TaxDocumentStatus.PENDING_INPUT.name();
        };
    }
}
