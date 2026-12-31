package showroomz.api.admin.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.member.brand.repository.BrandWithdrawalRequestRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementClawback;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementClawbackRepository;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.ClawbackSide;
import showroomz.domain.settlement.type.ClawbackStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 정산 관리 「처리할 일」의 한 곳(68 계획 3-11 · AI-24 ① · AI-26) — 목록 · 왼쪽 메뉴 숫자 · 홈 할 일이 모두 이 집합을 읽는다. 할 일마다 한
 * 줄이라 같은 정산이 두 번 나올 수 있다. 순서 = 지급 실패 → 기한이 지난 것 → 기한이 가까운 것.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminSettlementTodoReader {

    /** 현금영수증을 요청했거나 반환을 청구한 뒤 이 날수가 지나면 다시 할 일로 낸다(AI-27 ②). */
    static final int RECHECK_DAYS = 14;

    public enum Kind {
        /** 지급 실패 — 다시 보낼 수 있다. */
        PAYOUT_RESEND("다시 보내기"),
        /** 다시 보내기 3번이 모두 실패했다 → PG 밖에서 보내고 [지급 완료 처리]. */
        PAYOUT_MANUAL("지급 완료 처리"),
        /** 간이과세자가 제출 기한까지 파일을 올리지 않았다. */
        CASH_RECEIPT_REQUEST("현금영수증 요청"),
        TAX_INVOICE_VERIFY("세금계산서 확인"),
        /** 탈퇴한 브랜드 — 다음 정산에서 뺄 수 없어 운영자가 청구한다. */
        CLAWBACK_CLAIM("반환 청구"),
        /** 청구하고 14일이 지나도 입금 완료가 아니다. */
        CLAWBACK_DEPOSIT("입금 확인"),
        FEE_INVOICE_ISSUE("수수료 세금계산서 등록"),
        CREDIT_INVOICE_ISSUE("수정세금계산서 등록");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public boolean isPayoutFailure() {
            return this == PAYOUT_RESEND || this == PAYOUT_MANUAL;
        }
    }

    /**
     * @param amount    그 할 일의 금액 — 수정세금계산서는 음수
     * @param enteredAt 할 일이 된 시각(홈 「N일 경과」)
     * @param payout    지급 실패만
     * @param document  서류 할 일만
     * @param clawback  반환 청구 · 입금 확인만 — 같은 번호의 첫 행
     */
    public record Row(Kind kind, Settlement settlement, long amount, LocalDateTime dueAt, LocalDateTime enteredAt,
                      SettlementPayout payout, SettlementTaxDocument document, SettlementClawback clawback) {
    }

    private final SettlementPayoutRepository payoutRepository;
    private final SettlementTaxDocumentRepository documentRepository;
    private final SettlementClawbackRepository clawbackRepository;
    private final SettlementRepository settlementRepository;
    private final BrandWithdrawalRequestRepository brandWithdrawals;
    private final AdminDuePolicy duePolicy;
    private final SettlementProperties properties;

    public List<Row> read(LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        List<SettlementPayout> failed = payoutRepository.findFailedOfFailedSettlements();
        List<SettlementTaxDocument> documents = documentRepository.findOpen(TaxDocumentStatus.DONE).stream()
                .filter(document -> kindOf(document, today) != null).toList();
        List<List<SettlementClawback>> clawbacks = clawbacksToHandle(today);

        List<Long> ids = new ArrayList<>(failed.stream().map(SettlementPayout::getSettlementId).toList());
        documents.forEach(document -> ids.add(document.getSettlementId()));
        clawbacks.forEach(group -> ids.add(group.getFirst().getOriginSettlementId()));
        Map<Long, Settlement> settlements = settlementsOf(ids);

        List<Row> rows = new ArrayList<>();
        for (SettlementPayout payout : failed) {
            LocalDateTime basis = later(payout.getFailedAt(), payout.getAccountChangedAt());
            rows.add(new Row(payout.getAttempt() >= properties.getPayoutRetryLimit() ? Kind.PAYOUT_MANUAL : Kind.PAYOUT_RESEND,
                    settlements.get(payout.getSettlementId()), payout.getAmount(), duePolicy.reviewDueAt(basis), basis,
                    payout, null, null));
        }
        for (SettlementTaxDocument document : documents) {
            Kind kind = kindOf(document, today);
            LocalDateTime dueAt = kind == Kind.TAX_INVOICE_VERIFY ? duePolicy.reviewDueAt(document.getSubmittedAt())
                    : document.getDueDate() == null ? null : KstDates.endOfDay(document.getDueDate());
            LocalDateTime enteredAt = kind == Kind.TAX_INVOICE_VERIFY ? document.getSubmittedAt()
                    : kind == Kind.CASH_RECEIPT_REQUEST ? dueAt : document.getCreatedAt();
            rows.add(new Row(kind, settlements.get(document.getSettlementId()), document.getTotalAmount(), dueAt, enteredAt,
                    null, document, null));
        }
        Map<Long, LocalDateTime> withdrawnAt = withdrawnAt(clawbacks);
        for (List<SettlementClawback> group : clawbacks) {
            SettlementClawback head = group.getFirst();
            boolean claimed = head.getStatus() == ClawbackStatus.CLAIMED;
            LocalDateTime basis = claimed ? KstDates.startOfDay(head.getClaimedOn())
                    : later(head.getCreatedAt(), withdrawnAt.getOrDefault(head.getMarketId(), head.getUnrecoverableAt()));
            rows.add(new Row(claimed ? Kind.CLAWBACK_DEPOSIT : Kind.CLAWBACK_CLAIM,
                    settlements.get(head.getOriginSettlementId()),
                    group.stream().mapToLong(SettlementClawback::getAmount).sum(),
                    claimed ? KstDates.endOfDay(head.getClaimedOn().plusDays(RECHECK_DAYS)) : duePolicy.reviewDueAt(basis),
                    basis, null, null, head));
        }
        return rows.stream().filter(row -> row.settlement() != null)
                .sorted(Comparator.comparing((Row row) -> !row.kind().isPayoutFailure())
                        .thenComparing(Row::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(row -> row.settlement().getId()).thenComparing(Row::kind))
                .toList();
    }

    /** 그 서류로 운영자가 할 일 — 없으면 null. */
    private static Kind kindOf(SettlementTaxDocument document, LocalDate today) {
        return switch (document.getType()) {
            case CREATOR_TAX_INVOICE -> document.getStatus() == TaxDocumentStatus.SUBMITTED ? Kind.TAX_INVOICE_VERIFY : null;
            case BRAND_TAX_INVOICE -> document.getStatus() == TaxDocumentStatus.PENDING_ISSUE ? Kind.FEE_INVOICE_ISSUE : null;
            case BRAND_TAX_INVOICE_CREDIT ->
                    document.getStatus() == TaxDocumentStatus.PENDING_ISSUE ? Kind.CREDIT_INVOICE_ISSUE : null;
            case CREATOR_CASH_RECEIPT -> document.isSubmitOverdue(today) && recheckable(document.getReceiptRequestedAt() == null
                    ? null : KstDates.toKstDate(document.getReceiptRequestedAt()), today) ? Kind.CASH_RECEIPT_REQUEST : null;
            case WITHHOLDING_RECEIPT -> null;
        };
    }

    /** 한 번 처리한 날부터 14일이 지났는가 — 처리한 적이 없으면 참. */
    private static boolean recheckable(LocalDate handledOn, LocalDate today) {
        return handledOn == null || today.isAfter(handledOn.plusDays(RECHECK_DAYS));
    }

    /** 브랜드 측 「청구 전」 + 청구 뒤 14일이 지난 「입금 대기」 — 차감 번호마다 묶는다. 인플루언서에게는 청구하지 않는다(AI-5). */
    private List<List<SettlementClawback>> clawbacksToHandle(LocalDate today) {
        Map<String, List<SettlementClawback>> byNumber = new LinkedHashMap<>();
        List<SettlementClawback> rows = new ArrayList<>(clawbackRepository.findByStatus(ClawbackStatus.UNRECOVERABLE));
        clawbackRepository.findByStatus(ClawbackStatus.CLAIMED).stream()
                .filter(row -> row.getClaimedOn() != null && recheckable(row.getClaimedOn(), today)).forEach(rows::add);
        rows.stream().filter(row -> row.getSide() == ClawbackSide.BRAND)
                .sorted(Comparator.comparing(SettlementClawback::getId))
                .forEach(row -> byNumber.computeIfAbsent(row.getClawbackNumber(), key -> new ArrayList<>()).add(row));
        return List.copyOf(byNumber.values());
    }

    private Map<Long, LocalDateTime> withdrawnAt(List<List<SettlementClawback>> clawbacks) {
        List<Long> marketIds = clawbacks.stream().map(group -> group.getFirst().getMarketId()).distinct().toList();
        Map<Long, LocalDateTime> result = new HashMap<>();
        if (!marketIds.isEmpty()) {
            brandWithdrawals.findApprovedAt(marketIds).forEach(row -> result.put((Long) row[0], (LocalDateTime) row[1]));
        }
        return result;
    }

    private Map<Long, Settlement> settlementsOf(Collection<Long> ids) {
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        return distinct.isEmpty() ? Map.of() : settlementRepository.findAllDetailByIdIn(distinct).stream()
                .collect(Collectors.toMap(Settlement::getId, Function.identity()));
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
        return a == null ? b : b == null || a.isAfter(b) ? a : b;
    }
}
