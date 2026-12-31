package showroomz.api.admin.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.settlement.dto.AdminSettlementDto;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 07a 증빙 탭(44 어드민 설계서 7-2) — 행 = 문서 1건 · 처리 끝(확인 · 발행 · 생성 완료)은 뺀다. 비사업자 주민번호 미등록 가상 행은
 * 1021 기-12 로 없어졌다(지급 보류 사유가 아니다).
 *
 * <p>열린 증빙은 정산 수에 비해 적다(확정 직후 · 대조 대기 · 발행 대기만) — 목록 전체를 만들고 메모리에서 기한 이른순 정렬 · 페이징한다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminEvidenceRows {

    private final showroomz.domain.common.AdminDuePolicy duePolicy;
    private final SettlementTaxDocumentRepository documentRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final SettlementRepository settlementRepository;

    /**
     * @param operatorActionCount 운영자 조치 = verifyPendingCount + issuePendingCount
     * @param verifyPendingCount  대조 대기 — 인플루언서 세금계산서 확인 대기(어-24)
     * @param issuePendingCount   발행 대기 — 수수료 세금계산서(수정 포함) 발행 대기(어-24)
     */
    public record Rows(List<AdminSettlementDto.EvidenceItem> items, long operatorActionCount, long payoutBlockedCount,
                       long verifyPendingCount, long issuePendingCount) {
    }

    public Rows build() {
        return build(false, null, null);
    }

    /** @param byType 「항목별」 정렬(어-24) — 문서 유형순 → 기한 이른순. false 면 기한 이른순. 회원 조건(1226 AF-30)은 그 회원이 당사자인 문서만 — 브랜드는 수수료 세금계산서, 인플루언서는 본인 증빙. null 이면 전체 */
    public Rows build(boolean byType, Long marketId, Long creatorId) {
        List<SettlementTaxDocument> documents = documentRepository.findOpen(TaxDocumentStatus.DONE);
        List<Long> settlementIds = new ArrayList<>(documents.stream().map(SettlementTaxDocument::getSettlementId).toList());
        Map<Long, Settlement> settlements = settlementRepository.findAllById(settlementIds.stream().distinct().toList())
                .stream().collect(Collectors.toMap(Settlement::getId, Function.identity()));

        List<AdminSettlementDto.EvidenceItem> items = new ArrayList<>();
        java.time.LocalDate today = showroomz.global.utils.KstDates.today();
        long verifyPending = 0;
        long issuePending = 0;
        long payoutBlocked = 0;
        for (SettlementTaxDocument d : documents) {
            Settlement s = settlements.get(d.getSettlementId());
            boolean brandSide = d.getType().isBrandInvoice();
            if (s == null || (marketId != null && !(brandSide && marketId.equals(s.getMarketId())))
                    || (creatorId != null && (brandSide || !creatorId.equals(s.getCreatorId())))) {
                continue;
            }
            boolean blocking = d.getType() == TaxDocumentType.CREATOR_TAX_INVOICE;
            if (blocking && d.getStatus() == TaxDocumentStatus.SUBMITTED) {
                verifyPending++;
            } else if (d.getType().isBrandInvoice() && d.getStatus() == TaxDocumentStatus.PENDING_ISSUE) {
                issuePending++;
            }
            if (blocking) {
                payoutBlocked++;
            }
            // 인플루언서 세금계산서 확인 — 제출 + 3영업일 23:59:59(1226 AF-3)
            java.time.LocalDateTime verifyDueAt = blocking && d.getStatus() == TaxDocumentStatus.SUBMITTED
                    ? duePolicy.reviewDueAt(d.getSubmittedAt()) : null;
            items.add(new AdminSettlementDto.EvidenceItem(d.getId(), s.getId(), s.getSettlementNumber(),
                    s.getContract().getTitle(), d.getType().isBrandInvoice() ? s.getMarket().getMarketName()
                    : s.getCreator().getShowroomName(), s.getCreatorBusinessType(), d.getType().name(),
                    d.getType().getLabel(), d.getType().getDirection(), d.getSubmittedAt(), d.getDueDate(),
                    d.getStatus().name(), d.statusLabel(today), blocking ? "BLOCKING" : "NONE",
                    d.isSubmitOverdue(today), verifyDueAt,
                    showroomz.domain.common.AdminDuePolicy.isOverdue(verifyDueAt, java.time.LocalDateTime.now())));
        }
        Comparator<AdminSettlementDto.EvidenceItem> byDue = Comparator.comparing(AdminSettlementDto.EvidenceItem::dueAt,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(AdminSettlementDto.EvidenceItem::settlementId)
                .thenComparing(item -> item.documentId() == null ? Long.MAX_VALUE : item.documentId());
        items.sort(byType ? Comparator.comparing((AdminSettlementDto.EvidenceItem item) -> typeOrder(item.type()))
                .thenComparing(byDue) : byDue);
        return new Rows(items, verifyPending + issuePending, payoutBlocked, verifyPending, issuePending);
    }

    /** 항목별 정렬 순서 — enum 선언 순(원천징수영수증 · 인플루언서 세금계산서 · 수수료 세금계산서 · 수정세금계산서). */
    private static int typeOrder(String documentType) {
        if (documentType == null) {
            return Integer.MAX_VALUE;
        }
        try {
            return TaxDocumentType.valueOf(documentType).ordinal();
        } catch (IllegalArgumentException e) {
            return Integer.MAX_VALUE;
        }
    }
}
