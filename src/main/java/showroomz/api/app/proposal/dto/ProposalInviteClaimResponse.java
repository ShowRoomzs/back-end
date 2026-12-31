package showroomz.api.app.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalInviteService;

@Schema(description = "로그인 뒤 수락 결과(69 계획 3-8)")
public record ProposalInviteClaimResponse(
        @Schema(description = "ACCEPTED(연결과 수락이 끝남) · APPLICATION_PENDING(가입 심사 중 — 승인되면 수락) · NEED_APPLICATION(신청 필요) · CLOSED")
        ProposalInviteService.ClaimOutcome outcome,
        @Schema(description = "[ACCEPTED] 받은 제안 id", nullable = true) Long sendId,
        @Schema(description = "[ACCEPTED] 브랜드와의 스레드", nullable = true) Long threadId,
        @Schema(description = "[ACCEPTED] 제안서 카드 — 연결 첫 카드에 붙은 제안이면 null", nullable = true) Long messageId) {

    public static ProposalInviteClaimResponse of(ProposalInviteService.ClaimResult r) {
        return new ProposalInviteClaimResponse(r.outcome(), r.sendId(), r.threadId(), r.messageId());
    }
}
