package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;

@Schema(description = "보낸 사람 한 줄(P4a) — 그 사람에게 보낸 최신 건")
public record ProposalRecipientItem(
        @Schema(example = "88") Long sendId,
        Recipient recipient,
        @Schema(description = "보낸 길") ProposalSendChannel channel,
        @Schema(description = "처음 보낸 때") LocalDateTime sentAt,
        @Schema(description = "상태 — 기한이 지났는데 배치가 아직이면 EXPIRED 로 보인다") ProposalSendStatus status,
        @Schema(description = "상태 날짜(PENDING 은 null)", nullable = true) LocalDateTime statusAt,
        @Schema(description = "회신 기한", nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(description = "[수락만] 대화방", nullable = true) Long threadId) {

    @Schema(name = "ProposalRecipient")
    public record Recipient(
            @Schema(description = "CREATOR(입점) · HANDLE(미가입 @아이디) · APPLICANT(공용 링크 신청자)") String type,
            @Schema(nullable = true) Long creatorId,
            @Schema(nullable = true) String handle,
            @Schema(description = "쇼룸명 · @handle · 신청자 닉네임") String name,
            @Schema(nullable = true) String profileImageUrl,
            @Schema(description = "미가입(입점 전)") boolean unregistered,
            @Schema(description = "탈퇴한 쇼룸") boolean withdrawn) {
    }
}
