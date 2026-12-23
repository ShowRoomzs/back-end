package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.InviteLinkKind;

import java.time.LocalDateTime;

@Schema(description = "초대 링크 공개 조회(61 설계서 6-2) — CLOSED 면 state 말고는 모두 null(이유를 나누지 않는다)")
public record ProposalInviteViewResponse(
        @Schema(description = "OPEN · CLAIMED_BY_OTHER · CLOSED") ProposalInviteService.ViewState state,
        InviteLinkKind kind,
        Brand brand,
        @Schema(description = "보낸 때 사본 — 담당자 이메일 · (보여 주기 켰을 때) 전화 포함") ProposalSnapshotContent proposal,
        String message,
        @Schema(description = "전용 링크의 회신 기한 — 공용이면 null(replyDays 로 「받은 날부터 N일」)") LocalDateTime replyDeadlineAt,
        Integer replyDays,
        @Schema(description = "[관심 없어요] — 전용 · OPEN 만") boolean canDecline,
        @Schema(description = "[로그인하고 답하기]") boolean canApply) {

    public record Brand(Long marketId, String name, String logoUrl) {
    }

    public static ProposalInviteViewResponse of(ProposalInviteService.InviteView v) {
        if (v.state() == ProposalInviteService.ViewState.CLOSED || v.market() == null) {
            return new ProposalInviteViewResponse(ProposalInviteService.ViewState.CLOSED, null, null, null, null, null, null, false, false);
        }
        ProposalSnapshotContent c = v.content();
        Brand brand = new Brand(v.market().getId(), v.market().getMarketName(), v.market().getMarketImageUrl());
        return new ProposalInviteViewResponse(v.state(), v.kind(), brand, c, v.message(), v.replyDeadlineAt(),
                c == null ? null : c.replyDays(), v.canDecline(), v.canApply());
    }
}
