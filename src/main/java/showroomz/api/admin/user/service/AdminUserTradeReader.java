package showroomz.api.admin.user.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.user.repository.AdminUserQueryRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.global.utils.Percent;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;

/**
 * 소비자 상세의 거래 지표(55 계획서 M3-1) — 정지 판단의 근거라 <b>실제로 산 금액</b>을 낸다.
 *
 * <ul>
 *   <li>구매액 = 결제된 주문 총액 − 그 주문 결제의 PG 취소 성공액(순결제액 · D14). 이번 달은 결제월 기준</li>
 *   <li>누적 주문 = 목록과 같은 식(취소만 남은 주문 제외) · 평균 = 순구매액 ÷ 누적 주문</li>
 *   <li>반품 · 교환률 = 반품 · 교환이 접수된 주문 수 ÷ 누적 주문(시안 「2건 · 14.3%」 · 판단 메타 · 55 계획서 M3-2). 주문이 없으면 null</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminUserTradeReader {

    private final AdminUserQueryRepository queryRepository;

    public Trade read(Users user, LocalDateTime now) {
        LocalDateTime monthStart = KstDates.startOfDay(KstDates.today(now).withDayOfMonth(1));
        AdminUserQueryRepository.PurchaseTotals totals = queryRepository.purchaseTotals(user.getId(), monthStart);
        long total = Math.max(0, totals.paidAmount() - totals.cancelledAmount());
        long thisMonth = Math.max(0, totals.thisMonthPaidAmount() - totals.thisMonthCancelledAmount());
        long average = totals.orderCount() > 0 ? total / totals.orderCount() : 0L;
        return new Trade(total, thisMonth, (int) totals.orderCount(), (int) totals.thisMonthOrderCount(), average,
                totals.lastOrderAt(), totals.claimOrderCount(),
                Percent.oneDecimal(totals.claimOrderCount(), totals.orderCount()));
    }

    public record Trade(long totalPurchaseAmount, long thisMonthPurchaseAmount, int totalOrderCount,
                        int thisMonthOrderCount, long averageOrderAmount, LocalDateTime lastOrderDate,
                        long claimOrderCount, Double claimRate) {
    }
}
