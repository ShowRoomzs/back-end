package showroomz.api.seller.proposal.docs;

import showroomz.api.seller.proposal.dto.ProposalContactResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.seller.proposal.dto.ProposalDeletePreviewResponse;
import showroomz.api.seller.proposal.dto.ProposalDeleteRequest;
import showroomz.api.seller.proposal.dto.ProposalDeleteResponse;
import showroomz.api.seller.proposal.dto.ProposalDetailResponse;
import showroomz.api.seller.proposal.dto.ProposalFormSourcesResponse;
import showroomz.api.seller.proposal.dto.ProposalGuideTextView;
import showroomz.api.seller.proposal.dto.ProposalInviteResponse;
import showroomz.api.seller.proposal.dto.ProposalListResponse;
import showroomz.api.seller.proposal.dto.ProposalRecipientListResponse;
import showroomz.api.seller.proposal.dto.ProposalSaveResponse;
import showroomz.api.seller.proposal.dto.ProposalThreadSendRequest;
import showroomz.api.seller.proposal.dto.ProposalThreadSendResponse;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.type.ProposalRecipientTab;

import java.util.List;

@Tag(name = "Seller - Proposal", description = "파트너센터 03a 제안(공구 제안서) — 작성 · 목록 · 상세 · 보낸 사람 · 스레드 보내기 · 삭제(61 설계서 7-1 · 7-2)")
public interface SellerProposalControllerDocs {

    @Operation(summary = "내 제안서 목록(P1)",
            description = "살아 있는 제안서 전부(≤ 10) · 최근 고친 순. 줄마다 상품 썸네일 앞 3개 · 상품 수 · 수락 / 거절 인원(수락은 링크에서 연락처로 수락한 사람 포함) · `sendability`"
                    + "(OK 가 아니면 고칠 상품이 있다).\n\n**권한:** SELLER")
    ResponseEntity<ProposalListResponse> list();

    @Operation(summary = "작성 재료(P1a · P2)",
            description = "진열 상품 전량(옵션 · 정가) · 브랜드(이름 · 로고 · 공식 채널 · 소개) · 배송 설정 · 담당자 기본값 · "
                    + "새 제안서의 처음 값 `draft`(담당자 · 브랜드 소개 · 회신 기한 14일만 채움). `externalLinkAvailable` 이 false 면 「공구 전용 링크로 판매」를 고를 수 없다.\n\n**권한:** SELLER")
    ResponseEntity<ProposalFormSourcesResponse> formSources();

    @Operation(summary = "제안서 만들기(P2 저장)",
            description = "검증 실패는 400 `PROPOSAL_VALIDATION_FAILED` + `violations[{field, code, message}]` 로 한 번에 돌려준다(「고칠 곳이 N개」). "
                    + "비고에 연락처 · 링크가 있으면 400 `PROPOSAL_NOTE_CONTACT_NOT_ALLOWED`.\n\n"
                    + "필수: 제목 · 담당자 · 상품(옵션마다 1개당 리워드) · 희망 공구 기간(`periodText`) · 판매 방식 · 샘플 제공. 브랜드 소개는 이 제안서에만 쓰고 프로필은 바뀌지 않는다. "
                    + "진행 일정 · 콘텐츠 가이드 · 특장점 · 리워드율은 받지 않는다(와도 무시).\n\n"
                    + "`items[].options[]` 에는 상품의 지금 옵션을 모두 보낸다(옵션이 없는 상품도 `products[].variants` 의 한 줄). 리워드 오류 코드: "
                    + "`REWARD_REQUIRED`(비었거나 0) · `REWARD_UNIT`(10원 단위 아님) · `REWARD_OUT_OF_RANGE`(옵션 판매가의 90% 초과). 칸은 "
                    + "`items[0].options[1].unitReward`, 작성하는 사이 생겨 보내지 않은 옵션은 `items[0].options`.\n\n"
                    + "살아 있는 제안서가 10개면 409 `PROPOSAL_LIMIT_EXCEEDED`.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "저장 — `{proposalId, version}`"),
            @ApiResponse(responseCode = "400", description = "`PROPOSAL_VALIDATION_FAILED` · `PROPOSAL_NOTE_CONTACT_NOT_ALLOWED`"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_LIMIT_EXCEEDED`")
    })
    ResponseEntity<ProposalSaveResponse> create(ProposalForm form);

    @Operation(summary = "제안서 상세(P4)",
            description = "원본(폼 모양) · 담은 상품의 지금 값 · 브랜드 · 배송 · `sendability` · 수락 / 거절 · 보낸 사람 앞 5명 + 전체 수 · 공용 링크 상태와 숫자(열람 · 가입 신청 · 거절) · 저장 전 확인 창에 쓸 `waitingCount` · `hasOpenPublicLink`.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "404", description = "`PROPOSAL_NOT_FOUND`")})
    ResponseEntity<ProposalDetailResponse> detail(Long proposalId);

    @Operation(summary = "제안서 고치기(P4 저장)",
            description = "`version` 필수 — 읽은 뒤 다른 곳에서 고쳤으면 409 `PROPOSAL_VERSION_CONFLICT`. "
                    + "저장하면 **공용 링크와 답을 기다리는 사람이 받은 내용도 바뀐다**(제목 · 회신 기한만 고쳤으면 바뀌지 않는다). 기다리는 사람에게는 알림이 "
                    + "가고 스레드에 회색 한 줄이 남는다(건마다 하루 하나). 이미 답한 사람 · 끝난 건의 내용과 정해진 회신 기한은 그대로다.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "400", description = "`PROPOSAL_VALIDATION_FAILED`"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_VERSION_CONFLICT`")
    })
    ResponseEntity<ProposalSaveResponse> update(Long proposalId, ProposalForm form);

