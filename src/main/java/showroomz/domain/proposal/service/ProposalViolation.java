package showroomz.domain.proposal.service;

import io.swagger.v3.oas.annotations.media.Schema;

/** 칸 하나의 저장 오류(61 설계서 3-2) — 오른쪽 패널 「고칠 곳이 N개」 · 카드별 오류 수. */
@Schema(description = "제안서 칸 오류")
public record ProposalViolation(
        @Schema(description = "칸 경로 — 상품 행은 위치를 포함한다", example = "items[0].groupBuyPrice") String field,
        @Schema(example = "PRICE_ABOVE_REGULAR") String code,
        @Schema(example = "공구가는 정가 이하여야 해요.") String message) {
}
