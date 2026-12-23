package showroomz.domain.performance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * 공구 유입 일별 확정값(61 수정계획 8-2 · 수정요청 AD-A) — {@link GroupBuyTrafficSnapshot} 과 같은 때 저장한다. 날짜는 KST.
 * 고유 인원은 그날 안에서 센 값이라 여러 날을 더하면 기간 고유 인원이 아니다(기간 값은 {@link GroupBuyTrafficSnapshot}).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "group_buy_traffic_daily",
        uniqueConstraints = @UniqueConstraint(name = "uk_group_buy_traffic_daily", columnNames = {"group_buy_id", "stat_date"}))
public class GroupBuyTrafficDaily {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "traffic_daily_id")
    private Long id;

    @Column(name = "group_buy_id", nullable = false)
    private Long groupBuyId;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "visit_count", nullable = false)
    private long visitCount;

    @Column(name = "visitor_count", nullable = false)
    private long visitorCount;

    @Column(name = "product_view_count", nullable = false)
    private long productViewCount;

    @Column(name = "product_viewer_count", nullable = false)
    private long productViewerCount;

    @Column(name = "post_impression_count", nullable = false)
    private long postImpressionCount;

    @Column(name = "post_viewer_count", nullable = false)
    private long postViewerCount;

    public GroupBuyTrafficDaily(Long groupBuyId, LocalDate statDate, long visitCount, long visitorCount,
                                long productViewCount, long productViewerCount,
                                long postImpressionCount, long postViewerCount) {
        this.groupBuyId = groupBuyId;
        this.statDate = statDate;
        this.visitCount = visitCount;
        this.visitorCount = visitorCount;
        this.productViewCount = productViewCount;
        this.productViewerCount = productViewerCount;
        this.postImpressionCount = postImpressionCount;
        this.postViewerCount = postViewerCount;
    }
}
