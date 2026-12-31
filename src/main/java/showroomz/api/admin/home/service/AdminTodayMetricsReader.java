package showroomz.api.admin.home.service;

import showroomz.domain.groupbuy.service.port.GroupBuySalesReader;
import showroomz.domain.groupbuy.entity.GroupBuy;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.home.dto.AdminHomeDto;
import showroomz.domain.metrics.repository.AdminOperationsQueryRepository;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 어드민 홈 오늘 지표 4줄(1017 설계서 6-4) — 오늘 00:00 ~ 지금 vs 어제 00:00 ~ 어제 이 시각. 주문 · 거래액은 결제 시각 기준 · 취소 포함
 * (운영 지표 7절의 「오늘」과 같은 정의). 증감 색은 FE 몫이다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminTodayMetricsReader {

    private static final int CHART_DAYS = 14;
    private static final int SELLING_LIMIT = 5;

    private final AdminOperationsQueryRepository opsRepository;
    private final GroupBuySalesReader salesReader;

    public AdminHomeDto.MetricsToday read(LocalDateTime now) {
        LocalDateTime todayStart = KstDates.startOfDay(KstDates.today(now));
        LocalDateTime yesterdayStart = todayStart.minusDays(1);
        LocalDateTime yesterdayNow = now.minusDays(1);
        return new AdminHomeDto.MetricsToday(now, List.of(
                new AdminHomeDto.MetricItem("ORDERS", "주문", opsRepository.countPaidOrders(todayStart, now),
                        opsRepository.countPaidOrders(yesterdayStart, yesterdayNow)),
                new AdminHomeDto.MetricItem("PAID_AMOUNT", "결제 거래액", opsRepository.sumPaidAmount(todayStart, now),
                        opsRepository.sumPaidAmount(yesterdayStart, yesterdayNow)),
                new AdminHomeDto.MetricItem("SIGNUPS", "신규 가입", opsRepository.countSignups(todayStart, now),
                        opsRepository.countSignups(yesterdayStart, yesterdayNow)),
                new AdminHomeDto.MetricItem("CLAIMS", "반품 · 교환 접수", opsRepository.countClaims(todayStart, now),
                        opsRepository.countClaims(yesterdayStart, yesterdayNow))));
    }

    /** 이번 달 거래액과 최근 14일의 하루 거래액(1226 AI-20) — 오늘 거래액과 같은 합계 식을 날짜만 바꿔 부른다. */
    public AdminHomeDto.PaidSales readPaidSales(LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        List<AdminHomeDto.DailyAmount> days = new ArrayList<>();
        for (LocalDate day = today.minusDays(CHART_DAYS - 1L); !day.isAfter(today); day = day.plusDays(1)) {
            LocalDateTime to = day.equals(today) ? now : KstDates.startOfDay(day.plusDays(1));
            days.add(new AdminHomeDto.DailyAmount(day, opsRepository.sumPaidAmount(KstDates.startOfDay(day), to)));
        }
        return new AdminHomeDto.PaidSales(opsRepository.sumPaidAmount(KstDates.startOfDay(today.withDayOfMonth(1)), now), days);
    }

    /** 판매 중인 공구 — 끝나는 날이 가까운 순 5건(1226 AI-21). 판매 수량 · 주문 수는 판매 모듈이 센다. */
    public AdminHomeDto.SellingGroupBuys readSellingGroupBuys(LocalDateTime now) {
        List<GroupBuy> groupBuys = opsRepository.findSellingGroupBuys(SELLING_LIMIT);
        Map<Long, Long> minQuantities = opsRepository.sumMinQuantityByContract(
                groupBuys.stream().map(g -> g.getContract().getId()).toList());
        LocalDateTime todayStart = KstDates.startOfDay(KstDates.today(now));
        return new AdminHomeDto.SellingGroupBuys(opsRepository.countSellingGroupBuys(), groupBuys.stream()
                .map(g -> new AdminHomeDto.SellingGroupBuy(g.getId(), g.getContract().getTitle(), g.getMarket().getMarketName(),
                        g.getCreator().getShowroomName(), g.getStartAt(), g.getEndAt(), soldQuantity(g.getId()),
                        minQuantities.getOrDefault(g.getContract().getId(), 0L),
                        salesReader.countOrdersSince(g.getId(), todayStart).orElse(0L)))
                .toList());
    }

    private long soldQuantity(Long groupBuyId) {
        return salesReader.readSales(groupBuyId).map(sales -> sales.itemQuantities().stream()
                .mapToLong(GroupBuySalesReader.ItemQuantity::quantity).sum()).orElse(0L);
    }
}
