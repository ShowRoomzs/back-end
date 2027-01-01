package showroomz.api.common.performance.service;

import showroomz.api.common.performance.dto.PerformanceDailyDto;
import showroomz.domain.performance.service.PerformanceDetailFacts;
import showroomz.global.utils.Percent;

import java.util.List;

/** {@link PerformanceDetailFacts} → 날짜별 · 게시물 응답(63 설계서 3절). 파트너 · 스튜디오 상세가 같이 쓴다. */
public final class PerformanceDailyViews {

    private PerformanceDailyViews() {
    }

    public static PerformanceDailyDto.Daily daily(PerformanceDetailFacts d) {
        boolean views = d.post() != null && d.postViewsAvailable();
        long total = d.facts().orders().confirmedSalesAmount();
        List<PerformanceDailyDto.Day> days = d.days().stream().map(day -> new PerformanceDailyDto.Day(day.date(),
                views ? day.postImpressions() : null, day.orders(), day.postOrders(), day.confirmedAmount(),
                Percent.of(day.confirmedAmount(), total, 1), views ? day.peakViewHour() : null, day.peakOrderHour(),
                day.hours().stream().map(h -> new PerformanceDailyDto.Hour(h.hour(), views ? h.postImpressions() : null,
                        h.orders(), h.postOrders())).toList())).toList();
        return new PerformanceDailyDto.Daily(d.facts().projected(), views, days);
    }

    public static PerformanceDailyDto.PostInfo post(PerformanceDetailFacts d) {
        PerformanceDetailFacts.PostInfo p = d.post();
        return p == null ? null
                : new PerformanceDailyDto.PostInfo(p.postId(), p.title(), p.publishedAt(), p.exposedFrom(), p.exposedTo());
    }
}
