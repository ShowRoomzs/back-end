package showroomz.domain.order.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** 취소 요청 검토 중 발송기한 멈춤의 시간 계산(1220 수정계획 3-1) — 남은 영업 시간을 재고 그만큼 뒤로 민다. */
@DisplayName("발송기한 멈춤 계산")
class ShipDuePauseTest {

    private final BusinessCalendar calendar = new BusinessCalendar(new String[0]);
    private final BusinessDayCalculator calculator = new BusinessDayCalculator(calendar);
    private final ShipDuePolicy policy = new ShipDuePolicy(calculator);

    @Test
    @DisplayName("평일 안에서 멈췄다 풀면 멈춘 시간만큼 그대로 밀린다")
    void weekday() {
        // 월요일 10시에 멈춤 · 기한은 수요일 15시 직전.
        OrderDeliveryGroup group = paused(at(24, 10, 0), kst(2026, 8, 26, 14, 59, 59));

        assertThat(policy.remainingMinutes(group)).isEqualTo((2 * 24 + 5) * 60L - 1);
        assertThat(policy.resumedDueAt(group, at(25, 10, 0))).isEqualTo(kst(2026, 8, 27, 14, 59, 59));
    }

    @Test
    @DisplayName("주말은 남은 시간에 들지 않는다 — 주말에 풀어도 월요일 0시부터 이어서 센다")
    void weekendIsNotCounted() {
        // KST 금 19:00 멈춤 · 월요일 끝이 기한 → 남은 영업 시간 = 금 5시간 + 월 24시간.
        LocalDateTime pausedAt = kst(2026, 8, 21, 19, 0, 0);
        LocalDateTime dueAt = kst(2026, 8, 24, 23, 59, 59);
        OrderDeliveryGroup group = paused(pausedAt, dueAt);
        assertThat(policy.remainingSeconds(group)).isEqualTo(29 * 3600L - 1);

        // 토요일 낮에 풀려도 월요일 0시부터 센다 → 화요일 새벽 5시.
        assertThat(policy.resumedDueAt(group, kst(2026, 8, 22, 12, 0, 0))).isEqualTo(kst(2026, 8, 25, 4, 59, 59));
        // 같은 금요일 1시간 뒤에 풀면 기한도 1시간만 밀린다 → 화요일 새벽 1시.
        assertThat(policy.resumedDueAt(group, kst(2026, 8, 21, 20, 0, 0))).isEqualTo(kst(2026, 8, 25, 0, 59, 59));
    }

    @Test
    @DisplayName("공휴일도 건너뛴다")
    void holiday() {
        calendar.replaceRegisteredHolidays(Set.of(LocalDate.of(2026, 8, 25)));
        OrderDeliveryGroup group = paused(kst(2026, 8, 24, 12, 0, 0), kst(2026, 8, 24, 23, 59, 59));

        // 남은 12시간 − 1초를 화요일(공휴일)에 풀면 수요일 정오 직전이다.
        assertThat(policy.resumedDueAt(group, kst(2026, 8, 25, 9, 0, 0))).isEqualTo(kst(2026, 8, 26, 11, 59, 59));
    }

    @Test
    @DisplayName("멈추기 전에 이미 지난 기한은 풀어도 그대로 — 남은 시간 0")
    void alreadyOverdue() {
        LocalDateTime dueAt = at(24, 10, 0);
        OrderDeliveryGroup group = paused(at(24, 11, 0), dueAt);

        assertThat(policy.remainingMinutes(group)).isZero();
        assertThat(policy.resumedDueAt(group, at(28, 11, 0))).isEqualTo(dueAt);
    }

    @Test
    @DisplayName("기한이 아직 없거나 멈추지 않았으면 남은 시간이 없다")
    void nothingToMeasure() {
        assertThat(policy.remainingMinutes(paused(at(24, 11, 0), null))).isNull();
        assertThat(policy.resumedDueAt(paused(at(24, 11, 0), null), at(25, 11, 0))).isNull();
        assertThat(policy.remainingMinutes(paused(null, at(25, 11, 0)))).isNull();
    }

    private static OrderDeliveryGroup paused(LocalDateTime pausedAt, LocalDateTime dueAt) {
        OrderDeliveryGroup group = mock(OrderDeliveryGroup.class);
        given(group.isShipDuePaused()).willReturn(pausedAt != null);
        given(group.getShipDuePausedAt()).willReturn(pausedAt);
        given(group.getShipDueAt()).willReturn(dueAt);
        return group;
    }

    private static LocalDateTime at(int day, int hour, int minute) {
        return kst(2026, 8, day, hour, minute, 0);
    }

    /** 한국 시각을 저장 시각으로. */
    private static LocalDateTime kst(int year, int month, int day, int hour, int minute, int second) {
        return KstDates.fromKst(LocalDateTime.of(year, month, day, hour, minute, second));
    }
}
