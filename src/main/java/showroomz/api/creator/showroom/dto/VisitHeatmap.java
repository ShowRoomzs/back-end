package showroomz.api.creator.showroom.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.DayOfWeek;
import java.util.List;

/** 쇼룸 현황 「방문 많은 시간대」(1226 AK-13) — 요일 7 × 시간대 7 · 선택한 기간의 방문 수 · 한국 시각. */
@Schema(description = "방문 많은 시간대 — 요일 7 × 시간대 7 · 방문 수 · 한국 시각")
public record VisitHeatmap(
        @Schema(description = "시간대 라벨 7개 — `rows[].visits` 와 같은 순서",
                example = "[\"0–6\",\"6–9\",\"9–12\",\"12–15\",\"15–18\",\"18–21\",\"21–24\"]") List<String> slots,
        @Schema(description = "월요일부터 일요일까지 항상 7줄") List<Row> rows,
        @Schema(description = "기간 방문 수 합 — 0 이면 「가장 많아요」 문장을 숨긴다", example = "3180") long totalVisits
) {

    @Schema(name = "VisitHeatmapRow")
    public record Row(
            @Schema(example = "MONDAY") DayOfWeek weekday,
            @Schema(description = "시간대별 방문 수 7개", example = "[3,12,40,55,61,98,130]") List<Long> visits
    ) {
    }
}
