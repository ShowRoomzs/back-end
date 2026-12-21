package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "대화방 제안 패널 한 줄(04 A13 · 스튜디오 S15) — 이 상대와 주고받은 제안(최신 순)")
public record ProposalSendSummaryItem(
        @Schema(example = "88") Long sendId,
        @Schema(example = "12") Long proposalId,
        @Schema(example = "겨울 보습 라인 공구 제안") String title,
        LocalDateTime sentAt,
        ProposalSendChannel channel,
        ProposalSendStatus status,
        @Schema(nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(nullable = true) LocalDateTime statusAt,
        @Schema(example = "3") int productCount,
        @Schema(description = "최저 공구가", example = "22400", nullable = true) Integer minGroupBuyPrice,
        @Schema(description = "최대 할인율(%)", example = "20", nullable = true) Integer maxDiscountRate,
        @Schema(nullable = true) BigDecimal rewardRateMin,
        @Schema(nullable = true) BigDecimal rewardRateMax,
        @Schema(description = "고정 지급비 — 없으면 null", nullable = true) Integer fixedFeeAmount,
        @Schema(description = "「01.12 ~ 01.18」 · 「7일」", nullable = true) String periodText,
        @Schema(description = "ADVANCE · AFTER_CONFIRM · NONE", nullable = true) String sampleType,
        @Schema(description = "기본 배송비", nullable = true) Integer deliveryFee) {
}
