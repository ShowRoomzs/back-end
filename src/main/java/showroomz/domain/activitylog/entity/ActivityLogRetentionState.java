package showroomz.domain.activitylog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 활동 로그 보관 정리 진행 상태(12-03new 수정요청 I-3) — {@link #rawFloor} 이전의 원본 로그(게시물 노출 · 쇼룸 방문 · 상품 상세 조회)는
 * 지워졌고 그 구간의 게시물 숫자는 일자별 집계에 옮겨졌다. 지표 화면은 이 시각을 경계로 원본과 집계를 나눠 읽는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "activity_log_retention_state")
public class ActivityLogRetentionState {

    public static final String KEY = "ACTIVITY_LOG";

    @Id
    @Column(name = "state_key", length = 40)
    private String key;

    @Column(name = "raw_floor", nullable = false)
    private LocalDateTime rawFloor;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ActivityLogRetentionState(LocalDateTime rawFloor, LocalDateTime now) {
        this.key = KEY;
        this.rawFloor = rawFloor;
        this.updatedAt = now;
    }

    public void advanceTo(LocalDateTime rawFloor, LocalDateTime now) {
        this.rawFloor = rawFloor;
        this.updatedAt = now;
    }
}
