package showroomz.api.admin.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.settlement.dto.AdminSettlementDto;
import showroomz.api.admin.settlement.type.AdminSettlementSort;
import showroomz.api.admin.settlement.type.AdminSettlementTab;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementItem;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.repository.SettlementItemRepository;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTotals;
import showroomz.domain.settlement.service.SettlementStatementExcel;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementAdminSort;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatementColumn;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PaginationInfo;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 어드민 07a · 07b 조회(44 어드민 설계서 7-1 ~ 7-4 · 7-8 · 7-9) — 목록 · 탭 숫자 · 상세 · 명세 · 이슈 스레드 링크.
 *
 * <p>어드민은 지급 실패(PAYOUT_FAILED)를 접지 않는다 — 수취자 화면만 접는다(0-4). 증빙 · 차감 탭은 행 단위가 다르고
 * 원천(V181 · V182)이 붙기 전까지 빈 목록이다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminSettlementQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    /** 합계 행 — 지급 예정 · 지급 완료 · 지급 실패만(정산 확인 중 · 조정 협의 제외 · 07a 합계 행 규칙). */
    private static final Set<SettlementStatus> FOOTER_STATUSES = EnumSet.of(SettlementStatus.PAYOUT_SCHEDULED,
            SettlementStatus.PAID, SettlementStatus.PAYOUT_FAILED);

    private final SettlementRepository settlementRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final SettlementItemRepository itemRepository;
    private final SettlementAdjustmentRepository adjustmentRepository;
    private final SettlementAdjustmentReader adjustmentReader;
    private final SettlementPartyViews views;
    private final AdminSettlementDetailAssembler detailAssembler;
    private final AdminSettlementPrivacyService privacyService;
    private final SettlementStatementExcel statementExcel;
    private final AdminEvidenceRows evidenceRows;
    private final AdminClawbackRows clawbackRows;
    private final AdminSettlementTodoReader todoReader;
    private final showroomz.domain.settlement.repository.SettlementTaxDocumentRepository taxDocumentRepository;
    private final showroomz.domain.settlement.service.SettlementTaxDocumentService taxDocumentService;

    /**
     * 증빙 [보기](어-23) — 그 정산의 문서 파일 스트림(유형 무관 · 인플루언서 세금계산서 · 수수료 세금계산서 · 원천징수영수증). 다른 정산의
     * 문서는 404 · 파일이 없으면 409. 파트너 다운로드(GET /v1/seller/settlements/{id}/tax-documents/{documentId}/download)와 같은 응답.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public showroomz.api.common.settlement.dto.SettlementFile downloadTaxDocument(Long settlementId, Long documentId) {
        Settlement s = settlementRepository.findById(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        showroomz.domain.settlement.entity.SettlementTaxDocument document = taxDocumentRepository.findById(documentId)
                .filter(d -> d.getSettlementId().equals(s.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        // 원천징수영수증은 주민등록번호가 있어 운영자는 최고관리자도 받을 수 없다(AI-34 ① · 결정 7-41).
        if (document.getType() == showroomz.domain.settlement.type.TaxDocumentType.WITHHOLDING_RECEIPT) {
            throw new BusinessException(ErrorCode.SETTLEMENT_WITHHOLDING_RECEIPT_ADMIN_FORBIDDEN);
        }
        if (!document.hasFile()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NOT_ISSUED, "등록된 증빙 파일이 없습니다.");
        }
        String filename = document.getFileName() != null ? document.getFileName()
                : "%s_%s.pdf".formatted(document.getType().getLabel(), s.getSettlementNumber());
        return new showroomz.api.common.settlement.dto.SettlementFile(filename,
                document.fileContentTypeOrPdf(), taxDocumentService.readFile(document));
    }

    // ------------------------------------------------------------------ 7-1 · 7-2 목록

    public AdminSettlementDto.ListResponse<?> list(AdminSettlementTab tab, String keyword, AdminSettlementSort sort,
                                                   PagingRequest paging) {
        return list(tab, keyword, null, sort, paging);
    }

    /** @param marketId 브랜드 상세에서 들어온 진입(58 계획 5-31) — 모든 탭에 건다(차감 탭은 68 AI-24). null 이면 전체 */
    public AdminSettlementDto.ListResponse<?> list(AdminSettlementTab tab, String keyword, Long marketId,
                                                   AdminSettlementSort sort, PagingRequest paging) {
        return list(tab, keyword, marketId, null, sort, paging);
    }

    /** @param creatorId 인플루언서 상세에서 들어온 진입 — 차감 탭에는 걸지 않는다. null 이면 전체 */
    public AdminSettlementDto.ListResponse<?> list(AdminSettlementTab tab, String keyword, Long marketId, Long creatorId,
                                                   AdminSettlementSort sort, PagingRequest paging) {
        AdminSettlementTab target = tab == null ? AdminSettlementTab.ALL : tab;
        Pageable pageable = pageable(paging);
        if (target == AdminSettlementTab.EVIDENCE) {
            return evidence(pageable, sort == AdminSettlementSort.EVIDENCE_TYPE, marketId, creatorId);
        }
        if (target == AdminSettlementTab.CASH_RECEIPT_OVERDUE) {
            return cashReceiptsOverdue(keyword, marketId, creatorId, pageable);
        }
        if (target == AdminSettlementTab.CLAWBACK) {
            return clawbacks(keyword, marketId, pageable);
        }
        SettlementAdminSort order = target.getFixedSort() != null ? target.getFixedSort()
                : (sort == null || sort.getDomainSort() == null ? AdminSettlementSort.SCHEDULE_DESC : sort).getDomainSort();
        Page<Settlement> page = settlementRepository.searchForAdmin(target.getStatuses(), keyword, marketId, creatorId, order, pageable);
        return new AdminSettlementDto.ListResponse<>(items(page), new PaginationInfo(page),
                target == AdminSettlementTab.ALL ? footer(settlementRepository.totalsForAdmin(FOOTER_STATUSES, keyword, marketId, creatorId))
                        : null,
                toolbar(target, keyword));
    }

    /** 한 칸 검색(68 계획 · AI-24 ④) — 모든 상태 · 전체 기간. 두 글자보다 짧으면 0건. */
    public PageResponse<AdminSettlementDto.ListItem> search(String q, PagingRequest paging) {
        Page<Settlement> page = settlementRepository.searchByKeyword(showroomz.domain.common.AdminKeywordQuery.of(q), pageable(paging));
        return new PageResponse<>(items(page), page);
    }

    private List<AdminSettlementDto.ListItem> items(Page<Settlement> page) {
        List<Long> ids = page.getContent().stream().map(Settlement::getId).toList();
        Map<Long, Map<SettlementPayee, SettlementPayout>> payouts = views.payoutsOf(ids);
        Map<Long, LocalDateTime> deadlines = ids.isEmpty() ? Map.of()
                : adjustmentRepository.findBySettlementIdIn(ids).stream()
                .collect(Collectors.toMap(SettlementAdjustment::getSettlementId, SettlementAdjustment::getDeadlineAt));
        return page.getContent().stream()
                .map(s -> item(s, payouts.getOrDefault(s.getId(), Map.of()), deadlines.get(s.getId())))
                .toList();
    }

    /**
     * 7-3 — 첫 화면 글자 줄의 숫자(68 계획 · AI-24) · 옛 탭 숫자 · GNB 배지. 배지는 언제나 전체 「처리할 일」 건수다(홈 할 일과 같은 집합).
     *
     * @param marketId 브랜드로 좁히면 viewCounts 도 함께 바뀐다 — null 이면 전체
     */
    public AdminSettlementDto.Summary summary(Long marketId) {
        Map<SettlementStatus, Long> counts = new EnumMap<>(SettlementStatus.class);
        for (Object[] row : settlementRepository.countAllByStatus()) {
            counts.put((SettlementStatus) row[0], ((Number) row[1]).longValue());
        }
        long all = counts.values().stream().mapToLong(Long::longValue).sum();
        AdminEvidenceRows.Rows evidence = evidenceRows.build();
        List<AdminSettlementTodoReader.Row> todos = todoReader.read(LocalDateTime.now());
        long clawbacks = clawbackRows.build(null, null).items().size();
        Map<String, Long> tabCounts = new LinkedHashMap<>();
        tabCounts.put(AdminSettlementTab.ALL.name(), all);
        tabCounts.put(AdminSettlementTab.REVIEWING.name(), counts.getOrDefault(SettlementStatus.REVIEWING, 0L));
        tabCounts.put(AdminSettlementTab.ADJUSTING.name(), counts.getOrDefault(SettlementStatus.ADJUSTING, 0L));
        tabCounts.put(AdminSettlementTab.PAYOUT_FAILED.name(), counts.getOrDefault(SettlementStatus.PAYOUT_FAILED, 0L));
        tabCounts.put(AdminSettlementTab.EVIDENCE.name(), (long) evidence.items().size());
        tabCounts.put(AdminSettlementTab.CASH_RECEIPT_OVERDUE.name(),
                taxDocumentRepository.countCashReceiptsOverdue(KstDates.today()));
        tabCounts.put(AdminSettlementTab.CLAWBACK.name(), clawbacks);
        Map<String, Long> viewCounts = new LinkedHashMap<>();
        viewCounts.put("TODO", todos.stream()
                .filter(row -> marketId == null || marketId.equals(row.settlement().getMarketId())).count());
        viewCounts.put("UPCOMING", (long) settlementRepository.findUnpaidForAdmin(marketId).size());
        viewCounts.put("PAID", settlementRepository.totalsOfPaid(null, null, marketId, null).count());
        viewCounts.put("CLAWBACK", marketId == null ? clawbacks : clawbackRows.build(null, marketId).items().size());
        return new AdminSettlementDto.Summary(tabCounts, viewCounts, todos.size());
    }

    // ------------------------------------------------------------------ 7-4 · 7-8 · 7-9

    /** 계좌번호는 가린 값이다 — 이 운영자가 [마스킹 해제]한 10분 동안만 전체 값을 내린다(AF-2). */
    public AdminSettlementDto.Detail detail(Long settlementId, Long operatorId) {
        return detailAssembler.detail(load(settlementId), privacyService.view(settlementId, operatorId));
    }

    public PageResponse<AdminSettlementDto.Item> items(Long settlementId, PagingRequest paging) {
        Settlement s = load(settlementId);
        Page<SettlementItem> page = itemRepository.findPageBySettlementId(s.getId(), pageable(paging));
        return new PageResponse<>(page.getContent().stream().map(AdminSettlementDetailAssembler::item).toList(), page);
    }

    public SettlementStatementExcel.File statement(Long settlementId) {
        Settlement s = load(settlementId);
        SettlementStatementExcel.requireDownloadable(s);
        return statementExcel.write(s, itemRepository.findAllBySettlementId(s.getId()),
                SettlementStatementColumn.Surface.ADMIN);
    }

    /** 20b 이슈 패널 보강 — 조정 스레드가 아니면 404. */
    public AdminSettlementDto.ByThread byThread(Long threadId) {
        SettlementAdjustmentReader.AdjustmentSummary adjustment = adjustmentReader.findByThreadId(threadId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_ADJUSTMENT_NOT_FOUND));
        return detailAssembler.byThread(load(adjustment.settlementId()), adjustment);
    }

    // ------------------------------------------------------------------ 조립

    private Settlement load(Long settlementId) {
        return settlementRepository.findDetailById(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
    }

    private static AdminSettlementDto.ListItem item(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                                    LocalDateTime agreementDue) {
        LocalDateTime scheduleAt;
        String scheduleKind;
        switch (s.getStatus()) {
            case REVIEWING -> {
                scheduleAt = s.getReviewDueAt();
                scheduleKind = "REVIEW_DUE";
            }
            case ADJUSTING -> {
                scheduleAt = agreementDue;
                scheduleKind = "AGREEMENT_DUE";
            }
            case PAYOUT_SCHEDULED -> {
                scheduleAt = s.getPayoutDueDate() == null ? null : KstDates.startOfDay(s.getPayoutDueDate());
                scheduleKind = "PAYOUT_DUE";
            }
            case PAID -> {
                scheduleAt = s.getPaidAt();
                scheduleKind = "PAID_AT";
            }
            default -> {
                scheduleAt = payouts.values().stream().filter(p -> p.getStatus() == PayoutStatus.FAILED)
                        .map(SettlementPayout::getFailedAt).filter(Objects::nonNull)
                        .max(LocalDateTime::compareTo).orElse(null);
                scheduleKind = "FAILED_AT";
            }
        }
        return new AdminSettlementDto.ListItem(s.getId(), s.getSettlementNumber(), s.getGroupBuyId(),
                s.getContract().getTitle(), s.getMarketId(), s.getMarket().getMarketName(), s.getCreatorId(),
                s.getCreator().getShowroomName(), s.getCreatorBusinessType(), s.getPeriodStartAt(), s.getPeriodEndAt(),
                s.getConfirmedSalesAmount(), s.getBrandDepositAmount(), s.getCreatorPayoutAmount(), s.getStatus(),
                s.getStatus().getLabel(), s.getStatus().getTone(), scheduleAt, scheduleKind);
    }

    private static AdminSettlementDto.Footer footer(SettlementTotals t) {
        return new AdminSettlementDto.Footer(t.count(), t.confirmedSalesAmount(), t.brandPayoutAmount(),
                t.pgFeeAmount(), t.creatorPayoutAmount(), t.withholdingAmount(), t.creatorVatAmount(),
                t.rewardVatAmount(), t.platformFeeAmount());
    }

    private AdminSettlementDto.Toolbar toolbar(AdminSettlementTab tab, String keyword) {
        return switch (tab) {
            case ADJUSTING -> new AdminSettlementDto.Toolbar(
                    settlementRepository.totalsForAdmin(EnumSet.of(SettlementStatus.ADJUSTING), keyword)
                            .confirmedSalesAmount(),
                    adjustmentRepository.findEarliestOpenDeadline(), null, null, null, null, null, null, null, null,
                    null, null, null);
            case PAYOUT_FAILED -> failedToolbar();
            default -> null;
        };
    }

    /** 지급 실패 툴바 — 미지급 합계 · 「인플루언서 2 · 브랜드 1」 · 최장 경과일. */
    private AdminSettlementDto.Toolbar failedToolbar() {
        long amount = 0;
        LocalDateTime earliest = null;
        List<String> labels = new ArrayList<>();
        Map<SettlementPayee, Long> counts = new EnumMap<>(SettlementPayee.class);
        for (Object[] row : payoutRepository.aggregateFailed()) {
            counts.put((SettlementPayee) row[0], ((Number) row[1]).longValue());
            amount += ((Number) row[2]).longValue();
            LocalDateTime failedAt = (LocalDateTime) row[3];
            if (failedAt != null && (earliest == null || failedAt.isBefore(earliest))) {
                earliest = failedAt;
            }
        }
        counts.forEach((payee, count) -> labels.add(payee.getLabel() + " " + count));
        Long elapsed = earliest == null ? null : ChronoUnit.DAYS.between(KstDates.toKstDate(earliest), KstDates.today());
        return new AdminSettlementDto.Toolbar(null, null, amount, labels.isEmpty() ? null : String.join(" · ", labels),
                elapsed, null, null, null, null, null, counts, null, null);
    }

    /** 증빙 탭 — 행 = 문서 1건 · 기한 이른순 · 툴바 건수 · 운영자 조치(확인 대기 + 발행 대기) · 지급을 막는 건. */
    private AdminSettlementDto.ListResponse<AdminSettlementDto.EvidenceItem> evidence(Pageable pageable, boolean byType, Long marketId, Long creatorId) {
        AdminEvidenceRows.Rows rows = evidenceRows.build(byType, marketId, creatorId);
        List<AdminSettlementDto.EvidenceItem> all = rows.items();
        int from = (int) Math.min(pageable.getOffset(), all.size());
        int to = Math.min(from + pageable.getPageSize(), all.size());
        Page<AdminSettlementDto.EvidenceItem> page = new PageImpl<>(all.subList(from, to), pageable, all.size());
        return new AdminSettlementDto.ListResponse<>(page.getContent(), new PaginationInfo(page), null,
                new AdminSettlementDto.Toolbar(null, null, null, null, null, (long) all.size(),
                        rows.operatorActionCount(), rows.payoutBlockedCount(), null, null, null,
                        rows.verifyPendingCount(), rows.issuePendingCount()));
    }

    /** 현금영수증 미제출 탭(1222 S-4 ⑦) — 행 = 미제출 1건 · 오래 지난 순 · 툴바 건수. */
    private AdminSettlementDto.ListResponse<AdminSettlementDto.CashReceiptOverdueItem> cashReceiptsOverdue(
            String keyword, Long marketId, Long creatorId, Pageable pageable) {
        java.time.LocalDate today = KstDates.today();
        Page<AdminSettlementDto.CashReceiptOverdueItem> page = settlementRepository
                .searchOverdueCashReceipts(today, keyword, marketId, creatorId, pageable)
                .map(row -> {
                    Settlement s = row.settlement();
                    java.time.LocalDate dueDate = row.document().getDueDate();
                    return new AdminSettlementDto.CashReceiptOverdueItem(row.document().getId(), s.getId(),
                            s.getSettlementNumber(), s.getGroupBuyId(), s.getContract().getTitle(), s.getMarketId(),
                            s.getMarket().getMarketName(), s.getCreatorId(), s.getCreator().getShowroomName(),
                            row.document().getTotalAmount(),
                            row.paidAt() == null ? null : KstDates.toKstDate(row.paidAt()), dueDate,
                            ChronoUnit.DAYS.between(dueDate, today));
                });
        return new AdminSettlementDto.ListResponse<>(page.getContent(), new PaginationInfo(page), null,
                new AdminSettlementDto.Toolbar(null, null, null, null, null, page.getTotalElements(), null, null, null,
                        null, null, null, null));
    }

    /** 차감 탭 — 행 = 차감 번호 1건 · 발생일 최신순 · 툴바 건수 · 미회수 건수 · 미회수 금액. */
    private AdminSettlementDto.ListResponse<AdminSettlementDto.ClawbackItem> clawbacks(String keyword, Long marketId,
                                                                                    Pageable pageable) {
        AdminClawbackRows.Rows rows = clawbackRows.build(keyword, marketId);
        List<AdminSettlementDto.ClawbackItem> all = rows.items();
        int from = (int) Math.min(pageable.getOffset(), all.size());
        int to = Math.min(from + pageable.getPageSize(), all.size());
        Page<AdminSettlementDto.ClawbackItem> page = new PageImpl<>(all.subList(from, to), pageable, all.size());
        return new AdminSettlementDto.ListResponse<>(page.getContent(), new PaginationInfo(page), null,
                new AdminSettlementDto.Toolbar(null, null, null, null, null, (long) all.size(), null, null,
                        rows.unrecoverableCount(), rows.unrecoverableAmount(), null, null, null));
    }

    static Pageable pageable(PagingRequest paging) {
        PagingRequest request = paging == null ? new PagingRequest() : paging;
        if (request.getSize() < 1 || request.getSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "size 는 1 ~ 100 이어야 합니다.");
        }
        return PageRequest.of(Math.max(0, request.getPage() - 1), request.getSize());
    }
}
