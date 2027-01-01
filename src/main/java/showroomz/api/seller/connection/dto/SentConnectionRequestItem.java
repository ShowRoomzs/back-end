package showroomz.api.seller.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.connection.type.ConnectionRequestStatus;

import java.time.LocalDateTime;

/** 보낸 요청 목록 한 줄(B7 왼쪽) — 줄 = 인플루언서. */
public record SentConnectionRequestItem(
        @Schema(example = "31") Long requestId,
        @Schema(description = "PENDING(기다리는 중) · ACCEPTED(수락) · REJECTED(거절) · EXPIRED(기한 지남) · CANCELED(취소함)",
                example = "PENDING") ConnectionRequestStatus status,
        CreatorSummary creator,
        @Schema(description = "붙인 제안서 이름(담은 상품으로 만든다) — 없으면 null(둘째 줄 「연결 요청만 보냈어요」)", nullable = true) String proposalName,
        @Schema(description = "붙인 제안서의 희망 공구 기간 글 — 제안서가 없거나 기간을 비웠으면 null", example = "1월 12일 ~ 1월 18일 (7일)", nullable = true) String periodText,
        @Schema(description = "보낸 시각") LocalDateTime requestedAt,
        @Schema(description = "회신 기한 — 제안서가 붙었을 때만", nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(description = "처리된 시각(수락 · 거절 · 취소 · 기한 지남) — 기다리는 중이면 null", nullable = true) LocalDateTime closedAt) {

    public record CreatorSummary(
            @Schema(example = "41") Long creatorId,
            @Schema(example = "뷰티 소연") String showroomName,
            @Schema(description = "쇼룸 아이디(@handle)", example = "beauty_soyeon") String showroomAddress,
            String profileImageUrl,
            @Schema(description = "팔로워 수 — 탈퇴한 쇼룸이면 null", example = "12000", nullable = true) Integer followerCount,
            @Schema(description = "탈퇴한 쇼룸 — 「탈퇴한 쇼룸」으로 보인다") boolean withdrawn) {
    }
}
