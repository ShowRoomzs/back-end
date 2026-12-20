package showroomz.domain.performance.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.member.creator.service.FollowerTimeline;
import showroomz.domain.performance.entity.GroupBuyTrafficSnapshot.PostLog;
import showroomz.domain.performance.type.PerformanceSource;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.product.repository.ProductDetailViewRepository;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;
import showroomz.domain.showroom.type.ShowroomVisitSource;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 공구 성과의 유입 숫자를 원본 로그에서 센다(48 파트너 설계서 0-8 · 0-9) — 성과 리더(확정값이 없을 때)와 확정값 저장(12-03new 수정요청 I-5)이
 * 같은 코드를 쓴다. 쇼룸 방문 · 상품 상세 조회 · 게시물 노출만 다루고, 주문 · 좋아요처럼 지워지지 않는 원천은 리더가 직접 센다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupBuyTrafficCounter {

    private final ShowroomVisitRepository showroomVisitRepository;
    private final PostImpressionRepository postImpressionRepository;
    private final ProductDetailViewRepository productDetailViewRepository;

    /**
     * @param postId 연결 게시물 — 없으면 게시물 숫자는 null
     */
    public Counts count(Long groupBuyId, Long creatorId, Long postId, LocalDateTime from, LocalDateTime to,
                        FollowerTimeline timeline) {
        Map<Long, long[]> productViews = new HashMap<>();
        long productViewTotal = 0;
        for (Object[] row : productDetailViewRepository.countByProductForGroupBuy(groupBuyId, from, to)) {
            long views = ((Number) row[1]).longValue();
            productViews.put((Long) row[0], new long[]{views, ((Number) row[2]).longValue()});
            productViewTotal += views;
        }
        PerformanceFacts.Traffic traffic = traffic(creatorId, from, to, timeline, productViewTotal,
                productDetailViewRepository.countUniqueViewersForGroupBuy(groupBuyId, from, to));
        PostLog post = postId == null ? null : post(groupBuyId, postId, from, to, timeline);
        return new Counts(traffic, post, productViews);
    }

    private PerformanceFacts.Traffic traffic(Long creatorId, LocalDateTime from, LocalDateTime to,
                                             FollowerTimeline timeline, long productViews, long productViewers) {
        List<Object[]> visits = showroomVisitRepository.findVisitsInWindow(creatorId, from, to);
        Map<PerformanceSource, Long> bySource = new EnumMap<>(PerformanceSource.class);
        for (PerformanceSource source : PerformanceSource.values()) {
            bySource.put(source, 0L);
        }
        Set<String> seen = new HashSet<>();
        long followerVisitors = 0;
        for (Object[] visit : visits) {
            String visitorKey = (String) visit[0];
            if (!seen.add(visitorKey)) {
                continue; // 사람당 첫 방문만 — 시각순으로 받는다
            }
            bySource.merge(PerformanceSource.of((ShowroomVisitSource) visit[2]), 1L, Long::sum);
            if (timeline.isFollowerAt((Long) visit[1], (LocalDateTime) visit[3])) {
                followerVisitors++;
            }
        }
        return new PerformanceFacts.Traffic(seen.size(), visits.size(), bySource, followerVisitors, productViews,
                productViewers);
    }

    private PostLog post(Long groupBuyId, Long postId, LocalDateTime from, LocalDateTime to, FollowerTimeline timeline) {
        List<Object[]> viewers = postImpressionRepository.findViewersInPeriod(postId, from, to);
        Set<String> keys = new HashSet<>();
        long followerViewers = 0;
        for (Object[] viewer : viewers) {
            if (keys.add((String) viewer[0]) && timeline.isFollowerAt((Long) viewer[1], (LocalDateTime) viewer[2])) {
                followerViewers++;
            }
        }
        return new PostLog(postImpressionRepository.countByPostIdInPeriod(postId, from, to), keys.size(), followerViewers,
                productDetailViewRepository.countAttributedForGroupBuy(groupBuyId, postId, from, to));
    }

    /**
     * @param post         게시물 숫자 — 연결 게시물이 없으면 null
     * @param productViews 상품 id → [상세 조회(회), 고유 조회자(명)]
     */
    public record Counts(PerformanceFacts.Traffic traffic, PostLog post, Map<Long, long[]> productViews) {
    }
}
