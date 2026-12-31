package showroomz.api.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 어드민 운영 지표(68 계획 3-12 · ui-admin-21-metrics rev.12) — 날짜는 전부 한국 날짜이고 시작 · 끝을 모두 포함한다. */
public final class AdminMetricsDto {

    private AdminMetricsDto() {
    }

    @Schema(name = "AdminMetrics")
    public record Response(
            @Schema(description = "적용된 기간 단위 — 생략하면 MONTH", example = "MONTH") String periodType,
            Period period,
            @Schema(description = "견준 앞 기간 — 서비스를 열기 전이면 null(증감 · 회색 선을 그리지 않는다)", nullable = true) Period compare,
            @Schema(description = "볼 수 있는 마지막 날(어제) — 다음 기간 화살표를 여기서 멈춘다", example = "2026-09-17") LocalDate lastDate,
            @Schema(description = "서비스를 연 날 — 이전 기간 화살표를 여기서 멈춘다. 정하지 않았으면 null", nullable = true)
            LocalDate serviceOpenDate,
            @Schema(description = "숫자 18개 — 화면 왼쪽 목록 순서") List<Metric> metrics,
            @Schema(description = "계산에 쓴 시각 — 같은 기간은 10분까지 다시 계산하지 않는다") LocalDateTime asOf
    ) {
    }

    @Schema(name = "AdminMetricsPeriod")
    public record Period(
            @Schema(description = "첫날(포함)", example = "2026-09-01") LocalDate from,
            @Schema(description = "마지막 날(포함) — 아직 다 지나지 않은 기간은 어제, 비교 기간은 견주는 마지막 날", example = "2026-09-17")
            LocalDate to,
            @Schema(description = "달력에서 그 기간의 마지막 날", example = "2026-09-30") LocalDate fullTo,
            @Schema(description = "`to` 가 `fullTo` 보다 앞이다 — 이번 기간은 아직 진행 중 · 비교 기간은 같은 날짜까지만 견준다", example = "true")
            boolean partial,
            @Schema(description = "「2026년 9월」 · 「09.14 ~ 09.20」 · 비교는 「8월」 · 「앞 주」 · 「앞 27일」", example = "2026년 9월") String label
    ) {
    }

    @Schema(name = "AdminMetric")
    public record Metric(
            @Schema(example = "SALES") String group,
            @Schema(example = "판매") String groupLabel,
            @Schema(example = "GMV") String key,
            @Schema(example = "거래액") String label,
            @Schema(description = "세는 법 한 줄", example = "결제한 날 기준 · 취소한 주문도 포함") String definition,
            @Schema(description = "COUNT · AMOUNT · RATE(%) · RATIO(배)", example = "AMOUNT") String valueType,
            @Schema(example = "원") String unit,
            Figure current,
            @Schema(description = "앞 기간 값 — 견줄 앞 기간이 없으면 null", nullable = true) Figure previous,
            @Schema(description = "차이 — 비율은 %p. 둘 중 하나라도 계산할 수 없으면 null", example = "5639640", nullable = true) Double delta,
            @Schema(description = "차이(%) — 거래액 · 주문 · 공구당 거래액 · 구매 소비자 · 신규 가입만. 앞 기간이 10 미만이거나 10배 넘게 늘면 null"
                    + "(차이만 적는다)", example = "10.5", nullable = true) Double deltaPercent,
            @Schema(description = "BAD 만 빨간 글자 — 나쁜 쪽이면서 금액 · 건수 · ROI 는 5% 이상, 비율은 1%p 이상일 때. 비율은 앞뒤 기간의 분모가 "
                    + "모두 10 이상, 개수는 둘 중 하나가 10 이상일 때만. 그 밖은 GOOD · NEUTRAL", example = "GOOD") String deltaKind
    ) {
    }

    @Schema(name = "AdminMetricFigure")
    public record Figure(
            @Schema(description = "값 — 계산할 수 없으면 null(「—」)", example = "2.3", nullable = true) Double value,
            @Schema(description = "비율의 분자(「1,652건 중 38건」의 38)", example = "38", nullable = true) Long numerator,
            @Schema(description = "비율의 분모", example = "1652", nullable = true) Long denominator,
            @Schema(description = "값에 딸린 숫자 — 거래액 · 반품·교환율 · 판매한 공구 · 신규 입점만", nullable = true) Detail detail
    ) {
    }

    @Schema(name = "AdminMetricDetail", description = "값에 딸린 숫자 — 그 지표의 것만 채운다")
    public record Detail(
            @Schema(description = "거래액 — 예상 수수료(정상 요율 2%로 계산 · 청구 금액이 아니다)", example = "1183332", nullable = true)
            Long expectedFee,
            @Schema(description = "반품·교환율 — 브랜드 책임 반품 건수", example = "16", nullable = true) Long brandFaultReturns,
            @Schema(description = "판매한 공구 — 판매 중", example = "3", nullable = true) Long selling,
            @Schema(description = "판매한 공구 — 종료", example = "12", nullable = true) Long ended,
            @Schema(description = "신규 입점 — 브랜드(곳)", example = "1", nullable = true) Long brands,
            @Schema(description = "신규 입점 — 인플루언서(명)", example = "2", nullable = true) Long creators
    ) {
    }

