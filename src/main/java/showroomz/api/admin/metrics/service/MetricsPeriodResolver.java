package showroomz.api.admin.metrics.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.admin.metrics.type.MetricsPeriodType;
import showroomz.api.admin.metrics.type.MetricsUnit;
import showroomz.global.config.properties.AdminProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 운영 지표 기간 규칙(68 계획 3-12 · AI-39 ② · AI-40 ① · 어드민 21 「화면 규칙」) — 날짜는 전부 <b>한국 날짜</b>이고 시작 · 끝을 모두
 * 포함한다. 기준은 어제까지다(오늘 숫자는 홈에서 본다).
 *
 * <p>비교는 언제나 바로 앞 기간 — 다 지난 기간은 앞 기간 전체, 진행 중이면 앞 기간의 같은 날수까지(앞 기간이 짧으면 그 끝까지), 직접 선택은
 * 바로 앞 같은 길이. 앞 기간이 서비스를 연 날({@code admin.metrics.service-open-date})보다 먼저 시작하면 견주지 않는다.
 */
@Component
@RequiredArgsConstructor
public class MetricsPeriodResolver {

    static final int RECENT_WEEKS = 8;
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    private final AdminProperties adminProperties;

    public Resolved resolve(MetricsPeriodType type, LocalDate date, LocalDate from, LocalDate to, LocalDateTime now) {
        LocalDate yesterday = KstDates.today(now).minusDays(1);
        LocalDate open = adminProperties.getMetrics().getServiceOpenDate();
        MetricsPeriodType target = type == null ? MetricsPeriodType.MONTH : type;
        Period current;
        if (target == MetricsPeriodType.CUSTOM) {
            if (from == null || to == null || to.isBefore(from) || !to.isBefore(from.plusYears(1))) {
                throw invalid("직접 선택 기간은 from ≤ to · 최대 1년입니다.");
            }
            LocalDate end = to.isAfter(yesterday) ? yesterday : to;
            current = new Period(from, end, end, from.format(YMD) + " ~ " + end.format(from.getYear() == end.getYear() ? MD : YMD));
        } else {
            current = calendar(target, date == null ? yesterday : date);
        }
        if (current.start().isAfter(yesterday)) {
            throw invalid("운영 지표는 어제까지만 볼 수 있습니다.");
        }
        if (open != null && current.fullEnd().isBefore(open)) {
            throw invalid("서비스를 연 날보다 앞 기간은 볼 수 없습니다.");
        }
        LocalDate end = current.fullEnd().isAfter(yesterday) ? yesterday : current.fullEnd();
        current = new Period(current.start(), end, current.fullEnd(), current.label());
        return new Resolved(target, current, compare(target, current, open), yesterday, open);
    }

    /** 기준 날짜가 든 주 · 월 · 분기 · 연. */
    private static Period calendar(MetricsPeriodType type, LocalDate date) {
        return switch (type) {
            case WEEK -> {
                LocalDate start = date.minusDays(date.getDayOfWeek().getValue() - 1L);
                yield full(start, start.plusDays(6), start.format(MD) + " ~ " + start.plusDays(6).format(MD));
            }
            case MONTH -> full(date.withDayOfMonth(1), YearMonth.from(date).atEndOfMonth(),
                    date.getYear() + "년 " + date.getMonthValue() + "월");
            case QUARTER -> {
                int quarter = (date.getMonthValue() - 1) / 3;
                LocalDate start = LocalDate.of(date.getYear(), quarter * 3 + 1, 1);
                yield full(start, start.plusMonths(3).minusDays(1), date.getYear() + "년 " + (quarter + 1) + "분기");
            }
            case YEAR -> full(LocalDate.of(date.getYear(), 1, 1), LocalDate.of(date.getYear(), 12, 31), date.getYear() + "년");
            case CUSTOM -> throw new IllegalArgumentException(type.name());
        };
    }

    private static Period full(LocalDate start, LocalDate end, String label) {
        return new Period(start, end, end, label);
    }

    private static Period compare(MetricsPeriodType type, Period current, LocalDate open) {
        long days = ChronoUnit.DAYS.between(current.start(), current.end());
        Period previous;
        if (type == MetricsPeriodType.CUSTOM) {
            previous = full(current.start().minusDays(days + 1), current.start().minusDays(1), "앞 " + (days + 1) + "일");
        } else {
            Period before = calendar(type, current.start().minusDays(1));
            LocalDate sameDay = before.start().plusDays(days);
            LocalDate end = !current.inProgress() || sameDay.isAfter(before.fullEnd()) ? before.fullEnd() : sameDay;
            String label = switch (type) {
                case WEEK -> "앞 주";
                case MONTH -> before.start().getMonthValue() + "월";
                default -> before.label().substring(before.label().indexOf(' ') + 1);
            };
            previous = new Period(before.start(), end, before.fullEnd(), label);
        }
        return open != null && previous.start().isBefore(open) ? null : previous;
    }

    // ------------------------------------------------------------------ 막대

