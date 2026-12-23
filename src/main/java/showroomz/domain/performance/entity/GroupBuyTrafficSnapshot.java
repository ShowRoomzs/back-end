package showroomz.domain.performance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.performance.service.PerformanceFacts;
import showroomz.domain.performance.type.PerformanceSource;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;

/**
 * 공구 성과 유입 확정값(12-03new 수정요청 I-5) — 공구 기간이 끝나면 원본 로그(쇼룸 방문 · 상품 상세 조회 · 게시물 노출)에서 센 숫자를 저장한다.
 * 원본 로그는 수집일 + 1년이 지나면 지워지므로, 성과 화면은 이 값이 있으면 이 값을 읽는다. 회원 ID · 방문자 식별값은 담지 않는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "group_buy_traffic_snapshot")
public class GroupBuyTrafficSnapshot {

    @Id
    @Column(name = "group_buy_id")
    private Long groupBuyId;

    @Column(name = "window_from", nullable = false)
    private LocalDateTime windowFrom;

    @Column(name = "window_to", nullable = false)
    private LocalDateTime windowTo;

    @Column(name = "visitor_count", nullable = false)
    private long visitorCount;

    @Column(name = "visit_count", nullable = false)
    private long visitCount;

    @Column(name = "visitor_follower_count", nullable = false)
    private long visitorFollowerCount;

    @Column(name = "internal_visitor_count", nullable = false)
    private long internalVisitorCount;

    @Column(name = "profile_link_visitor_count", nullable = false)
    private long profileLinkVisitorCount;

    @Column(name = "post_link_visitor_count", nullable = false)
    private long postLinkVisitorCount;

    @Column(name = "product_link_visitor_count", nullable = false)
    private long productLinkVisitorCount;

    @Column(name = "product_view_count", nullable = false)
    private long productViewCount;

    @Column(name = "product_viewer_count", nullable = false)
    private long productViewerCount;

    @Column(name = "post_id")
    private Long postId;

    @Column(name = "post_impression_count")
    private Long postImpressionCount;

    @Column(name = "post_viewer_count")
    private Long postViewerCount;

    @Column(name = "post_follower_viewer_count")
    private Long postFollowerViewerCount;

    @Column(name = "post_product_view_count")
    private Long postProductViewCount;

    @Column(name = "captured_at", nullable = false)
    private LocalDateTime capturedAt;

    /** 일별 · 시간대 확정값({@code group_buy_traffic_daily · hourly})을 저장한 시각(61 수정계획 8-2) — null 이면 아직 나누지 않았다. */
    @Column(name = "breakdown_at")
    private LocalDateTime breakdownAt;

    public static GroupBuyTrafficSnapshot of(Long groupBuyId, LocalDateTime from, LocalDateTime to,
                                             PerformanceFacts.Traffic traffic, Long postId, PostLog post,
                                             LocalDateTime now) {
        GroupBuyTrafficSnapshot s = new GroupBuyTrafficSnapshot();
        s.groupBuyId = groupBuyId;
        s.windowFrom = from;
        s.windowTo = to;
        s.visitorCount = traffic.visitorCount();
        s.visitCount = traffic.visitCount();
        s.visitorFollowerCount = traffic.visitorFollowerCount();
        Map<PerformanceSource, Long> bySource = traffic.visitorsBySource();
        s.internalVisitorCount = bySource.getOrDefault(PerformanceSource.INTERNAL, 0L);
        s.profileLinkVisitorCount = bySource.getOrDefault(PerformanceSource.PROFILE_LINK, 0L);
        s.postLinkVisitorCount = bySource.getOrDefault(PerformanceSource.POST_LINK, 0L);
        s.productLinkVisitorCount = bySource.getOrDefault(PerformanceSource.PRODUCT_LINK, 0L);
        s.productViewCount = traffic.productViewCount();
        s.productViewerCount = traffic.productViewerCount();
        if (postId != null && post != null) {
            s.postId = postId;
            s.postImpressionCount = post.impressionCount();
            s.postViewerCount = post.viewerCount();
            s.postFollowerViewerCount = post.followerViewerCount();
            s.postProductViewCount = post.productViewCount();
        }
        s.capturedAt = now;
        return s;
    }

    public PerformanceFacts.Traffic toTraffic() {
        Map<PerformanceSource, Long> bySource = new EnumMap<>(PerformanceSource.class);
        bySource.put(PerformanceSource.INTERNAL, internalVisitorCount);
        bySource.put(PerformanceSource.PROFILE_LINK, profileLinkVisitorCount);
        bySource.put(PerformanceSource.POST_LINK, postLinkVisitorCount);
        bySource.put(PerformanceSource.PRODUCT_LINK, productLinkVisitorCount);
        return new PerformanceFacts.Traffic(visitorCount, visitCount, bySource, visitorFollowerCount, productViewCount,
                productViewerCount);
    }

    /** 저장된 게시물 숫자 — 저장 때 연결 게시물이 {@code postId} 와 다르거나 없었으면 null. */
    public PostLog postLogFor(Long postId) {
        if (postId == null || !postId.equals(this.postId)) {
            return null;
        }
        return new PostLog(postImpressionCount, postViewerCount, postFollowerViewerCount, postProductViewCount);
    }

    /** 게시물 블록 중 원본 로그에서 세는 숫자 — 주문 · 좋아요는 원본이 지워지지 않아 저장하지 않는다. */
    public record PostLog(long impressionCount, long viewerCount, long followerViewerCount, long productViewCount) {
    }

    public void markBreakdown(LocalDateTime now) {
        this.breakdownAt = now;
    }
}
