package showroomz.api.admin.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.api.admin.recordmemo.service.AdminRecordMemoService;
import showroomz.api.admin.settlement.dto.AdminSettlementBoardDto;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTotals;
import showroomz.domain.settlement.service.SettlementSchedule;
import showroomz.domain.settlement.type.PayoutBlockReason;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PaginationInfo;
import showroomz.global.dto.PagingRequest;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 정산 관리 첫 화면(68 계획 3-11 · AI-24) — 할 일의 집합과 순서는 {@link AdminSettlementTodoReader}, 여기서는 조건 · 묶음 · 표시 값만. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminSettlementBoardService {

    private final AdminSettlementTodoReader todoReader;
    private final SettlementRepository settlementRepository;
    private final SettlementAdjustmentRepository adjustmentRepository;
    private final SettlementPartyViews views;
    private final SettlementSchedule schedule;
    private final AdminRecordMemoService memoService;

    // ------------------------------------------------------------------ 처리할 일

    public PageResponse<AdminSettlementBoardDto.Todo> todos(AdminSettlementTodoReader.Kind kind, Long marketId, Long operatorId,
                                                            PagingRequest paging) {
        LocalDateTime now = LocalDateTime.now();
        List<AdminSettlementTodoReader.Row> rows = todoReader.read(now).stream()
                .filter(row -> kind == null || row.kind() == kind)
                .filter(row -> marketId == null || marketId.equals(row.settlement().getMarketId())).toList();
        Pageable pageable = AdminSettlementQueryService.pageable(paging);
        int from = (int) Math.min(pageable.getOffset(), rows.size());
        List<AdminSettlementTodoReader.Row> page = rows.subList(from, Math.min(from + pageable.getPageSize(), rows.size()));
        Set<Long> ids = page.stream().map(row -> row.settlement().getId()).collect(Collectors.toSet());
        Map<Long, AdminRecordMemoDto.Memo> memos = memoService.latest(RecordMemoTarget.SETTLEMENT, ids, operatorId);
        return PageResponse.of(new PageImpl<>(page.stream().map(row -> todo(row, memos, now)).toList(), pageable, rows.size()));
    }

    private static AdminSettlementBoardDto.Todo todo(AdminSettlementTodoReader.Row row, Map<Long, AdminRecordMemoDto.Memo> memos,
                                                     LocalDateTime now) {
        Settlement s = row.settlement();
        return new AdminSettlementBoardDto.Todo(row.kind().name(), row.kind().getLabel(), s.getId(), s.getSettlementNumber(),
                s.getContract().getTitle(), s.getMarketId(), s.getMarket().getMarketName(), s.getCreatorId(),
                s.getCreator().getShowroomName(), row.amount(), row.dueAt(), AdminDuePolicy.isOverdue(row.dueAt(), now),
                row.payout() == null ? null : row.payout().getPayee(), row.payout() == null ? null : row.payout().getId(),
                row.document() == null ? null : row.document().getId(),
                row.clawback() == null ? null : row.clawback().getClawbackNumber(), memos.get(s.getId()));
    }

    // ------------------------------------------------------------------ 지급할 정산

    /**
     * 한쪽이라도 지급하지 않은 정산 — 지급일별로 묶고 그날 보낼 금액을 더한다. 양쪽 지급일이 다르면 두 묶음에 모두 나온다. 확정 전 정산은
     * 조정 · 환불이 없을 때의 예정일에 넣는다(금액 · 날짜가 바뀔 수 있다).
     */
    public AdminSettlementBoardDto.Upcoming upcoming(Long marketId) {
        List<Settlement> settlements = settlementRepository.findUnpaidForAdmin(marketId);
        List<Long> ids = settlements.stream().map(Settlement::getId).toList();
        Map<Long, Map<SettlementPayee, SettlementPayout>> payouts = views.payoutsOf(ids);
        Map<Long, LocalDateTime> deadlines = ids.isEmpty() ? Map.of() : adjustmentRepository.findBySettlementIdIn(ids).stream()
                .collect(Collectors.toMap(SettlementAdjustment::getSettlementId, SettlementAdjustment::getDeadlineAt));
        Map<LocalDate, List<AdminSettlementBoardDto.UpcomingItem>> byDate =
                new TreeMap<>(Comparator.nullsLast(Comparator.<LocalDate>naturalOrder()));
        for (Settlement s : settlements) {
            LocalDateTime agreementDue = s.getStatus() == SettlementStatus.ADJUSTING ? deadlines.get(s.getId()) : null;
            AdminSettlementBoardDto.UpcomingItem item = upcomingItem(s, payouts.getOrDefault(s.getId(), Map.of()), agreementDue);
            boolean confirmed = !s.getStatus().equals(SettlementStatus.REVIEWING) && !s.getStatus().equals(SettlementStatus.ADJUSTING);
            List<LocalDate> dates = new ArrayList<>(Stream.of(item.brand(), item.creator()).filter(AdminSettlementBoardService::unpaid)
                    .map(AdminSettlementBoardDto.PayoutSide::payDate).distinct().toList());
            // 확정 전에는 세금계산서를 낼 인플루언서의 지급일이 비어 있어도 브랜드 지급일 묶음에만 둔다.
            if (!confirmed && dates.size() > 1) {
                dates.removeIf(java.util.Objects::isNull);
            }
            dates.forEach(date -> byDate.computeIfAbsent(date, key -> new ArrayList<>()).add(item));
        }
        return new AdminSettlementBoardDto.Upcoming(settlements.size(), byDate.entrySet().stream()
                .map(entry -> new AdminSettlementBoardDto.UpcomingGroup(entry.getKey(),
                        entry.getValue().stream().mapToLong(item -> amountOn(item, entry.getKey())).sum(), entry.getValue()))
                .toList());
    }

    private AdminSettlementBoardDto.UpcomingItem upcomingItem(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                                              LocalDateTime agreementDue) {
        LocalDateTime decideAt = s.getStatus() == SettlementStatus.REVIEWING ? s.getReviewDueAt() : agreementDue;
        LocalDate projected = decideAt == null ? null : schedule.payoutDueDate(KstDates.toKstDate(decideAt).plusDays(1));
        return new AdminSettlementBoardDto.UpcomingItem(s.getId(), s.getSettlementNumber(), s.getContract().getTitle(),
                s.getMarketId(), s.getMarket().getMarketName(), s.getCreatorId(), s.getCreator().getShowroomName(), s.getStatus(),
                s.getStatus().getLabel(), side(payouts.get(SettlementPayee.BRAND), s.getBrandDepositAmount(), projected),
                // 세금계산서를 내야 하는 인플루언서는 확인한 뒤에야 지급일이 정해진다.
                side(payouts.get(SettlementPayee.CREATOR), s.getCreatorPayoutAmount(), s.requiresTaxInvoice() ? null : projected),
                s.getStatus() == SettlementStatus.REVIEWING ? s.getReviewDueAt() : null, agreementDue);
    }

    private static AdminSettlementBoardDto.PayoutSide side(SettlementPayout payout, long amount, LocalDate projected) {
        if (payout == null) {
            return new AdminSettlementBoardDto.PayoutSide(amount, PayoutStatus.WAITING, PayoutStatus.WAITING.getLabel(), projected,
                    null, null, null);
        }
        LocalDate payDate = switch (payout.getStatus()) {
            case WAITING, HELD -> projected;
            case SCHEDULED, REQUESTED -> payout.getDueDate();
            case BLOCKED, FAILED, PAID, NOT_APPLICABLE -> null;
        };
        String code = payout.getStatus() == PayoutStatus.BLOCKED ? payout.getFailCode() : null;
        return new AdminSettlementBoardDto.PayoutSide(payout.getAmount(), payout.getStatus(), payout.getStatus().getLabel(), payDate,
                payout.getPaidAt(), code, code == null ? null : Arrays.stream(PayoutBlockReason.values())
                .filter(reason -> reason.name().equals(code)).map(PayoutBlockReason::getLabel).findFirst().orElse(payout.getFailReason()));
    }

    private static boolean unpaid(AdminSettlementBoardDto.PayoutSide side) {
        return !side.status().isSettled() && side.amount() > 0;
    }

    private static long amountOn(AdminSettlementBoardDto.UpcomingItem item, LocalDate date) {
        return Stream.of(item.brand(), item.creator()).filter(AdminSettlementBoardService::unpaid)
                .filter(side -> java.util.Objects.equals(side.payDate(), date))
                .mapToLong(AdminSettlementBoardDto.PayoutSide::amount).sum();
    }

    // ------------------------------------------------------------------ 지급 내역

    /** @param month 지급한 달(한국 날짜) — null 이면 전체 */
    public AdminSettlementBoardDto.PaidResponse paid(YearMonth month, Long marketId, Long creatorId, PagingRequest paging) {
        LocalDateTime from = month == null ? null : KstDates.startOfDay(month.atDay(1));
        LocalDateTime to = month == null ? null : KstDates.startOfDay(month.plusMonths(1).atDay(1));
        Page<Settlement> page = settlementRepository.searchPaid(from, to, marketId, creatorId,
                AdminSettlementQueryService.pageable(paging));
        SettlementTotals totals = settlementRepository.totalsOfPaid(from, to, marketId, creatorId);
        return new AdminSettlementBoardDto.PaidResponse(page.getContent().stream()
                .map(s -> new AdminSettlementBoardDto.PaidItem(s.getId(), s.getSettlementNumber(), s.getContract().getTitle(),
                        s.getMarketId(), s.getMarket().getMarketName(), s.getCreatorId(), s.getCreator().getShowroomName(),
                        s.getPaidAt(), s.getBrandDepositAmount(), s.getCreatorPayoutAmount(), s.getWithholdingAmount(),
                        s.getPgFeeAmount(), s.getConfirmedSalesAmount())).toList(), new PaginationInfo(page),
                new AdminSettlementBoardDto.PaidTotals(totals.count(), totals.brandPayoutAmount(), totals.creatorPayoutAmount(),
                        totals.withholdingAmount(), totals.pgFeeAmount(), totals.confirmedSalesAmount()));
    }
}
