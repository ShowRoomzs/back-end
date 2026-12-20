package showroomz.domain.activitylog.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.activitylog.entity.ActivityLogRetentionState;
import showroomz.domain.activitylog.repository.ActivityLogRetentionStateRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 원본 로그 경계(12-03new 수정요청 I-3 · I-5) — 이 시각 이전 구간은 원본 로그가 지워져 일자별 집계에서 읽어야 한다. 아직 아무것도 지우지
 * 않았으면 null 이고, 화면은 전부 원본에서 읽는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ActivityLogFloor {

    private final ActivityLogRetentionStateRepository stateRepository;

    public LocalDateTime current() {
        return stateRepository.findById(ActivityLogRetentionState.KEY)
                .map(ActivityLogRetentionState::getRawFloor)
                .orElse(null);
    }

    /**
     * [from, to) 를 집계 구간 · 원본 구간으로 나눈다. 집계는 일 단위라 경계에 걸친 날은 하루 전체가 들어간다(1년 넘은 구간만 해당).
     *
     * @param floor {@link #current()} — null 이면 집계 구간이 없다
     */
    public static Split split(LocalDateTime from, LocalDateTime to, LocalDateTime floor) {
        if (floor == null || !from.isBefore(floor)) {
            return new Split(null, null, from);
        }
        LocalDateTime rolledEnd = to.isBefore(floor) ? to : floor;
        LocalDate toDate = rolledEnd.toLocalTime().equals(java.time.LocalTime.MIDNIGHT)
                ? rolledEnd.toLocalDate() : rolledEnd.toLocalDate().plusDays(1);
        LocalDateTime rawFrom = to.isAfter(floor) ? floor : null;
        return new Split(from.toLocalDate(), toDate, rawFrom);
    }

    /**
     * @param rolledFromDate 집계 구간 시작일(포함) — 집계 구간이 없으면 null
     * @param rolledToDate   집계 구간 끝일(미포함)
     * @param rawFrom        원본 구간 시작(원본 구간 끝은 호출자의 to) — 원본 구간이 없으면 null
     */
    public record Split(LocalDate rolledFromDate, LocalDate rolledToDate, LocalDateTime rawFrom) {

        public boolean hasRolled() {
            return rolledFromDate != null && rolledFromDate.isBefore(rolledToDate);
        }
    }
}
