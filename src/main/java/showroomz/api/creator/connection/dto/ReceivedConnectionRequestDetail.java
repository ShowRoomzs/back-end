package showroomz.api.creator.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionRequestStatus;

import java.time.LocalDate;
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
        @Schema(description = "수락해 연결된 대화방 id", nullable = true) Long threadId,
        Actions actions) {

    public record Brand(@Schema(example = "3") Long marketId, @Schema(example = "퓨어랩") String name, String logoUrl,
                        @Schema(description = "브랜드 소개(1,000자)") String intro,
                        @Schema(description = "브랜드 사이트") String siteUrl) {
    }

    public record Proposal(@Schema(example = "88") Long sendId, @Schema(example = "겨울 보습 라인 공구 제안") String title,
                           @Schema(example = "3") Integer productCount,
                           @Schema(description = "DATES(날짜 지정) · DAYS(일수만)") String periodType,
                           @Schema(nullable = true) LocalDate periodStart, @Schema(nullable = true) LocalDate periodEnd,
                           @Schema(nullable = true) String periodText) {
    }

    public record Actions(boolean canAccept, boolean canReject,
                          @Schema(description = "[제안서도 함께 수락] 체크를 보일지") boolean canAcceptWithProposal) {
    }
}
