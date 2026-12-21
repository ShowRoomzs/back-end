package showroomz.api.app.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.app.proposal.dto.ProposalInviteClaimResponse;

@Tag(name = "User - Proposal Invite", description = "쇼룸 스튜디오 01m — 로그인 뒤 초대 이어받기(61 설계서 6-4)")
public interface UserProposalInviteControllerDocs {

    @Operation(summary = "초대 이어받기(I2)",
            description = "로그인 뒤 한 번 부르면 갈래를 낸다(멱등). 판정 순서는 인플루언서 신청 API 와 같다.\n\n"
                    + "| outcome | 조건 | 채우는 칸 |\n|---|---|---|\n"
                    + "| `REQUEST_CREATED` | 승인된 인플루언서 · 연결 안 됨(또는 요청 대기 중) | `requestId` |\n"
                    + "| `THREAD_CARD` | 이미 연결됨 — 대화방에 제안 카드 | `threadId` · `messageId` |\n"
                    + "| `APPLICATION_PENDING` | 심사 중 신청 있음 — 그 신청에 묶음 | — |\n"
                    + "| `REJECTED_RECENTLY` | 반려 뒤 14일 안 — 전용 건은 마감 | — |\n"
                    + "| `NEED_APPLICATION` | 신청 이력 없음 — 신청서에 `inviteCode` 를 실어 보낸다 | `prefillAccountId`(전용 링크) |\n"
                    + "| `CLOSED` | 닫힌 링크 | — |\n\n"
                    + "전용 링크를 다른 사람이 먼저 이어받았으면 409 `PROPOSAL_INVITE_CLAIMED`.\n\n**권한:** USER · CREATOR(셀러 토큰은 403)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "갈래"),
            @ApiResponse(responseCode = "409", description = "PROPOSAL_INVITE_CLAIMED")
    })
    ResponseEntity<ProposalInviteClaimResponse> claim(UserPrincipal principal, @Parameter(description = "초대 코드") String code);
}
