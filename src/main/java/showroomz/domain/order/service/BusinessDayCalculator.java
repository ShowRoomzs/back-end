package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 클레임 기한 계산(35 설계서 1-7) — 기산 시각이 비영업일이면 <b>다음 영업일을 기산일로</b> 보고 + N영업일, 그 날의 끝
 * (23:59:59)이 기한이다. 금요일 18시 신청 + 2영업일 = 다음 화요일 끝 · 토요일 입고 확인 + 2영업일 = 수요일 끝.
 *
 * <p>영업일 판정은 공용 {@link BusinessCalendar}를 쓴다(주말 + 설정된 공휴일). 규칙은 잠정이다(§35-9 #10) —
 * 기한은 발급 시점에 계산해 저장하므로, 규칙이 바뀌어도 이미 발급된 기한은 움직이지 않는다.
 */
@Component
@RequiredArgsConstructor
public class BusinessDayCalculator {

    private final BusinessCalendar businessCalendar;

    /** 기산 시각의 한국 날짜부터 센 기한 — 그 한국 날짜의 23:59:59 를 서버 시각으로(58 계획 3-3). */
    public LocalDateTime dueAt(LocalDateTime from, int businessDays) {
        LocalDate base = KstDates.toKstDate(from);
        while (!businessCalendar.isBusinessDay(base)) {
            base = base.plusDays(1);
        }
        return KstDates.endOfDay(businessCalendar.addBusinessDays(base, businessDays));
    }

    /**
     * 「기산 + N영업일」 기한이 지났을 수 있는 기산 시각의 경계 — 기산 시각이 이 값보다 앞인 건만 후보다. 주말 기산은 하루 일찍 걸릴 수
     * 있어 최종 판정은 {@link #dueAt}으로 한 번 더 한다. 후보를 넓게 집는 조회가 쓴다.
     */
    public LocalDateTime dueElapsedCandidateBefore(LocalDateTime now, int businessDays) {
        return KstDates.startOfDay(businessCalendar.latestStartToFinishBefore(KstDates.today(now), businessDays).plusDays(1));
    }

    /**
     * 두 시각 사이의 영업 시간(초) — 영업일은 한국 날짜 하루 24시간으로, 주말 · 공휴일은 0으로 센다. {@code to}가 앞이면 0.
     * 발송기한을 멈출 때 남은 시간이다(1220 수정계획 3-1).
     */
    public long businessSecondsBetween(LocalDateTime from, LocalDateTime to) {
        LocalDateTime cursor = KstDates.toKst(from).truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime end = KstDates.toKst(to).truncatedTo(ChronoUnit.SECONDS);
        long seconds = 0;
        while (cursor.isBefore(end)) {
            LocalDateTime nextDay = cursor.toLocalDate().plusDays(1).atStartOfDay();
            LocalDateTime until = nextDay.isBefore(end) ? nextDay : end;
            if (businessCalendar.isBusinessDay(cursor.toLocalDate())) {
                seconds += ChronoUnit.SECONDS.between(cursor, until);
            }
            cursor = nextDay;
        }
        return seconds;
    }

    /** {@code from}부터 영업 시간 {@code seconds}초가 지난 시각 — {@link #businessSecondsBetween}의 역. 비영업일은 건너뛴다. */
    public LocalDateTime plusBusinessSeconds(LocalDateTime from, long seconds) {
        LocalDateTime cursor = KstDates.toKst(from).truncatedTo(ChronoUnit.SECONDS);
        long left = seconds;
        while (true) {
            LocalDate day = cursor.toLocalDate();
            LocalDateTime nextDay = day.plusDays(1).atStartOfDay();
            if (businessCalendar.isBusinessDay(day)) {
                long today = ChronoUnit.SECONDS.between(cursor, nextDay);
                if (left < today) {
                    return KstDates.fromKst(cursor.plusSeconds(left));
                }
                left -= today;
                if (left == 0) {
                    // 자정에 딱 떨어지면 그 영업일의 끝으로 적는다 — 다음 날(휴일일 수 있다) 0시로 보이지 않게.
                    return KstDates.fromKst(nextDay.minusSeconds(1));
                }
            }
            cursor = nextDay;
        }
    }

    /** 달력일 기한 — {@code from}의 한국 날짜 + N일의 끝. 회수 송장 등록 기한 · 재발송비 결제 기한이 쓴다. */
    public static LocalDateTime endOfDayAfter(LocalDateTime from, int days) {
        return KstDates.endOfDay(KstDates.toKstDate(from).plusDays(days));
    }
}
