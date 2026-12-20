package showroomz.domain.post.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** 게시물 일자별 조회자 연령 · 성별 인원(12-03new 수정요청 I-5) — 라벨은 인사이트 화면과 같다. 연령은 집계일 기준이다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "post_daily_viewer_segment",
        uniqueConstraints = @UniqueConstraint(name = "uk_post_daily_viewer_segment",
                columnNames = {"post_id", "metric_date", "segment_type", "label"}))
public class PostDailyViewerSegment {

    public enum SegmentType { AGE, GENDER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "segment_id")
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "metric_date", nullable = false)
    private LocalDate metricDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "segment_type", nullable = false, length = 10)
    private SegmentType segmentType;

    @Column(name = "label", nullable = false, length = 20)
    private String label;

    @Column(name = "viewer_count", nullable = false)
    private long viewerCount;

    public PostDailyViewerSegment(Long postId, LocalDate metricDate, SegmentType segmentType, String label,
                                  long viewerCount) {
        this.postId = postId;
        this.metricDate = metricDate;
        this.segmentType = segmentType;
        this.label = label;
        this.viewerCount = viewerCount;
    }
}
