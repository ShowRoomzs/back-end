package showroomz.api.common.proposal.dto;

import showroomz.domain.proposal.type.ProposalSaleMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;

@Schema(description = "스레드 제안 패널 한 줄(04 A13 · 스튜디오 S15) — 이 상대와 주고받은 제안(최신 순)")
public record ProposalSendSummaryItem(
        @Schema(example = "88") Long sendId,
        @Schema(example = "12") Long proposalId,
        @Schema(description = "제안서 이름 — 담은 상품으로 만든다", example = "수분 크림 60ml 외 2종 공구 제안") String name,
        @Schema(description = "판매 방식") ProposalSaleMethod saleMethod,
        LocalDateTime sentAt,
        ProposalSendChannel channel,
        ProposalSendStatus status,
        @Schema(nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(description = "회신 기한이 「링크를 닫을 때까지」인가 — true 면 「마감 전까지」") boolean replyUntilClosed,
        @Schema(nullable = true) LocalDateTime statusAt,
        @Schema(example = "3") int productCount,
        @Schema(description = "최저 공구가", example = "22400", nullable = true) Integer minGroupBuyPrice,
        @Schema(description = "최대 할인율(%)", example = "20", nullable = true) Integer maxDiscountRate,
        @Schema(description = "1개당 리워드(원) — 가장 낮은 금액", example = "1630", nullable = true) Long unitRewardMin,
        @Schema(description = "1개당 리워드(원) — 가장 높은 금액", example = "11010", nullable = true) Long unitRewardMax,
        @Schema(description = "원고료(고정 지급) — 없으면 null", nullable = true) Integer fixedFeeAmount,
        @Schema(description = "희망 공구 기간 — 브랜드가 적은 글", nullable = true) String periodText,
        @Schema(description = "ADVANCE · AFTER_CONFIRM · NONE", nullable = true) String sampleType,
        @Schema(description = "기본 배송비", nullable = true) Integer deliveryFee,
        @Schema(description = "지금 내용의 사본 번호 — 수락할 때 그대로 보낸다", example = "512") Long snapshotId,
        @Schema(description = "보낸 뒤 브랜드가 내용을 고친 때 — 없으면 null", nullable = true) LocalDateTime contentModifiedAt) {
}
