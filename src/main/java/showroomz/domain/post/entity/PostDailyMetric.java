package showroomz.domain.post.entity;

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
 * 게시물 일자별 지표(12-03new 수정요청 I-5) — 원본 로그를 지우기 전에 그날의 노출 · 고유 조회자 · 귀속 쇼룸 방문을 옮겨 둔다.
 * 지표 화면은 원본 로그가 지워진 구간({@code activity_log_retention_state.raw_floor} 이전)만 이 표를 읽는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "post_daily_metric",
        uniqueConstraints = @UniqueConstraint(name = "uk_post_daily_metric", columnNames = {"post_id", "metric_date"}))
public class PostDailyMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "post_daily_metric_id")
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "metric_date", nullable = false)
    private LocalDate metricDate;

    @Column(name = "impression_count", nullable = false)
    private long impressionCount;

    @Column(name = "viewer_count", nullable = false)
    private long viewerCount;

    @Column(name = "attributed_visit_count", nullable = false)
    private long attributedVisitCount;

    public PostDailyMetric(Long postId, LocalDate metricDate, long impressionCount, long viewerCount,
                           long attributedVisitCount) {
        this.postId = postId;
        this.metricDate = metricDate;
        this.impressionCount = impressionCount;
        this.viewerCount = viewerCount;
        this.attributedVisitCount = attributedVisitCount;
    }
}
