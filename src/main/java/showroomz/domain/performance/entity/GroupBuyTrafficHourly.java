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
 * 공구 유입 시간대 확정값(61 수정계획 8-2 · 수정요청 AD-B) — {@link GroupBuyTrafficSnapshot} 과 같은 때 저장한다. 날짜 · 시는 KST.
 * 횟수만 둔다(시간대 고유 인원은 보고서가 쓰지 않는다). 기록이 없는 시간대는 행이 없다 = 0.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "group_buy_traffic_hourly",
        uniqueConstraints = @UniqueConstraint(name = "uk_group_buy_traffic_hourly",
                columnNames = {"group_buy_id", "stat_date", "stat_hour"}))
public class GroupBuyTrafficHourly {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "traffic_hourly_id")
    private Long id;

    @Column(name = "group_buy_id", nullable = false)
    private Long groupBuyId;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "stat_hour", nullable = false, columnDefinition = "TINYINT")
    private int statHour;

    @Column(name = "visit_count", nullable = false)
    private long visitCount;

    @Column(name = "product_view_count", nullable = false)
    private long productViewCount;

    @Column(name = "post_impression_count", nullable = false)
    private long postImpressionCount;

    public GroupBuyTrafficHourly(Long groupBuyId, LocalDate statDate, int statHour,
                                 long visitCount, long productViewCount, long postImpressionCount) {
        this.groupBuyId = groupBuyId;
        this.statDate = statDate;
        this.statHour = statHour;
        this.visitCount = visitCount;
        this.productViewCount = productViewCount;
        this.postImpressionCount = postImpressionCount;
    }
}