    @Operation(summary = "복제 폼([복제])",
            description = "저장하지 않는다 — 원본 값 + 제목 「{제목} 사본」(30자에서 자름) + 희망 공구 기간 비움. 화면이 새로 만들기로 연다. 10개 한도는 저장 때 판정.\n\n**권한:** SELLER")
    ResponseEntity<ProposalForm> duplicateForm(Long proposalId);

    @Operation(summary = "삭제 확인(P1b)", description = "제목들 · 답을 기다리는 사람 수.\n\n**권한:** SELLER")
    ResponseEntity<ProposalDeletePreviewResponse> deletePreview(@Parameter(description = "제안서 id들", example = "12,13") List<Long> ids);

    @Operation(summary = "제안서 삭제(P1b)",
            description = "기다리는 건은 모두 취소(스레드 건은 회색 한 줄 「보내기 취소」) · 붙은 연결 요청은 요청째 취소(스튜디오 요청함에서 사라짐) · "
                    + "초대 링크는 모두 닫힘. 수락된 건의 카드 · 사본은 남는다.\n\n**권한:** SELLER")
    ResponseEntity<ProposalDeleteResponse> delete(ProposalDeleteRequest request);

    @Operation(summary = "보낸 사람(P4a)",
            description = "가입한 인플루언서와 링크에서 연락처를 남긴 사람(`recipient.type=CONTACT` · `contactId`) · 사람마다 최신 건 한 줄 · 최근 보낸 순 · 페이지 없음. `tab` = ALL · WAITING(기다리는 중) · ACCEPTED · REJECTED · "
                    + "ENDED(기한 지남 · 취소함). `keyword` 는 이름 · 쇼룸 아이디 · 연락처의 휴대폰 번호 부분 일치(하이픈은 있어도 된다). 연락처를 남긴 사람은 `contact` 에 번호 · 인스타그램 아이디 · 보관 기한이 있다. 링크에서 이름 없이 거절한 사람은 없다(상세의 `publicLink.declinedCount`).\n\n**권한:** SELLER")
    ResponseEntity<ProposalRecipientListResponse> recipients(Long proposalId, ProposalRecipientTab tab, String keyword);

