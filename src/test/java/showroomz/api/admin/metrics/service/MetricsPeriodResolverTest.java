package showroomz.api.admin.metrics.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.api.admin.metrics.service.MetricsPeriodResolver.Bucket;
import showroomz.api.admin.metrics.service.MetricsPeriodResolver.Resolved;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.admin.metrics.type.MetricsPeriodType;
import showroomz.api.admin.metrics.type.MetricsUnit;
import showroomz.global.config.properties.AdminProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 운영 지표 기간 · 막대 규칙(68 계획 3-12 · AI-39 ② · AI-40 ①) — 예시 날짜는 어드민 21 화면(오늘 = 2026.09.18 금)과 같다. */
@DisplayName("MetricsPeriodResolver — 주 · 월 · 분기 · 연 · 직접 선택 · 막대")
class MetricsPeriodResolverTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 18);

    private final AdminProperties properties = new AdminProperties();
    private final MetricsPeriodResolver resolver = new MetricsPeriodResolver(properties);

    private Resolved at(LocalDate today, MetricsPeriodType type, LocalDate date) {
        return resolver.resolve(type, date, null, null, now(today));
    }

    private Resolved custom(String from, String to) {
        return resolver.resolve(MetricsPeriodType.CUSTOM, null, d(from), d(to), now(TODAY));
    }

    private static LocalDateTime now(LocalDate today) {
        return KstDates.startOfDay(today).plusHours(10);
    }

    private static LocalDate d(String date) {
        return LocalDate.parse(date);
    }

    private static void check(MetricsPeriodResolver.Period period, String start, String end, String label) {
        assertThat(period.start()).isEqualTo(d(start));
        assertThat(period.end()).isEqualTo(d(end));
        assertThat(period.label()).isEqualTo(label);
    }

    @Test
    @DisplayName("처음 열면 어제가 든 달 — 어제까지 · 앞 달의 같은 날짜까지와 견준다. 1일에는 지난달 전체")
    void defaultIsMonthOfYesterday() {
        Resolved r = at(TODAY, null, null);
        assertThat(r.type()).isEqualTo(MetricsPeriodType.MONTH);
        check(r.current(), "2026-09-01", "2026-09-17", "2026년 9월");
        check(r.compare(), "2026-08-01", "2026-08-17", "8월");
        assertThat(r.current().fullEnd()).isEqualTo(d("2026-09-30"));
        assertThat(r.compare().fullEnd()).isEqualTo(d("2026-08-31"));

        Resolved first = at(d("2026-10-01"), null, null);
        check(first.current(), "2026-09-01", "2026-09-30", "2026년 9월");
        check(first.compare(), "2026-08-01", "2026-08-31", "8월");
        assertThat(first.current().inProgress()).isFalse();
    }

    @Test
    @DisplayName("3월 30일처럼 앞 달에 없는 날이면 앞 달 끝까지")
    void clampsToEndOfPreviousMonth() {
        check(at(d("2026-03-31"), MetricsPeriodType.MONTH, null).compare(), "2026-02-01", "2026-02-28", "2월");
    }

    @Test
    @DisplayName("주 · 분기 · 연 — 다 지난 기간은 앞 기간 전체, 진행 중이면 같은 날수까지")
    void calendarPeriods() {
        Resolved week = at(TODAY, MetricsPeriodType.WEEK, null);
        check(week.current(), "2026-09-14", "2026-09-17", "09.14 ~ 09.20");
        check(week.compare(), "2026-09-07", "2026-09-10", "앞 주");
        Resolved lastWeek = at(TODAY, MetricsPeriodType.WEEK, d("2026-09-13"));
        check(lastWeek.current(), "2026-09-07", "2026-09-13", "09.07 ~ 09.13");
        check(lastWeek.compare(), "2026-08-31", "2026-09-06", "앞 주");

        Resolved quarter = at(TODAY, MetricsPeriodType.QUARTER, null);
        check(quarter.current(), "2026-07-01", "2026-09-17", "2026년 3분기");
        check(quarter.compare(), "2026-04-01", "2026-06-18", "2분기"); // 화면 B4
        check(at(TODAY, MetricsPeriodType.QUARTER, d("2026-05-05")).compare(), "2026-01-01", "2026-03-31", "1분기");

        Resolved year = at(TODAY, MetricsPeriodType.YEAR, null);
        check(year.current(), "2026-01-01", "2026-09-17", "2026년");
        assertThat(year.compare().label()).isEqualTo("2025년");
    }

    @Test
    @DisplayName("직접 선택 — 바로 앞 같은 길이 · 어제까지로 줄임 · 최대 1년 · 거꾸로거나 오늘부터면 400")
    void customPeriod() {
        Resolved r = custom("2026-08-15", "2026-09-10");
        check(r.current(), "2026-08-15", "2026-09-10", "2026.08.15 ~ 09.10");
        check(r.compare(), "2026-07-19", "2026-08-14", "앞 27일"); // 화면 B7
        check(custom("2026-09-10", "2026-12-31").current(), "2026-09-10", "2026-09-17", "2026.09.10 ~ 09.17");
        assertThat(custom("2025-09-10", "2026-09-09").current().end()).isEqualTo(d("2026-09-09")); // 꼭 1년

        assertThatThrownBy(() -> custom("2025-09-10", "2026-09-10")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> custom("2026-09-10", "2026-09-09")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> custom("2026-09-18", "2026-09-18")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> at(TODAY, MetricsPeriodType.CUSTOM, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> at(TODAY, MetricsPeriodType.MONTH, d("2026-10-01"))).isInstanceOf(BusinessException.class);
        // 이번 달 안의 앞날은 그 달을 고른 것이다
        assertThat(at(TODAY, MetricsPeriodType.MONTH, d("2026-09-30")).current().end()).isEqualTo(d("2026-09-17"));
    }

    @Test
    @DisplayName("서비스를 연 날 — 앞 기간이 그보다 먼저 시작하면 견주지 않고, 그보다 앞 기간은 400")
    void serviceOpenDate() {
        properties.getMetrics().setServiceOpenDate(d("2026-04-01"));
        assertThat(at(TODAY, MetricsPeriodType.QUARTER, null).compare()).isNotNull();
        assertThat(at(TODAY, MetricsPeriodType.MONTH, d("2026-04-10")).compare()).isNull();
        assertThat(at(TODAY, MetricsPeriodType.YEAR, null).compare()).isNull();
        assertThatThrownBy(() -> at(TODAY, MetricsPeriodType.MONTH, d("2026-03-31"))).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("막대 단위 — 화면 「기간마다 고를 수 있는 막대 단위」 표 그대로 · 누적은 5개 숫자만")
    void units() {
        MetricsUnit d = MetricsUnit.DAY;
        MetricsUnit w = MetricsUnit.WEEK;
        MetricsUnit m = MetricsUnit.MONTH;
        MetricsUnit r = MetricsUnit.RECENT_WEEKS;
        record Case(Resolved period, List<MetricsUnit> buyers, List<MetricsUnit> rate) {
        }
        List<Case> cases = List.of(
                new Case(at(TODAY, MetricsPeriodType.WEEK, null), List.of(d), List.of(r)),
                new Case(at(TODAY, MetricsPeriodType.MONTH, null), List.of(d, w), List.of(w)),
                new Case(at(TODAY, MetricsPeriodType.QUARTER, null), List.of(w, m), List.of(m, w)),
                new Case(at(TODAY, MetricsPeriodType.YEAR, null), List.of(m), List.of(m)),
                new Case(custom("2026-09-01", "2026-09-14"), List.of(d), List.of(r)),
                new Case(custom("2026-09-01", "2026-09-15"), List.of(d, w), List.of(w)),
                new Case(custom("2026-08-01", "2026-09-15"), List.of(w, m, d), List.of(w, m)),
                new Case(custom("2026-05-01", "2026-08-29"), List.of(m), List.of(m)));
        for (Case c : cases) {
            assertThat(MetricsPeriodResolver.units(c.period(), MetricKey.BUYERS)).as(c.period().current().label())
                    .isEqualTo(c.buyers());
            assertThat(MetricsPeriodResolver.units(c.period(), MetricKey.RETURN_EXCHANGE_RATE)).isEqualTo(c.rate());
        }
        Resolved month = at(TODAY, MetricsPeriodType.MONTH, null);
        assertThat(MetricsPeriodResolver.units(month, MetricKey.GMV)).containsExactly(d, w, MetricsUnit.CUMULATIVE);
        assertThat(MetricsPeriodResolver.units(month, MetricKey.CONTRACTS_ESTABLISHED)).containsExactly(w, MetricsUnit.CUMULATIVE);
        assertThat(MetricsPeriodResolver.units(at(TODAY, MetricsPeriodType.WEEK, null), MetricKey.NEW_ONBOARDING))
                .containsExactly(r);
    }

    @Test
    @DisplayName("주별 막대 — 월요일부터 · 잘린 주는 잘린 만큼 · 앞 기간은 같은 날짜로 맞추고 끝까지")
    void weeklyBuckets() {
        Resolved r = at(TODAY, MetricsPeriodType.MONTH, null);
        assertThat(MetricsPeriodResolver.buckets(r, MetricsUnit.WEEK)).containsExactly(
                new Bucket(d("2026-09-01"), d("2026-09-06")), new Bucket(d("2026-09-07"), d("2026-09-13")),
                new Bucket(d("2026-09-14"), d("2026-09-20")), new Bucket(d("2026-09-21"), d("2026-09-27")),
                new Bucket(d("2026-09-28"), d("2026-09-30")));
        assertThat(MetricsPeriodResolver.compareBuckets(r, MetricsUnit.WEEK)).containsExactly(
                new Bucket(d("2026-08-01"), d("2026-08-06")), new Bucket(d("2026-08-07"), d("2026-08-13")),
                new Bucket(d("2026-08-14"), d("2026-08-20")), new Bucket(d("2026-08-21"), d("2026-08-27")),
                new Bucket(d("2026-08-28"), d("2026-08-31")));

        // 앞 달이 짧으면 없는 날짜의 자리는 비운다 — 같은 날을 두 번 세지 않는다
        Resolved march = at(d("2026-04-10"), MetricsPeriodType.MONTH, d("2026-03-31"));
        List<Bucket> february = MetricsPeriodResolver.compareBuckets(march, MetricsUnit.WEEK);
        assertThat(MetricsPeriodResolver.buckets(march, MetricsUnit.WEEK)).hasSize(february.size());
        assertThat(february.get(february.size() - 2).to()).isEqualTo(d("2026-02-28"));
        assertThat(february.get(february.size() - 1)).isNull();
    }

    @Test
    @DisplayName("일별 · 월별 · 최근 8주 — 아직 오지 않은 날도 자리를 두고, 앞 기간은 끝까지")
    void otherBuckets() {
        Resolved month = at(TODAY, MetricsPeriodType.MONTH, null);
        assertThat(MetricsPeriodResolver.buckets(month, MetricsUnit.DAY)).hasSize(30);
        assertThat(MetricsPeriodResolver.compareBuckets(month, MetricsUnit.DAY)).hasSize(31);
        assertThat(MetricsPeriodResolver.buckets(at(TODAY, MetricsPeriodType.QUARTER, null), MetricsUnit.MONTH))
                .extracting(Bucket::from).containsExactly(d("2026-07-01"), d("2026-08-01"), d("2026-09-01"));

        Resolved week = at(TODAY, MetricsPeriodType.WEEK, d("2026-09-08"));
        List<Bucket> weeks = MetricsPeriodResolver.buckets(week, MetricsUnit.RECENT_WEEKS);
        assertThat(weeks).hasSize(8);
        assertThat(weeks.get(0).from()).isEqualTo(d("2026-07-20"));
        assertThat(weeks.get(7)).isEqualTo(new Bucket(d("2026-09-07"), d("2026-09-13")));
        assertThat(MetricsPeriodResolver.compareBuckets(week, MetricsUnit.RECENT_WEEKS)).isEmpty();
    }
}
