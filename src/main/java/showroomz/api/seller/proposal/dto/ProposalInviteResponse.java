package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.InviteLinkKind;

@Schema(description = "초대 링크(61 설계서 4-3)")
public record ProposalInviteResponse(
        @Schema(example = "7KQ2M9XA") String code,
        @Schema(example = "https://studio.showroomz.co.kr/invite/7KQ2M9XA") String url,
        @Schema(description = "DEDICATED(받는 사람 지정) · PUBLIC(공용)") InviteLinkKind kind,
        @Schema(description = "전용 링크의 보낸 건 — 공용이면 null") Long sendId,
        @Schema(description = "channel=GUIDE_TEXT 일 때만") ProposalGuideTextView guideText,
        @Schema(description = "넣은 아이디가 이미 입점한 인플루언서면 — 「입점 탭에서 보내면 요청함으로 바로 가요」") RegisteredCreator registeredCreator) {

    public record RegisteredCreator(Long creatorId, String showroomName,
                                    @Schema(description = "NONE · REQUESTED · CONNECTED") String relation) {
    }
}
