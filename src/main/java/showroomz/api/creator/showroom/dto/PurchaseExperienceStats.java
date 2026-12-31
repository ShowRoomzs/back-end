package showroomz.api.creator.showroom.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 쇼룸 현황 「팔로워 구매 경험」(1226 AK-13) — 비율만 내린다. 기간과 무관한 누적값이다. */
@Schema(description = "팔로워 구매 경험 — 비율만 · 기간과 무관한 누적")
public record PurchaseExperienceStats(
        @Schema(description = "내 공구에서 한 번이라도 산 팔로워 ÷ 총 팔로워(%) — 팔로워가 없으면 null", example = "18.0", nullable = true)
        Double followerPurchaseRate,
        @Schema(description = "내 공구 주문 가운데 지금 팔로워의 주문 비중(%) — 주문이 없으면 null", example = "64.0", nullable = true)
        Double followerOrderShare
) {
}
