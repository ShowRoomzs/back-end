package showroomz.api.admin.metrics.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.api.admin.metrics.service.MetricsSlice.Value;
import showroomz.api.admin.metrics.type.MetricKey;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 증감 적는 법 · 빨강 기준(AI-39 ④ · 어드민 21 「화면 규칙」) — 값이 없는 쪽 · 작은 수 · 나쁜 쪽이 다른 지표. */
@DisplayName("운영 지표 — 증감 · 빨강 기준")
class AdminMetricsDeltaTest {

    private static String kind(MetricKey key, Value current, Value previous) {
        return AdminMetricsQueryService.deltaKind(key, current, previous);
    }

    private static Double percent(MetricKey key, long current, long previous) {
        return AdminMetricsQueryService.deltaPercent(key, Value.of(previous),
                AdminMetricsQueryService.delta(Value.of(current), Value.of(previous)));
    }

    @Test
    @DisplayName("금액 · 건수 · ROI — 5% 이상 줄었을 때만 BAD, 개수는 둘 중 하나가 10 이상일 때만")
    void amountsAndCounts() {
        assertThat(kind(MetricKey.GMV, Value.of(950_000), Value.of(1_000_000))).isEqualTo("BAD");
        assertThat(kind(MetricKey.GMV, Value.of(960_000), Value.of(1_000_000))).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.GMV, Value.of(1_000_001), Value.of(1_000_000))).isEqualTo("GOOD");
        assertThat(kind(MetricKey.ACTIVE_CREATORS, Value.of(5), Value.of(6))).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.ACTIVE_CREATORS, Value.of(9), Value.of(10))).isEqualTo("BAD");
        assertThat(kind(MetricKey.ORDERS, Value.of(98), Value.of(100))).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.BRAND_ROI, Value.nullable(6.2), Value.nullable(7.5))).isEqualTo("BAD");
        assertThat(kind(MetricKey.BRAND_ROI, Value.nullable(7.3), Value.nullable(7.5))).isEqualTo("NEUTRAL");
    }

    @Test
    @DisplayName("비율 — 1%p 이상이고 앞뒤 분모가 모두 10 이상일 때만 BAD · 반품·교환율만 오르면 나쁨")
    void rates() {
        assertThat(kind(MetricKey.RETURN_EXCHANGE_RATE, Value.rate(4, 100), Value.rate(3, 100))).isEqualTo("BAD");
        assertThat(kind(MetricKey.RETURN_EXCHANGE_RATE, Value.rate(39, 1000), Value.rate(30, 1000))).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.RETURN_EXCHANGE_RATE, Value.rate(2, 100), Value.rate(3, 100))).isEqualTo("GOOD");
        assertThat(kind(MetricKey.BRAND_RECONTRACT_RATE, Value.rate(5, 6), Value.rate(12, 12))).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.ON_TIME_RATE, Value.rate(46, 49), Value.rate(36, 36))).isEqualTo("BAD");
    }

    @Test
    @DisplayName("신규 입점은 판정하지 않고, 견줄 값이 없으면 NEUTRAL")
    void neutral() {
        assertThat(kind(MetricKey.NEW_ONBOARDING, Value.of(1), Value.of(50))).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.GMV, Value.of(1), null)).isEqualTo("NEUTRAL");
        assertThat(kind(MetricKey.RETURN_EXCHANGE_RATE, Value.rate(1, 10), Value.rate(0, 0))).isEqualTo("NEUTRAL");
    }

    @Test
    @DisplayName("% — 다섯 숫자만 · 앞 기간이 10 미만이거나 10배 넘게 늘면 적지 않는다 · 줄면 음수")
    void deltaPercent() {
        assertThat(percent(MetricKey.ORDERS, 110, 100)).isEqualTo(10.0);
        assertThat(percent(MetricKey.ORDERS, 72, 100)).isEqualTo(-28.0);
        assertThat(percent(MetricKey.ORDERS, 100, 100)).isNull();
        assertThat(percent(MetricKey.ORDERS, 20, 9)).isNull();
        assertThat(percent(MetricKey.ORDERS, 110, 10)).isNull();
        assertThat(percent(MetricKey.ORDERS, 109, 10)).isEqualTo(990.0);
        assertThat(percent(MetricKey.CONTRACTS_ESTABLISHED, 34, 11)).isNull();
    }

    @Test
    @DisplayName("가운데 값 · 비율 — 짝수면 가운데 둘의 평균, 분모 0 이면 값 없음")
    void medianAndRate() {
        assertThat(MetricsSlice.median(List.of(400.0, 100.0, 300.0, 200.0))).isEqualTo(250.0);
        assertThat(MetricsSlice.median(List.of())).isNull();
        assertThat(Value.rate(4, 6).value()).isEqualTo(66.7);
        assertThat(Value.rate(0, 0).value()).isNull();
    }
}
