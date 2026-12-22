package showroomz.domain.performance.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.performance.entity.GroupBuyTrafficDaily;
import showroomz.domain.performance.entity.GroupBuyTrafficHourly;
import showroomz.domain.performance.repository.GroupBuyTrafficDailyRepository;
import showroomz.domain.performance.repository.GroupBuyTrafficHourlyRepository;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.product.repository.ProductDetailViewRepository;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 공구 유입 일별 · 시간대 확정값(61 수정계획 8-2 · 수정요청 AD-A · B) — 원본 로그(쇼룸 방문 · 공구 상품 상세 조회 · 대표 게시물 노출)를
 * KST 날짜 · 시로 나눠 저장한다. 기간과 대상은 {@link GroupBuyTrafficCounter} 와 같다(방문은 인플루언서 쇼룸 전체 · 상품 조회는 그 공구 귀속분).
 * 원본이 1년 뒤 지워져도 성과 보고서의 일별 막대 · 시간대 그래프를 만들 수 있게 한다.
 */
@Component
@RequiredArgsConstructor
public class GroupBuyTrafficBreakdown {

    private static final int VISIT = 0;
    private static final int PRODUCT_VIEW = 1;
    private static final int POST_IMPRESSION = 2;

    private final ShowroomVisitRepository visitRepository;
    private final ProductDetailViewRepository productDetailViewRepository;
    private final PostImpressionRepository impressionRepository;
    private final GroupBuyTrafficDailyRepository dailyRepository;
    private final GroupBuyTrafficHourlyRepository hourlyRepository;

    /** 기간 [from, to) 의 원본을 나눠 저장한다. 같은 공구에 이미 행이 있으면 호출하지 않는다(확정값과 같이 한 번만). */
    public void capture(Long groupBuyId, Long creatorId, Long postId, LocalDateTime from, LocalDateTime to) {
        Map<LocalDate, Day> days = count(groupBuyId, creatorId, postId, from, to);
        for (Map.Entry<LocalDate, Day> entry : days.entrySet()) {
            Day d = entry.getValue();
            dailyRepository.save(new GroupBuyTrafficDaily(groupBuyId, entry.getKey(),
                    d.total(VISIT), d.unique[VISIT].size(),
                    d.total(PRODUCT_VIEW), d.unique[PRODUCT_VIEW].size(),
                    d.total(POST_IMPRESSION), d.unique[POST_IMPRESSION].size()));
            for (int hour = 0; hour < 24; hour++) {
                long[] h = d.hours[hour];
                if (h[VISIT] + h[PRODUCT_VIEW] + h[POST_IMPRESSION] > 0) {
                    hourlyRepository.save(new GroupBuyTrafficHourly(groupBuyId, entry.getKey(), hour,
                            h[VISIT], h[PRODUCT_VIEW], h[POST_IMPRESSION]));
                }
            }
        }
    }

    /**
     * 날짜(KST) → 0 ~ 23시 게시물 조회(회). 확정값이 있으면({@code stored}) 그 값, 없으면 원본에서 센다.
     */
    public Map<LocalDate, long[]> postImpressionsByHour(Long groupBuyId, Long postId, LocalDateTime from, LocalDateTime to,
                                                        boolean stored) {
        Map<LocalDate, long[]> result = new TreeMap<>();
        if (postId == null) {
            return result;
        }
        if (stored) {
            for (GroupBuyTrafficHourly row : hourlyRepository.findByGroupBuyIdOrderByStatDateAscStatHourAsc(groupBuyId)) {
                result.computeIfAbsent(row.getStatDate(), k -> new long[24])[row.getStatHour()] = row.getPostImpressionCount();
            }
            return result;
        }
        for (Object[] row : impressionRepository.findImpressionsInPeriod(postId, from, to)) {
            LocalDateTime kst = KstDates.toKst((LocalDateTime) row[1]);
            result.computeIfAbsent(kst.toLocalDate(), k -> new long[24])[kst.getHour()]++;
        }
        return result;
    }

    private Map<LocalDate, Day> count(Long groupBuyId, Long creatorId, Long postId, LocalDateTime from, LocalDateTime to) {
        Map<LocalDate, Day> days = new TreeMap<>();
        for (Object[] row : visitRepository.findVisitsInWindow(creatorId, from, to)) {
            add(days, (LocalDateTime) row[3], (String) row[0], VISIT);
        }
        for (Object[] row : productDetailViewRepository.findViewsForGroupBuy(groupBuyId, from, to)) {
            add(days, (LocalDateTime) row[1], (String) row[0], PRODUCT_VIEW);
        }
        if (postId != null) {
            for (Object[] row : impressionRepository.findImpressionsInPeriod(postId, from, to)) {
                add(days, (LocalDateTime) row[1], (String) row[0], POST_IMPRESSION);
            }
        }
        return days;
    }

    private static void add(Map<LocalDate, Day> days, LocalDateTime serverTime, String viewerKey, int kind) {
        LocalDateTime kst = KstDates.toKst(serverTime);
        Day day = days.computeIfAbsent(kst.toLocalDate(), k -> new Day());
        day.hours[kst.getHour()][kind]++;
        if (viewerKey != null) {
            day.unique[kind].add(viewerKey);
        }
    }

    private static final class Day {
        private final long[][] hours = new long[24][3];
        @SuppressWarnings("unchecked")
        private final Set<String>[] unique = new Set[]{new HashSet<>(), new HashSet<>(), new HashSet<>()};

        private long total(int kind) {
            long sum = 0;
            for (long[] h : hours) {
                sum += h[kind];
            }
            return sum;
        }
    }
}