    // ------------------------------------------------------------------ 그래프

    @Schema(name = "AdminMetricChart")
    public record Chart(
            @Schema(example = "GMV") String key,
            @Schema(description = "그린 막대 단위", example = "DAY") String unit,
            @Schema(description = "이 기간에서 고를 수 있는 단위 — 맨 앞이 기본") List<UnitOption> units,
            Period period,
            @Schema(nullable = true) Period compare,
            @Schema(description = "고른 기간의 막대 — 아직 오지 않은 날도 자리를 둔다(`figure = null`)") List<Point> points,
            @Schema(description = "회색 선 — i 번째가 `points[i]` 와 짝이다. 앞 기간의 끝까지 내려 일별은 `points` 보다 길 수 있고, 앞 기간에 "
                    + "없는 날짜의 자리는 null 이다. 견줄 기간이 없거나 최근 8주면 빈 목록") List<Point> previousPoints
    ) {
    }

    @Schema(name = "AdminMetricUnitOption")
    public record UnitOption(
            @Schema(description = "DAY · WEEK · MONTH · RECENT_WEEKS · CUMULATIVE", example = "DAY") String unit,
            @Schema(example = "일별") String label
    ) {
    }

    @Schema(name = "AdminMetricPoint")
    public record Point(
            @Schema(description = "막대의 첫날(포함) — 막대를 눌렀을 때 표 조회의 `bucket` 에 넣는다", example = "2026-09-01") LocalDate from,
            @Schema(description = "막대의 마지막 날(포함)", example = "2026-09-06") LocalDate to,
            @Schema(description = "「09.01」 · 「09.01 ~ 06」 · 「9월」", example = "09.01 ~ 06") String label,
            @Schema(description = "값 — 아직 오지 않은 막대는 null. 누적은 첫날부터 더한 값", nullable = true) Figure figure,
            @Schema(description = "아직 다 지나지 않은 막대(옅은 파랑)", example = "false") boolean partial,
            @Schema(description = "고른 기간 안의 막대 — 최근 8주에서 고른 주만 진하게", example = "true") boolean inPeriod
    ) {
    }

    // ------------------------------------------------------------------ 표

    @Schema(name = "AdminMetricTable")
    public record Table(
            @Schema(example = "GMV") String key,
            @Schema(description = "줄 기준 — 거래액 · 주문 · 반품·교환율만(GROUP_BUY · BRAND · CREATOR). 나머지는 null", example = "BRAND",
                    nullable = true) String by,
            @Schema(description = "「공구별」 · 「종료된 공구」 · 「쇼룸별」 · 「할 일별」 …", example = "브랜드별") String title,
            @Schema(description = "표가 센 구간의 첫날 — 막대를 눌렀으면 그 막대") LocalDate from,
            @Schema(description = "표가 센 구간의 마지막 날") LocalDate to,
            @Schema(description = "줄을 누르면 가는 상세 — GROUP_BUY · BRAND · CREATOR. 없으면 null", example = "BRAND", nullable = true)
            String targetType,
            @Schema(description = "열 이름 — 증감 열은 뺀다(`deltaColumn`)") List<String> columns,
            @Schema(description = "굵게 적는 열의 자리(0부터) — 없으면 null", example = "3", nullable = true) Integer highlight,
            @Schema(description = "증감 열 — 공구별 표이거나 견줄 앞 기간이 없으면 null", nullable = true) DeltaColumn deltaColumn,
            @Schema(description = "줄 전부 — 앞 기간에만 있던 줄도 0 으로 넣는다") List<Row> rows
    ) {
    }

    @Schema(name = "AdminMetricDeltaColumn")
    public record DeltaColumn(
            @Schema(description = "「증감」 · 「공구 증감」 · 「계약 증감」", example = "증감") String label,
            @Schema(description = "COUNT · AMOUNT · RATE(%p)", example = "AMOUNT") String valueType,
            @Schema(description = "차이 뒤에 붙는 글자 — 금액은 빈 글자", example = "명") String unit
    ) {
    }

    @Schema(name = "AdminMetricTableRow")
    public record Row(
            @Schema(description = "`targetType` 의 id", example = "12", nullable = true) Long targetId,
            @Schema(description = "`columns` 순서의 칸 글자") List<String> cells,
            @Schema(description = "앞 기간 값 — 증감 열이 견주는 숫자", example = "4191000", nullable = true) Double previous,
            @Schema(description = "차이 — 계산할 수 없으면 null(「—」) · 0 이면 「변화 없음」", example = "13853100", nullable = true) Double delta
    ) {
    }
}
