package showroomz.api.common.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.proposal.dto.ProposalInviteContactRequest;
import showroomz.api.common.proposal.dto.ProposalInviteProductResponse;
import showroomz.api.common.proposal.dto.ProposalInviteViewResponse;

@Tag(name = "Common - Proposal Invite", description = "쇼룸 스튜디오 01m 제안 링크 — 로그인 없이 보기 · 거절 · 연락처로 수락 · 상품 상세(69 계획 3-6 · 3-9 · 3-10)")
public interface CommonProposalInviteControllerDocs {

    @Operation(summary = "제안 링크 조회(I1 · I1d · I7)",
            description = "로그인 없이 부른다(로그인했으면 토큰을 함께 보낸다 — 이미 답한 사람을 알아본다). 코드는 대소문자 · 하이픈을 가리지 않고, HTTP 상태는 늘 200 이다.\n\n"
                    + "- `state`: OPEN · CLOSED(링크 닫힘 · 회신 기한 지남) · NOT_FOUND(없는 코드 · 지운 제안서 · 정지되거나 탈퇴한 브랜드)\n"
                    + "- `snapshotId`: 지금 내용의 번호 — 수락 · 연락처 남기기에 그대로 보낸다\n"
                    + "- `viewerState` 가 NONE 이 아니면 결과 화면을 먼저 보여 준다(링크가 닫혀도). `CONTACT_LEFT` 면 같은 브라우저에만 남긴 번호를 가려 준다(`contactPhoneMasked`)\n"
                    + "- 브라우저마다 한 번 「링크를 열어 본 사람」으로 센다. 쿠키로 구분하므로 이 화면의 모든 요청에 `credentials: 'include'` 를 넣는다. "
                    + "링크 미리보기 로봇 · 그 브랜드의 요청 · `preview=true` 는 세지 않는다\n\n**권한:** 없음")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "조회"),
            @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS` — 1분에 너무 많이 부름")})
    ResponseEntity<ProposalInviteViewResponse> view(@Parameter(hidden = true) UserPrincipal principal,
                                                    @Parameter(description = "링크 코드", example = "7KQ2M9XA") String code,
                                                    @Parameter(description = "브랜드의 미리보기 — 열람 수에 넣지 않는다") boolean preview,
                                                    @Parameter(hidden = true) HttpServletRequest request,
                                                    @Parameter(hidden = true) HttpServletResponse response);

    @Operation(summary = "제안 링크의 상품 상세(I1c)",
            description = "제안서에 담은 상품만. 조회의 `products[].detailAvailable` 이 false 면 부르지 않는다.\n\n**권한:** 없음")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "상품 상세"),
            @ApiResponse(responseCode = "404", description = "`PRODUCT_NOT_FOUND` — 제안서에 없는 상품 · 미진열 · 삭제"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_INVITE_CLOSED` — 닫힌 링크"),
            @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`")})
    ResponseEntity<ProposalInviteProductResponse> product(@Parameter(description = "링크 코드") String code,
                                                          @Parameter(description = "상품 ID", example = "87") Long productId,
                                                          @Parameter(hidden = true) HttpServletRequest request);

    @Operation(summary = "[거절](I1b)",
            description = "이름을 묻지 않는다. 파트너센터 제안의 「거절」 수가 1 늘고(같은 브라우저는 한 번만) 브랜드에 알리지 않는다. 링크가 열려 있는 동안은 "
                    + "다시 수락할 수 있고, 수락하면 거절 수가 1 준다.\n\n**권한:** 없음")
    @ApiResponses({@ApiResponse(responseCode = "204", description = "거절함"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_INVITE_CLOSED`"),
            @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`")})
    ResponseEntity<Void> decline(@Parameter(description = "링크 코드") String code, @Parameter(hidden = true) HttpServletRequest request,
                                 @Parameter(hidden = true) HttpServletResponse response);

    @Operation(summary = "연락처로 수락(I6 · I6c)",
            description = "판매 방식이 「공구 전용 링크로 판매」인 제안만. 같은 번호로 다시 남기면 새 내용으로 바뀐다(응답은 같다). 받은 연락처는 암호화해 "
                    + "그 브랜드만 볼 수 있고 6개월 뒤 지운다.\n\n조회의 `contactAcceptEnabled` 가 false 면(운영에서 받기를 멈춘 동안) 409 다.\n\n**권한:** 없음")
    @ApiResponses({@ApiResponse(responseCode = "204", description = "수락함"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT_VALUE` + `violations[{field, code, message}]`"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_CONTACT_CLOSED` — 연락처를 받지 않는 제안 · `PROPOSAL_INVITE_CLOSED` · `PROPOSAL_CONTENT_CHANGED` — 본 뒤에 브랜드가 제안서를 고침"),
            @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`")})
    ResponseEntity<Void> contact(@Parameter(description = "링크 코드") String code, ProposalInviteContactRequest body,
                                 @Parameter(hidden = true) HttpServletRequest request,
                                 @Parameter(hidden = true) HttpServletResponse response);
}
