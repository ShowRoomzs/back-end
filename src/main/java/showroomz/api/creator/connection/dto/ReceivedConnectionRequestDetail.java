package showroomz.api.creator.connection.dto;

import showroomz.domain.proposal.type.ProposalSaleMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionRequestStatus;

import java.time.LocalDateTime;
import java.util.List;

/** 받은 요청 상세(S12 · S12a · 61 설계서 7-7). */
public record ReceivedConnectionRequestDetail(
        @Schema(example = "31") Long requestId,
        ConnectionRequestStatus status,
        ConnectionRequestOrigin origin,
        LocalDateTime requestedAt,
        @Schema(nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(nullable = true) LocalDateTime closedAt,
        Brand brand,
        @Schema(nullable = true) String message,
        List<ConnectionRequestAttachmentItem> attachments,
        @Schema(description = "붙은 제안서 요약 — 없으면 null", nullable = true) Proposal proposal,
        @Schema(description = "수락해 연결된 스레드 id", nullable = true) Long threadId,
        Actions actions) {

    public record Brand(@Schema(example = "3") Long marketId, @Schema(example = "퓨어랩") String name, String logoUrl,
                        @Schema(description = "브랜드 소개(1,000자)") String intro,
                        @Schema(description = "브랜드 사이트") String siteUrl) {
    }

    @Schema(name = "ReceivedRequestProposal")
    public record Proposal(@Schema(example = "88") Long sendId,
                           @Schema(description = "지금 내용의 사본 번호 — 함께 수락할 때 그대로 보낸다", example = "512") Long snapshotId,
                           @Schema(description = "제안서 이름 — 담은 상품으로 만든다", example = "수분 크림 60ml 외 2종 공구 제안") String name,
                           @Schema(example = "3") Integer productCount,
                           @Schema(description = "희망 공구 기간", example = "1월 12일 ~ 1월 18일 (7일)", nullable = true) String periodText,
                           @Schema(description = "판매 방식") ProposalSaleMethod saleMethod,
                           @Schema(description = "회신 기한이 「링크를 닫을 때까지」인가 — true 면 replyDeadlineAt 이 비고 「마감 전까지」로 보인다") boolean replyUntilClosed,
                           @Schema(description = "1개당 리워드(원) — 가장 낮은 금액", example = "1630", nullable = true) Long unitRewardMin,
                           @Schema(description = "1개당 리워드(원) — 가장 높은 금액", example = "11010", nullable = true) Long unitRewardMax,
                           @Schema(description = "보낸 뒤 브랜드가 내용을 고친 때 — 없으면 null", nullable = true) LocalDateTime contentModifiedAt) {
    }

    public record Actions(boolean canAccept, boolean canReject,
                          @Schema(description = "[제안서도 함께 수락] 체크를 보일지") boolean canAcceptWithProposal) {
    }
}