    /** 이 기간 · 이 숫자에서 고를 수 있는 막대 단위 — 맨 앞이 처음 보이는 것이다. */
    public static List<MetricsUnit> units(Resolved period, MetricKey key) {
        boolean daily = key.isDaily();
        long length = ChronoUnit.DAYS.between(period.current().start(), period.current().fullEnd()) + 1;
        List<MetricsUnit> units = new ArrayList<>(switch (period.type()) {
            case WEEK -> daily ? List.of(MetricsUnit.DAY) : List.of(MetricsUnit.RECENT_WEEKS);
            case MONTH -> daily ? List.of(MetricsUnit.DAY, MetricsUnit.WEEK) : List.of(MetricsUnit.WEEK);
            case QUARTER -> daily ? List.of(MetricsUnit.WEEK, MetricsUnit.MONTH) : List.of(MetricsUnit.MONTH, MetricsUnit.WEEK);
            case YEAR -> List.of(MetricsUnit.MONTH);
            case CUSTOM -> length <= 14 ? (daily ? List.of(MetricsUnit.DAY) : List.of(MetricsUnit.RECENT_WEEKS))
                    : length <= 45 ? (daily ? List.of(MetricsUnit.DAY, MetricsUnit.WEEK) : List.of(MetricsUnit.WEEK))
                    : length <= 120 ? (daily ? List.of(MetricsUnit.WEEK, MetricsUnit.MONTH, MetricsUnit.DAY)
                            : List.of(MetricsUnit.WEEK, MetricsUnit.MONTH))
                    : List.of(MetricsUnit.MONTH);
        });
        if (key.isCumulative() && length > 6 && (daily || period.type() != MetricsPeriodType.WEEK)) {
            units.add(MetricsUnit.CUMULATIVE);
        }
        return units;
    }

    /** 고른 기간의 막대 — 달력에서 그 기간 전체(아직 오지 않은 날도 자리를 둔다). */
    public static List<Bucket> buckets(Resolved period, MetricsUnit unit) {
        if (unit != MetricsUnit.RECENT_WEEKS) {
            return split(period.current().start(), period.current().fullEnd(), unit);
        }
        LocalDate last = period.type() == MetricsPeriodType.WEEK ? period.current().start()
                : period.current().end().minusDays(period.current().end().getDayOfWeek().getValue() - 1L);
        List<Bucket> weeks = new ArrayList<>();
        for (int i = RECENT_WEEKS - 1; i >= 0; i--) {
            Bucket week = new Bucket(last.minusWeeks(i), last.minusWeeks(i).plusDays(6));
            if (period.serviceOpenDate() == null || !week.to().isBefore(period.serviceOpenDate())) {
                weeks.add(week);
            }
        }
        return weeks;
    }

    /**
     * 앞 기간의 막대 — i 번째가 {@link #buckets} 의 i 번째와 짝이다. 앞 기간의 끝까지 만들어 이번 기간보다 길 수 있다(일별). 주별은 요일이
     * 아니라 앞 기간의 같은 날짜로 맞춘다(09.01 ~ 06 은 08.01 ~ 06). 앞 기간에 없는 날짜면 그 자리는 {@code null}.
     */
    public static List<Bucket> compareBuckets(Resolved period, MetricsUnit unit) {
        if (period.compare() == null || unit == MetricsUnit.RECENT_WEEKS) {
            return List.of();
        }
        LocalDate start = period.compare().start();
        LocalDate end = period.compare().fullEnd();
        if (unit != MetricsUnit.WEEK) {
            return split(start, end, unit);
        }
        List<Bucket> current = buckets(period, unit);
        List<Bucket> previous = new ArrayList<>();
        for (int i = 0; i < current.size(); i++) {
            LocalDate from = start.plusDays(ChronoUnit.DAYS.between(period.current().start(), current.get(i).from()));
            LocalDate to = start.plusDays(ChronoUnit.DAYS.between(period.current().start(), current.get(i).to()));
            previous.add(from.isAfter(end) ? null
                    : new Bucket(from, i == current.size() - 1 || to.isAfter(end) ? end : to));
        }
        return previous;
    }

    private static List<Bucket> split(LocalDate from, LocalDate to, MetricsUnit unit) {
        List<Bucket> buckets = new ArrayList<>();
        for (LocalDate cursor = from; !cursor.isAfter(to); ) {
            LocalDate end = switch (unit) {
                case WEEK -> cursor.plusDays(7L - cursor.getDayOfWeek().getValue());
                case MONTH -> YearMonth.from(cursor).atEndOfMonth();
                default -> cursor;
            };
            end = end.isAfter(to) ? to : end;
            buckets.add(new Bucket(cursor, end));
            cursor = end.plusDays(1);
        }
        return buckets;
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_INPUT_VALUE, message);
    }

    /**
     * @param start   첫날
     * @param end     마지막 날 — 아직 다 지나지 않았으면 어제(비교 기간은 견주는 마지막 날)
     * @param fullEnd 달력에서 그 기간의 마지막 날
     */
    public record Period(LocalDate start, LocalDate end, LocalDate fullEnd, String label) {

        public boolean inProgress() {
            return end.isBefore(fullEnd);
        }
    }

    /** @param compare 견줄 앞 기간이 없으면 {@code null} */
    public record Resolved(MetricsPeriodType type, Period current, Period compare, LocalDate yesterday,
                           LocalDate serviceOpenDate) {
    }

    /** 막대 하나 — 시작 · 끝 날짜 모두 포함. */
    public record Bucket(LocalDate from, LocalDate to) {
    }
}
