package showroomz.api.creator.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.connection.type.ConnectionRequestStatus;

import java.time.LocalDateTime;

/** 받은 요청 목록 한 줄(S12 왼쪽) — 줄 = 브랜드. 취소된 요청은 내려오지 않는다. */
public record ReceivedConnectionRequestItem(
        @Schema(example = "31") Long requestId,
        @Schema(description = "PENDING(기다리는 중) · ACCEPTED(수락함) · REJECTED(거절함) · EXPIRED(기한 지남)", example = "PENDING")
        ConnectionRequestStatus status,
        BrandSummary brand,
        @Schema(description = "붙은 제안서 제목 — 없으면 null(미리보기 「연결 요청이 왔어요」)", nullable = true) String proposalTitle,
        LocalDateTime requestedAt,
        @Schema(description = "회신 기한 — 제안서가 붙었을 때만", nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(nullable = true) LocalDateTime closedAt) {

    public record BrandSummary(
            @Schema(example = "3") Long marketId,
            @Schema(example = "퓨어랩") String name,
            String logoUrl,
            @Schema(description = "지금 수락할 수 있는 브랜드인가 — 정지 중이면 false(사유는 밝히지 않는다)") boolean available) {
    }
}
