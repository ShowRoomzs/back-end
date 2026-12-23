package showroomz.api.app.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalInviteService;

@Schema(description = "초대 이어받기 결과(61 설계서 6-4 · 7-7)")
public record ProposalInviteClaimResponse(
        @Schema(description = "NEED_APPLICATION · APPLICATION_PENDING · REQUEST_CREATED · THREAD_CARD · REJECTED_RECENTLY · CLOSED")
        ProposalInviteService.ClaimOutcome outcome,
        @Schema(description = "REQUEST_CREATED") Long requestId,
        @Schema(description = "THREAD_CARD") Long threadId,
        @Schema(description = "THREAD_CARD") Long messageId,
        @Schema(description = "NEED_APPLICATION · 전용 링크 — 스튜디오 아이디 미리 채움") String prefillAccountId) {

    public static ProposalInviteClaimResponse of(ProposalInviteService.ClaimResult r) {
        return new ProposalInviteClaimResponse(r.outcome(), r.requestId(), r.threadId(), r.messageId(), r.prefillAccountId());
    }
}
