package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import showroomz.domain.proposal.type.ProposalSendChannel;

@Schema(description = "미가입 초대 링크 만들기(61 설계서 4-3)")
public record ProposalInviteRequest(
        @Schema(description = "인스타그램 아이디 — 앞 @ · 대소문자 · 앞뒤 빈칸은 서버가 정리. 없으면 공용 링크(미리보기 버튼)", example = "@mint.haru")
        @Size(max = 40) String handle,
        @Schema(description = "받는 사람에게 보일 메시지(200자)") @Size(max = 200) String message,
        @Schema(description = "PDF · LINK · GUIDE_TEXT 만", example = "LINK") @NotNull ProposalSendChannel channel) {
}
