package showroomz.domain.activitylog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.activitylog.service.ActivityLogFloor;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("원본 로그 경계로 기간 나누기(12-03new 수정요청 I-5)")
class ActivityLogFloorTest {

    private static final LocalDateTime FLOOR = LocalDateTime.of(2025, 12, 19, 0, 0);

    @Test
    @DisplayName("경계가 없거나 기간이 경계 뒤에서 시작하면 전부 원본")
    void allRaw() {
        LocalDateTime from = LocalDateTime.of(2025, 12, 1, 9, 0);
        assertThat(ActivityLogFloor.split(from, from.plusDays(30), null))
                .isEqualTo(new ActivityLogFloor.Split(null, null, from));
        LocalDateTime later = FLOOR.plusHours(1);
        ActivityLogFloor.Split split = ActivityLogFloor.split(later, later.plusDays(1), FLOOR);
        assertThat(split.hasRolled()).isFalse();
        assertThat(split.rawFrom()).isEqualTo(later);
    }

    @Test
    @DisplayName("경계에 걸치면 시작일 ~ 경계 전날은 집계, 경계부터는 원본 — 시작 시각이 낀 날은 하루 전체")
    void straddles() {
        LocalDateTime from = LocalDateTime.of(2025, 12, 10, 15, 0);
        ActivityLogFloor.Split split = ActivityLogFloor.split(from, FLOOR.plusDays(5), FLOOR);
        assertThat(split.rolledFromDate()).isEqualTo(LocalDate.of(2025, 12, 10));
        assertThat(split.rolledToDate()).isEqualTo(LocalDate.of(2025, 12, 19));
        assertThat(split.rawFrom()).isEqualTo(FLOOR);
    }

    @Test
    @DisplayName("기간이 통째로 경계 전이면 전부 집계 — 끝 시각이 낀 날까지 포함 · 원본 구간 없음")
    void allRolled() {
        LocalDateTime from = LocalDateTime.of(2025, 11, 1, 0, 0);
        ActivityLogFloor.Split split = ActivityLogFloor.split(from, LocalDateTime.of(2025, 11, 20, 18, 0), FLOOR);
        assertThat(split.rolledFromDate()).isEqualTo(LocalDate.of(2025, 11, 1));
        assertThat(split.rolledToDate()).isEqualTo(LocalDate.of(2025, 11, 21));
        assertThat(split.rawFrom()).isNull();
    }
}