    @Operation(summary = "스레드로 보내기(P3i · A16)",
            description = "이미 연결된 인플루언서에게. 메시지 · 첨부가 있으면 먼저 말풍선, 이어서 제안서 카드. 같은 `clientMessageId` 면 같은 카드를 돌려준다.\n\n"
                    + "- 연결 안 됨 → 409 `CONNECTION_NOT_CONNECTED`(연결 요청으로 보내야 함)\n"
                    + "- 회신 기한이 「링크를 닫을 때까지」면 공용 링크를 함께 연다 — 닫은 제안서면 409 `PROPOSAL_PUBLIC_LINK_CLOSED`\n"
                    + "- 저장 뒤 상품이 바뀜 → 409 `PROPOSAL_ITEMS_INVALID`(`invalidItems`)\n"
                    + "- 같은 제안서가 그 사람에게 기다리는 중 → 409 `PROPOSAL_ALREADY_PENDING`\n"
                    + "- 첨부는 3개 · PDF/JPG/PNG · 1개 20MB(스레드 기본보다 좁음)\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "보냄"),
            @ApiResponse(responseCode = "409", description = "연결 안 됨 · 보낼 수 없음 · 이미 기다리는 중 · 정지")
    })
    ResponseEntity<ProposalThreadSendResponse> sendToThread(Long proposalId, ProposalThreadSendRequest request);

    @Operation(summary = "공용 링크 복사(P3e · 미리보기 [링크 복사] · [안내문 복사])",
            description = "제안서마다 링크는 하나 — 다시 부르면 코드는 그대로고 내용(지금 원본)과 회신 기한(오늘 + N일)만 새로워진다. 요청 본문은 없다. "
                    + "보낸 사람 목록에는 올라가지 않는다.\n\n"
                    + "공용 링크를 닫았으면 409 `PROPOSAL_PUBLIC_LINK_CLOSED` — [새 링크 만들기](`POST .../public-link/renew`)로만 다시 연다. "
                    + "저장 뒤 상품이 바뀌었으면 409 `PROPOSAL_ITEMS_INVALID`. 정지 브랜드는 403.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "링크 · 안내문"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_PUBLIC_LINK_CLOSED` · `PROPOSAL_ITEMS_INVALID`")
    })
    ResponseEntity<ProposalInviteResponse> createInvite(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "공용 링크 닫기(P4)",
            description = "이 제안서의 열린 링크를 모두 닫는다. 회신 기한 「링크를 닫을 때까지」로 보내 기다리는 사람도 함께 「기한 지남」으로 마감한다(인원은 상세의 `publicLink.waitingUntilClosedCount`). 이미 들어온 가입 신청 · 연락처는 그대로다. 닫은 뒤에는 저절로 열리지 않는다 — "
                    + "[새 링크 만들기]로만(68 계획 · AK-52).\n\n**권한:** SELLER")
    ResponseEntity<Void> closePublicLinks(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "공용 링크 새로 만들기(68 계획 · AK-52)",
            description = "닫은 뒤 새 코드의 공용 링크를 만든다. 닫은 링크는 다시 열리지 않는다. 열린 링크가 있으면 그 링크를 돌려준다. "
                    + "회신 기한은 처음 복사할 때(`POST .../invites`) 정해져 그때까지 `replyDeadlineAt` 은 null 이다. "
                    + "보내기 판정은 링크 복사와 같다.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "새 링크"),
            @ApiResponse(responseCode = "409", description = "보낼 수 없는 제안서")
    })
    ResponseEntity<ProposalInviteResponse> renewPublicLink(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "안내문 미리보기(P3a)",
            description = "지금 원본으로 만든 안내문 — 링크 자리는 `(제안 링크)`. 실제 보낼 글은 공용 링크 복사 응답의 `guideText` 를 쓴다. "
                    + "글자 수가 1,000자를 넘으면 `overLimit=true`(막지 않음).\n\n**권한:** SELLER")
    ResponseEntity<ProposalGuideTextView> guideText(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "연락처 보기(P4g)",
            description = "공구 전용 링크 제안의 링크에서 [수락]하며 남긴 연락처. 그 브랜드만 본다. 남긴 날 + 6개월이 지나면 지워져 404 다.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "연락처"),
            @ApiResponse(responseCode = "404", description = "`PROPOSAL_NOT_FOUND` · `PROPOSAL_CONTACT_NOT_FOUND`")})
    ResponseEntity<ProposalContactResponse> contact(@Parameter(description = "제안서 ID") Long proposalId,
                                                    @Parameter(description = "연락처 ID") Long contactId);
}
