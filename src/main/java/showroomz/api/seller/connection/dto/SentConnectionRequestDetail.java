package showroomz.api.seller.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionRequestStatus;

import java.time.LocalDateTime;
import java.util.List;

/** 보낸 요청 상세(B7 · B7a 오른쪽). */
public record SentConnectionRequestDetail(
        @Schema(example = "31") Long requestId,
        ConnectionRequestStatus status,
        @Schema(description = "BRAND(보냄) · INVITE(미가입 초대에서 생김)") ConnectionRequestOrigin origin,
        SentConnectionRequestItem.CreatorSummary creator,
        @Schema(nullable = true) String message,
        List<ConnectionRequestAttachmentItem> attachments,
        @Schema(description = "붙인 제안서 요약 — 없으면 null", nullable = true) ProposalSummary proposal,
        LocalDateTime requestedAt,
        @Schema(nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(nullable = true) LocalDateTime closedAt,
        @Schema(description = "수락돼 연결된 스레드 id — [스레드 열기]", nullable = true) Long threadId,
        @Schema(description = "[요청 취소] — 기다리는 중일 때만") boolean canCancel,
        @Schema(description = "[다시 요청] — 거절 · 기한 지남 · 취소로 끝났고 지금 요청 중 · 연결됨이 아니며 상대가 받을 수 있을 때") boolean canRequestAgain) {

    public record ProposalSummary(
            @Schema(example = "88") Long sendId,
            @Schema(example = "5") Long proposalId,
            @Schema(description = "제안서 이름 — 담은 상품으로 만든다", example = "수분 크림 60ml 외 2종 공구 제안") String name,
            @Schema(example = "3") Integer productCount,
            @Schema(description = "희망 공구 기간 글 — 비웠으면 null", example = "1월 12일 ~ 1월 18일 (7일)", nullable = true) String periodText,
            @Schema(description = "보낸 건 상태") String status) {
    }
}
