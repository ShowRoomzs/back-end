package showroomz.api.common.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.common.proposal.dto.ProposalInviteViewResponse;

@Tag(name = "Common - Proposal Invite", description = "쇼룸 스튜디오 01m 제안 초대 — 로그인 없이 조회 · [관심 없어요](61 설계서 6-2 · 6-3)")
public interface CommonProposalInviteControllerDocs {

    @Operation(summary = "초대 링크 조회(I1 · I7)",
            description = "로그인 없이 부른다. `state`: OPEN · CLAIMED_BY_OTHER(전용 링크를 다른 사람이 이어받음 — 로그인한 본인이면 FE 가 claim 으로 이어 감) · "
                    + "CLOSED(링크 닫힘 · 건 끝 · 제안서 삭제 · 브랜드 정지 · 탈퇴 · 없는 코드 — 이유를 나누지 않는다). 코드는 대소문자 · 하이픈을 가리지 않는다.\n\n"
                    + "전용 링크를 처음 열면 브랜드 쪽 상태가 「링크 열어 봄」이 된다.\n\n**권한:** 없음")
    ResponseEntity<ProposalInviteViewResponse> view(@Parameter(description = "초대 코드", example = "7KQ2M9XA") String code);

    @Operation(summary = "[관심 없어요](I6)",
            description = "전용 링크 · 아직 아무도 이어받지 않음 · 건이 기다리는 중일 때만. 되돌릴 수 없다. 브랜드에 「거절」 알림.\n\n**권한:** 없음")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "거절됨"),
            @ApiResponse(responseCode = "409", description = "PROPOSAL_INVITE_CLOSED — 공용 링크 · 닫힌 링크 · 이어받은 링크")
    })
    ResponseEntity<Void> decline(@Parameter(description = "초대 코드") String code);
}
