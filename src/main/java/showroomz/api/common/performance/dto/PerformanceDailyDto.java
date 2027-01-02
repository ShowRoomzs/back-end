package showroomz.api.common.performance.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 성과 상세 「콘텐츠 성과」의 날짜별 · 시간대별 값(63 성과보고서 설계서 3절 · 수정요청 AD-A · B) — 파트너 12 · 스튜디오 10 이 같은 모양으로 받는다.
 */
public final class PerformanceDailyDto {

    private PerformanceDailyDto() {
    }

    @Schema(name = "PerformanceDaily", description = "공구 기간 일자별 — 날짜 · 시는 KST · 주문과 거래액은 주문일(결제 시각) 기준")
    public record Daily(
            @Schema(description = "확정 거래액이 예정값인가(집계 중)", example = "false") boolean estimated,
            @Schema(description = "게시물 조회를 날짜별로 낼 수 있는가 — 게시물이 없거나 옛 공구라 기록이 남아 있지 않으면 false(조회 칸은 null)",
                    example = "true") boolean postViewsAvailable,
            @Schema(description = "공구 기간 하루 1줄 — 숫자가 없는 날도 있다") List<Day> days) {
    }

    @Schema(name = "PerformanceDay", description = "하루")
    public record Day(
            @Schema(description = "날짜(KST)", example = "2026-08-01") LocalDate date,
            @Schema(description = "게시물 조회(회)", example = "1099", nullable = true) Long postImpressions,
            @Schema(description = "주문(건) — 결제 완료 하위주문 전체", example = "76") int orders,
            @Schema(description = "그중 게시물에서 이어진 주문(건) — 화면의 날짜별 · 시간대별 막대", example = "66") int postOrders,
            @Schema(description = "확정 거래액(원) — 그날 주문한 건 중 구매확정분 · 날짜 합 = 공구 확정 거래액", example = "1330000") long confirmedSales,
            @Schema(description = "확정 거래액 비중(%) — 거래액 0 이면 null", example = "24.3", nullable = true) BigDecimal salesRatio,
            @Schema(description = "게시물 조회가 가장 많았던 시(0 ~ 23) — 조회가 없으면 null", example = "21", nullable = true) Integer peakViewHour,
            @Schema(description = "주문이 가장 많았던 시(0 ~ 23) — 주문이 없으면 null", example = "21", nullable = true) Integer peakOrderHour,
            @Schema(description = "0 ~ 23시 24칸") List<Hour> hours) {
    }

    @Schema(name = "PerformanceHour", description = "1시간")
    public record Hour(
            @Schema(description = "시(0 ~ 23 · KST)", example = "21") int hour,
            @Schema(description = "게시물 조회(회)", example = "164", nullable = true) Long postImpressions,
            @Schema(description = "주문(건)", example = "12") int orders,
            @Schema(description = "그중 게시물에서 이어진 주문(건)", example = "10") int postOrders) {
    }

    @Schema(name = "PerformancePostInfo", description = "공구 게시물 기본 정보")
    public record PostInfo(
            @Schema(description = "게시물 id — 「게시물 보기」", example = "812") Long postId,
            @Schema(description = "게시물 제목", example = "자외선 걱정 없는 데일리 선크림, 일주일만 열어요") String title,
            @Schema(description = "등록 시각", example = "2026-07-29T11:10:00Z", nullable = true) java.time.LocalDateTime publishedAt,
            @Schema(description = "노출 시작 — 공구 시작과 등록 중 늦은 쪽", example = "2026-08-01T01:00:00Z") java.time.LocalDateTime exposedFrom,
            @Schema(description = "노출 끝 — 공구 종료", example = "2026-08-07T14:59:59Z") java.time.LocalDateTime exposedTo) {
    }
}
