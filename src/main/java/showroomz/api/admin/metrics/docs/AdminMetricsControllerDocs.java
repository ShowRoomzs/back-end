package showroomz.api.admin.metrics.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.admin.metrics.dto.AdminMetricsDto;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.admin.metrics.type.MetricsPeriodType;
import showroomz.api.admin.metrics.type.MetricsTableBy;
import showroomz.api.admin.metrics.type.MetricsUnit;

import java.time.LocalDate;

@Tag(name = "Admin - Metrics", description = "관리자 운영 지표 API")
public interface AdminMetricsControllerDocs {

    String PERIOD_TYPE = "WEEK(월 ~ 일) · MONTH(기본) · QUARTER · YEAR · CUSTOM";
    String DATE = "기준 날짜 — 이 날이 든 주 · 월 · 분기 · 연을 본다. 생략하면 어제(1일에는 지난달). CUSTOM 이면 쓰지 않는다";
    String FROM = "CUSTOM 시작일(포함)";
    String TO = "CUSTOM 종료일(포함) — 어제보다 뒤면 어제까지로 줄인다";
    String BAD_REQUEST = "INVALID_INPUT_VALUE — 직접 선택 기간 오류(누락 · from > to · 1년 초과) · 어제보다 뒤의 기간 · 서비스를 연 날보다 앞 기간";
    String BUSY = "METRICS_BUSY — 같은 때에 다른 기간을 계산하고 있다. 잠시 뒤 다시 부른다";

