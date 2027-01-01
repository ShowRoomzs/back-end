package showroomz.api.app.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.app.proposal.dto.ProposalInviteClaimResponse;
import showroomz.api.common.proposal.dto.ProposalAcceptRequest;

@Tag(name = "User - Proposal Invite", description = "쇼룸 스튜디오 01m — 제안 링크에서 로그인 뒤 수락(69 계획 3-8)")
public interface UserProposalInviteControllerDocs {

    @Operation(summary = "제안 링크 수락(I2)",
            description = "[수락]을 누르고 로그인을 마친 때 한 번 부른다 — **이 호출이 곧 수락이다.** 여러 번 불러도 결과가 같다.\n\n"
                    + "| outcome | 조건 | 채우는 칸 |\n|---|---|---|\n"
                    + "| `ACCEPTED` | 승인된 인플루언서 — 연결과 제안 수락이 한 번에 끝난다(이미 수락했으면 그 결과) | `sendId` · `threadId` · `messageId` |\n"
                    + "| `APPLICATION_PENDING` | 가입 심사 중 — 승인되면 연결과 수락이 한 번에 된다 | — |\n"
                    + "| `NEED_APPLICATION` | 신청 이력 없음 · 반려된 신청만 있음 — 신청서에 `inviteCode` 를 실어 보낸다 | — |\n"
                    + "| `CLOSED` | 닫힌 링크 · 회신 기한 지남 | — |\n\n"
                    + "`snapshotId` 에 링크 조회의 값을 보낸다 — 그 사이 브랜드가 제안서를 고쳤으면 409 `PROPOSAL_CONTENT_CHANGED`(새로 불러와 보여 준다). 이미 수락했으면 검사하지 않는다.\n\n"
                    + "판매 방식과 상관없이 쓴다(공구 전용 링크 제안도 로그인한 인플루언서는 연락처를 적지 않는다). 링크 화면의 거절을 되돌리려면 "
                    + "`credentials: 'include'` 가 필요하다.\n\n**권한:** USER · CREATOR(셀러 토큰은 403)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "갈래"),
            @ApiResponse(responseCode = "403", description = "정지된 쇼룸"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_INVITE_CLOSED` — 수락하는 사이에 브랜드가 링크를 닫음 · `PROPOSAL_CONTENT_CHANGED` — 본 뒤에 내용이 바뀜")
    })
    ResponseEntity<ProposalInviteClaimResponse> claim(@Parameter(hidden = true) UserPrincipal principal,
                                                      @Parameter(description = "링크 코드") String code,
                                                      ProposalAcceptRequest body,
                                                      @Parameter(hidden = true) HttpServletRequest request);
}
