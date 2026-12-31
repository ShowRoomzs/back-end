package showroomz.api.admin.home.service;

import showroomz.domain.groupbuy.service.port.GroupBuySalesReader;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.settlement.adjustment.type.AdjustmentStatus;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.home.dto.AdminHomeDto;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.entity.GroupBuyAdminSuspension;
import showroomz.domain.metrics.repository.AdminOperationsQueryRepository;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 어드민 홈 일정(1017 설계서 6-2 · 1226 AI-18 · 19) — 오늘 일정과 기간 일정이 같은 계산을 쓴다. 종류마다 기간 쿼리 하나로 읽는다.
 * 지급 · 세금계산서는 하루 한 줄로 묶고, 줄마다 지금 결과를 붙인다. 취소 · 해지된 건은 빠진다.
 * 직권 중단 집행은 자동이 아니다 — 운영자가 집행해야 해서 때가 되면 「집행 필요」다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminTodayScheduleReader {

    /** 달력 한 화면(6주). */
    public static final int MAX_DAYS = 42;

    private final AdminOperationsQueryRepository opsRepository;
    private final SettlementProperties settlementProperties;
    private final GroupBuySalesReader salesReader;

    public List<AdminHomeDto.ScheduleItem> read(LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        return read(today, today, now);
    }

    /** @param to 마지막 날(포함) */
    public List<AdminHomeDto.ScheduleItem> read(LocalDate from, LocalDate to, LocalDateTime now) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "일정은 한 번에 " + MAX_DAYS + "일까지 볼 수 있어요.");
        }
        LocalDateTime start = KstDates.startOfDay(from);
        LocalDateTime end = KstDates.startOfDay(to.plusDays(1));
        List<AdminHomeDto.ScheduleItem> items = new ArrayList<>();
        opsRepository.findOpeningBetween(start, end).forEach(g -> items.add(opening(g, now)));
        for (GroupBuy groupBuy : opsRepository.findEndingBetween(start, end)) {
            // 시작 시각이 지나도록 열리지 않은 공구는 끝나지도 않는다.
            if (groupBuy.getEndedAt() != null || isOpened(groupBuy) || groupBuy.getStartAt().isAfter(now)) {
                items.add(ending(groupBuy, now));
            }
        }
        payouts(items, from, to);
        opsRepository.findReviewDueBetween(start, end).forEach(s -> items.add(reviewDue(s)));
        opsRepository.findAdjustmentDeadlinesBetween(start, end).forEach(a -> items.add(adjustment(a)));
        opsRepository.findSignatureDueBetween(start, end).forEach(c -> items.add(signature(c)));
        opsRepository.findSuspensionExecutionsBetween(start, end).forEach(s -> items.add(suspension(s, now)));
        invoices(items, from, to);
        items.sort(Comparator.comparing(AdminHomeDto.ScheduleItem::time).thenComparing(AdminHomeDto.ScheduleItem::kind));
        return items;
    }

    private static boolean isOpened(GroupBuy groupBuy) {
        return groupBuy.getOpenedAt() != null || (groupBuy.getStatus() != GroupBuyStatus.PREPARING
                && groupBuy.getStatus() != GroupBuyStatus.READY);
    }

    private static AdminHomeDto.ScheduleItem opening(GroupBuy groupBuy, LocalDateTime now) {
        Result result = isOpened(groupBuy) ? Result.done("완료")
                : groupBuy.getStartAt().isBefore(now) && groupBuy.getStatus() == GroupBuyStatus.PREPARING
                ? new Result("FAILED", "열리지 않음") : Result.scheduled();
        return item(groupBuy.getStartAt(), "GROUP_BUY_OPEN", "공구 오픈 · " + groupBuy.getContract().getTitle(), pair(groupBuy),
                groupBuyTarget(groupBuy), result);
    }

    private AdminHomeDto.ScheduleItem ending(GroupBuy groupBuy, LocalDateTime now) {
        LocalDateTime endAt = groupBuy.getEndedAt() != null ? groupBuy.getEndedAt() : groupBuy.getEndAt();
        Result result = Result.scheduled();
        if (groupBuy.getEndedAt() != null || (isOpened(groupBuy) && !groupBuy.getStatus().isSelling())) {
            result = Result.done("완료");
        } else if (groupBuy.getStatus().isSelling() && KstDates.toKstDate(endAt).equals(KstDates.today(now))) {
            result = new Result("IN_PROGRESS", String.format("%,d개 판매", salesReader.readSales(groupBuy.getId())
                    .map(sales -> sales.itemQuantities().stream().mapToLong(GroupBuySalesReader.ItemQuantity::quantity).sum())
                    .orElse(0L)));
        }
        return item(endAt, "GROUP_BUY_END", "공구 종료 · " + groupBuy.getContract().getTitle(), pair(groupBuy),
                groupBuyTarget(groupBuy), result);
    }

    /** 정산 지급 — 하루 한 줄. 1건이면 그 정산으로, 여러 건이면 목록으로 간다. */
    private void payouts(List<AdminHomeDto.ScheduleItem> items, LocalDate from, LocalDate to) {
        Map<LocalDate, List<Object[]>> byDate = opsRepository.sumPayoutsBetween(from, to).stream()
                .collect(Collectors.groupingBy(row -> (LocalDate) row[0]));
        byDate.forEach((date, rows) -> {
            long count = rows.stream().mapToLong(row -> ((Number) row[2]).longValue()).sum();
            long amount = rows.stream().mapToLong(row -> ((Number) row[3]).longValue()).sum();
            long failed = rows.stream().filter(row -> row[1] == PayoutStatus.FAILED)
                    .mapToLong(row -> ((Number) row[2]).longValue()).sum();
            boolean paid = rows.stream().allMatch(row -> row[1] == PayoutStatus.PAID);
            items.add(item(KstDates.at(date, LocalTime.of(settlementProperties.getPayoutHour(), 0)), "SETTLEMENT_PAYOUT",
                    "정산 지급 " + count + "건", String.format("합계 %,d원", amount),
                    count == 1 ? new AdminHomeDto.Target("SETTLEMENT", (Long) rows.getFirst()[4], null)
                            : new AdminHomeDto.Target("QUEUE", null, "/settlements?tab=ALL"),
                    failed > 0 ? new Result("FAILED", failed + "건 실패") : paid ? Result.done("완료") : Result.scheduled()));
        });
    }

    private static AdminHomeDto.ScheduleItem reviewDue(Settlement settlement) {
        Result result = settlement.getStatus() == SettlementStatus.ADJUSTING ? new Result("ACTION_REQUIRED", "조정 요청")
                : settlement.getStatus() == SettlementStatus.REVIEWING ? Result.scheduled() : Result.done("확정");
        return item(settlement.getReviewDueAt(), "SETTLEMENT_REVIEW_DUE", "정산 확인 마감 · " + settlement.getContract().getTitle(),
                "조정 요청이 없으면 자동 확정", new AdminHomeDto.Target("SETTLEMENT", settlement.getId(), null), result);
    }

    private static AdminHomeDto.ScheduleItem adjustment(SettlementAdjustment adjustment) {
        return item(adjustment.getDeadlineAt(), "ADJUSTMENT_DEADLINE", "조정 협의 기한 · " + adjustment.getSettlementNumber(),
                "합의가 없으면 원래 금액으로 확정", new AdminHomeDto.Target("SETTLEMENT", adjustment.getSettlementId(), null),
                adjustment.getStatus() == AdjustmentStatus.OPEN ? new Result("IN_PROGRESS", "협의 중") : Result.done("완료"));
    }

    private static AdminHomeDto.ScheduleItem signature(Contract contract) {
        int left = (contract.getBrandSignedAt() == null ? 1 : 0) + (contract.getCreatorSignedAt() == null ? 1 : 0);
        Result result = switch (contract.getStatus()) {
            case EXPIRED -> new Result("EXPIRED", "만료");
            case SIGNING -> new Result("IN_PROGRESS", left + "명 남음");
            default -> Result.done("완료");
        };
        return item(contract.getSignatureDeadlineAt(), "CONTRACT_SIGN_DUE", "계약 서명 기한 · " + contract.getTitle(),
                contract.getMarket().getMarketName() + (contract.getCreator() == null ? ""
                        : " × " + contract.getCreator().getShowroomName()),
                new AdminHomeDto.Target("CONTRACT", contract.getId(), null), result);
    }

    private static AdminHomeDto.ScheduleItem suspension(GroupBuyAdminSuspension suspension, LocalDateTime now) {
        GroupBuy groupBuy = suspension.getGroupBuy();
        Result result = switch (suspension.getStatus()) {
            case EXECUTED -> Result.done("완료");
            case WITHDRAWN -> new Result("WITHDRAWN", "철회");
            default -> suspension.getExecuteScheduledAt().isAfter(now) ? Result.scheduled()
                    : new Result("ACTION_REQUIRED", "집행 필요");
        };
        return item(suspension.getExecuteScheduledAt(), "ADMIN_SUSPENSION_EXECUTE",
                "직권 중단 집행 예정 · " + groupBuy.getContract().getTitle(), "운영자 집행 필요", groupBuyTarget(groupBuy), result);
    }

    /** 수수료 세금계산서 발행 기한 — 하루 한 줄. */
    private void invoices(List<AdminHomeDto.ScheduleItem> items, LocalDate from, LocalDate to) {
        for (Object[] row : opsRepository.countInvoicesDueBetween(from, to)) {
            long left = ((Number) row[2]).longValue();
            items.add(item(KstDates.endOfDay((LocalDate) row[0]), "TAX_INVOICE_DUE", "수수료 세금계산서 발행 기한",
                    ((Number) row[1]).longValue() + "건", new AdminHomeDto.Target("QUEUE", null, "/settlements?tab=EVIDENCE"),
                    left > 0 ? new Result("IN_PROGRESS", left + "건 남음") : Result.done("완료")));
        }
    }

    private static AdminHomeDto.ScheduleItem item(LocalDateTime time, String kind, String title, String detail,
                                                  AdminHomeDto.Target target, Result result) {
        return new AdminHomeDto.ScheduleItem(time, kind, title, detail, target, result.code(), result.label());
    }

    private static String pair(GroupBuy groupBuy) {
        return groupBuy.getMarket().getMarketName() + " × " + groupBuy.getCreator().getShowroomName();
    }

    private static AdminHomeDto.Target groupBuyTarget(GroupBuy groupBuy) {
        return new AdminHomeDto.Target("GROUP_BUY", groupBuy.getId(), null);
    }

    private record Result(String code, String label) {

        static Result scheduled() {
            return new Result("SCHEDULED", "예정");
        }

        static Result done(String label) {
            return new Result("DONE", label);
        }
    }
}