    @Operation(
            summary = "운영 지표 — 숫자 18개",
            description = """
                    고른 기간의 숫자 18개를 한 번에 내립니다. 그래프와 표는 숫자를 고를 때 따로 부릅니다(`/{key}/chart` · `/{key}/table`).

                    **기간** — 어제까지. 다 지나지 않은 기간은 `period.to` 가 어제이고 `period.partial = true` 입니다. 비교(`compare`)는 언제나
                    바로 앞 기간입니다: 다 지난 기간은 앞 기간 전체, 진행 중이면 앞 기간의 같은 날짜까지(앞 기간이 짧으면 끝까지), 직접 선택은 바로 앞
                    같은 길이. 앞 기간이 서비스를 연 날보다 먼저 시작하면 `compare = null` 이고 증감이 없습니다.

                    **두 번 이상 비율** — 재공구율 · 재계약률 · 재구매율은 「기간의 마지막 날까지 두 번 이상 한」 비율입니다.

                    **기한 안에 처리** — 할 일 11가지(1:1 문의 답변 · 신고 게시물 검토 · 입점 심사 · 오픈 승인 · 변경 요청 · 계약 검토 · 상품 문의 삭제
                    요청 · 중단/조기 마감/해지 요청 · 반품 이의 판정 · 게시물 이의 신청 · 탈퇴 승인). 1:1 문의는 24시간(주말 · 공휴일 제외), 나머지는
                    접수일부터 3영업일입니다. 회원이 거두거나 저절로 닫힌 것은 세지 않습니다.

                    **빨강 여부** — `deltaKind = BAD` 일 때만 빨간 글자입니다(기준은 필드 설명).

                    저장하지 않는 집계이고, 같은 기간은 10분까지 다시 읽지 않습니다.

                    **권한:** ADMIN"""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공",
                    content = @Content(schema = @Schema(implementation = AdminMetricsDto.Response.class))),
            @ApiResponse(responseCode = "400", description = BAD_REQUEST),
            @ApiResponse(responseCode = "503", description = BUSY)
    })
    ResponseEntity<AdminMetricsDto.Response> getMetrics(
            @Parameter(description = PERIOD_TYPE, example = "MONTH") MetricsPeriodType periodType,
            @Parameter(description = DATE, example = "2026-09-17") LocalDate date,
            @Parameter(description = FROM, example = "2026-09-01") LocalDate from,
            @Parameter(description = TO, example = "2026-09-30") LocalDate to);

    @Operation(
            summary = "운영 지표 — 그래프",
            description = """
                    숫자 하나를 고른 기간의 막대로 나눈 값과 앞 기간의 값(회색 선)입니다. 비율은 막대마다 분자 · 분모를 함께 내립니다.

                    **막대 단위** — `units` 의 것만 고를 수 있고 맨 앞이 기본입니다.

                    | 기간 | 거래액 · 주문 · 구매 소비자 · 신규 가입 · 판매한 공구 | 나머지 숫자 |
                    |---|---|---|
                    | 주 | 일별 | 최근 8주 |
                    | 월 | 일별 · 주별 | 주별 |
                    | 분기 | 주별 · 월별 | 월별 · 주별 |
                    | 연 | 월별 | 월별 |
                    | 직접 선택 14일까지 | 일별 | 최근 8주 |
                    | 직접 선택 45일까지 | 일별 · 주별 | 주별 |
                    | 직접 선택 120일까지 | 주별 · 월별 · 일별 | 주별 · 월별 |
                    | 직접 선택 121일부터 | 월별 | 월별 |

                    거래액 · 주문 · 신규 가입 · 계약 성립 · 신규 입점은 `CUMULATIVE`(누적)도 있습니다.

                    주는 월요일부터이고 기간의 처음과 끝에서 잘린 만큼만 셉니다. 회색 선은 요일이 아니라 앞 기간의 같은 날짜로 맞춥니다(09.01 ~ 06 은
                    08.01 ~ 06). 최근 8주에는 회색 선이 없습니다.

                    **권한:** ADMIN"""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공",
                    content = @Content(schema = @Schema(implementation = AdminMetricsDto.Chart.class))),
            @ApiResponse(responseCode = "400", description = BAD_REQUEST + " · 이 기간에서 고를 수 없는 막대 단위"),
            @ApiResponse(responseCode = "503", description = BUSY)
    })
    ResponseEntity<AdminMetricsDto.Chart> getChart(
            @Parameter(description = "숫자 — 목록의 `key`", example = "GMV") MetricKey key,
            @Parameter(description = PERIOD_TYPE, example = "MONTH") MetricsPeriodType periodType,
            @Parameter(description = DATE, example = "2026-09-17") LocalDate date,
            @Parameter(description = FROM) LocalDate from,
            @Parameter(description = TO) LocalDate to,
            @Parameter(description = "DAY · WEEK · MONTH · RECENT_WEEKS · CUMULATIVE — 생략하면 그 기간의 기본", example = "DAY")
            MetricsUnit unit);

    @Operation(
            summary = "운영 지표 — 표",
            description = """
                    숫자 하나의 표입니다. 줄은 전부 내립니다. 거래액 · 주문 · 반품·교환율은 `by` 로 공구별 · 브랜드별 · 인플루언서별을 바꿉니다.

                    **막대를 눌렀을 때** — 그래프와 같은 `unit` 과 그 막대의 첫날(`points[].from`)을 `bucket` 에 넣으면 그날 · 그 주 · 그달만의
                    표를 내립니다. 앞 기간 같은 자리의 막대와 견주고, 최근 8주면 바로 앞 주와 견줍니다.

                    **증감** — 브랜드별 · 인플루언서별 · 쇼룸별 · 가입 방법별 · 할 일별 표에 `deltaColumn` 과 줄마다 `previous` · `delta` 가 있습니다.
                    앞 기간에만 있던 줄도 0 으로 넣습니다. 공구별 표에는 없습니다. 「많이 줄어든 순」 · 「많이 늘어난 순」은 `delta` 로 정렬하면 됩니다.

                    **권한:** ADMIN"""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공",
                    content = @Content(schema = @Schema(implementation = AdminMetricsDto.Table.class))),
            @ApiResponse(responseCode = "400", description = BAD_REQUEST + " · 없는 막대 · 누적 막대"),
            @ApiResponse(responseCode = "503", description = BUSY)
    })
    ResponseEntity<AdminMetricsDto.Table> getTable(
            @Parameter(description = "숫자 — 목록의 `key`", example = "GMV") MetricKey key,
            @Parameter(description = PERIOD_TYPE, example = "MONTH") MetricsPeriodType periodType,
            @Parameter(description = DATE, example = "2026-09-17") LocalDate date,
            @Parameter(description = FROM) LocalDate from,
            @Parameter(description = TO) LocalDate to,
            @Parameter(description = "GROUP_BUY(기본) · BRAND · CREATOR — 거래액 · 주문 · 반품·교환율만", example = "BRAND") MetricsTableBy by,
            @Parameter(description = "막대 단위 — `bucket` 과 함께", example = "DAY") MetricsUnit unit,
            @Parameter(description = "누른 막대의 첫날 — 생략하면 기간 전체", example = "2026-09-14") LocalDate bucket);
}
