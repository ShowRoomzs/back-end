package showroomz.api.seller.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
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
import showroomz.api.seller.proposal.dto.ProposalInviteRequest;
import showroomz.api.seller.proposal.dto.ProposalInviteResponse;
import showroomz.api.seller.proposal.dto.ProposalListResponse;
import showroomz.api.seller.proposal.dto.ProposalRecipientListResponse;
import showroomz.api.seller.proposal.dto.ProposalSaveResponse;
import showroomz.api.seller.proposal.dto.ProposalThreadSendRequest;
import showroomz.api.seller.proposal.dto.ProposalThreadSendResponse;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.type.ProposalRecipientTab;

import java.util.List;

@Tag(name = "Seller - Proposal", description = "파트너센터 03a 제안(공구 제안서) — 작성 · 목록 · 상세 · 보낸 사람 · 대화방 보내기 · 삭제(61 설계서 7-1 · 7-2)")
public interface SellerProposalControllerDocs {

    @Operation(summary = "내 제안서 목록(P1)",
            description = "살아 있는 제안서 전부(≤ 10) · 최근 고친 순. 줄마다 상품 썸네일 앞 3개 · 상품 수 · 수락 / 거절(사람 기준) · `sendability`"
                    + "(OK 가 아니면 「기간 지남」 회색).\n\n**권한:** SELLER")
    ResponseEntity<ProposalListResponse> list();

    @Operation(summary = "작성 재료(P1a · P2)",
            description = "진열 상품 전량(옵션 · 정가) · 브랜드(이름 · 로고 · 공식 채널 · 소개 + `introHash`) · 배송 설정 · 담당자 기본값 · "
                    + "「초안을 채워 드려요」 초안(진열 상위 3개 상품 · 공구가 = 정가의 85% · 리워드율 10% · 기간 7일 조율 가능).\n\n**권한:** SELLER")
    ResponseEntity<ProposalFormSourcesResponse> formSources();

    @Operation(summary = "제안서 만들기(P2 저장)",
            description = "검증 실패는 400 `PROPOSAL_VALIDATION_FAILED` + `violations[{field, code, message}]` 로 한 번에 돌려준다(「고칠 곳이 N개」). "
                    + "비고에 연락처 · 링크가 있으면 400 `PROPOSAL_NOTE_CONTACT_NOT_ALLOWED`.\n\n"
                    + "브랜드 소개는 고쳤을 때만 `brandIntro` + `brandIntroBase`(form-sources 의 `brand.introHash`)를 보낸다 — 그 사이 프로필에서 바뀌었으면 "
                    + "409 `PROPOSAL_BRAND_INTRO_CHANGED`. 소개는 프로필 값 그 자체라 저장하면 프로필도 바뀐다.\n\n"
                    + "살아 있는 제안서가 10개면 409 `PROPOSAL_LIMIT_EXCEEDED`.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "저장 — `{proposalId, version}`"),
            @ApiResponse(responseCode = "400", description = "`PROPOSAL_VALIDATION_FAILED` · `PROPOSAL_NOTE_CONTACT_NOT_ALLOWED`"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_LIMIT_EXCEEDED` · `PROPOSAL_BRAND_INTRO_CHANGED`")
    })
    ResponseEntity<ProposalSaveResponse> create(ProposalForm form);

    @Operation(summary = "제안서 상세(P4)",
            description = "원본(폼 모양) · 담은 상품의 지금 값 · 브랜드 · 배송 · `sendability` · 수락 / 거절 · 보낸 사람 앞 8명 + 전체 수 · 공용 링크 상태.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "404", description = "`PROPOSAL_NOT_FOUND`")})
    ResponseEntity<ProposalDetailResponse> detail(Long proposalId);

    @Operation(summary = "제안서 고치기(P4 저장)",
            description = "`version` 필수 — 읽은 뒤 다른 곳에서 고쳤으면 409 `PROPOSAL_VERSION_CONFLICT`. 이미 보낸 건은 보낸 때 사본이라 바뀌지 않는다. "
                    + "공구 기간을 건드리지 않은 저장은 「시작일은 회신 기한 7일 뒤부터」로 막지 않는다(「기간 지남」 제안서도 다른 칸은 고칠 수 있음).\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "400", description = "`PROPOSAL_VALIDATION_FAILED`"),
            @ApiResponse(responseCode = "409", description = "`PROPOSAL_VERSION_CONFLICT` · `PROPOSAL_BRAND_INTRO_CHANGED`")
    })
    ResponseEntity<ProposalSaveResponse> update(Long proposalId, ProposalForm form);

    @Operation(summary = "복제 폼([복제])",
            description = "저장하지 않는다 — 원본 값 + 제목 「{제목} 사본」(30자에서 자름) + 공구 기간 비움. 화면이 새로 만들기로 연다. 10개 한도는 저장 때 판정.\n\n**권한:** SELLER")
    ResponseEntity<ProposalForm> duplicateForm(Long proposalId);

    @Operation(summary = "삭제 확인(P1b)", description = "제목들 · 답을 기다리는 사람 수.\n\n**권한:** SELLER")
    ResponseEntity<ProposalDeletePreviewResponse> deletePreview(@Parameter(description = "제안서 id들", example = "12,13") List<Long> ids);

    @Operation(summary = "제안서 삭제(P1b)",
            description = "기다리는 건은 모두 취소(대화방 건은 회색 한 줄 「보내기 취소」) · 붙은 연결 요청은 요청째 취소(스튜디오 요청함에서 사라짐) · "
                    + "초대 링크는 모두 닫힘. 수락된 건의 카드 · 사본은 남는다.\n\n**권한:** SELLER")
    ResponseEntity<ProposalDeleteResponse> delete(ProposalDeleteRequest request);

    @Operation(summary = "보낸 사람(P4a)",
            description = "사람마다 최신 건 한 줄 · 최근 보낸 순 · 페이지 없음. `tab` = ALL · WAITING(기다리는 중 · 링크 열림 · 가입 신청함) · ACCEPTED · REJECTED · "
                    + "ENDED(기한 지남 · 취소함). `keyword` 는 쇼룸명 · @아이디 부분 일치.\n\n**권한:** SELLER")
    ResponseEntity<ProposalRecipientListResponse> recipients(Long proposalId, ProposalRecipientTab tab, String keyword);

    @Operation(summary = "대화방으로 보내기(P3i · A16)",
            description = "이미 연결된 인플루언서에게. 메시지 · 첨부가 있으면 먼저 말풍선, 이어서 제안서 카드. 같은 `clientMessageId` 면 같은 카드를 돌려준다.\n\n"
                    + "- 연결 안 됨 → 409 `CONNECTION_NOT_CONNECTED`(연결 요청으로 보내야 함)\n"
                    + "- 오늘 보낼 수 없는 기간 → 409 `PROPOSAL_PERIOD_NOT_SENDABLE` · 저장 뒤 상품이 바뀜 → 409 `PROPOSAL_ITEMS_INVALID`(`invalidItems`)\n"
                    + "- 같은 제안서가 그 사람에게 기다리는 중 → 409 `PROPOSAL_ALREADY_PENDING`\n"
                    + "- 첨부는 3개 · PDF/JPG/PNG · 1개 20MB(대화방 기본보다 좁음)\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "보냄"),
            @ApiResponse(responseCode = "409", description = "연결 안 됨 · 보낼 수 없음 · 이미 기다리는 중 · 정지")
    })
    ResponseEntity<ProposalThreadSendResponse> sendToThread(Long proposalId, ProposalThreadSendRequest request);

    @Operation(summary = "미가입 초대 링크(P3e · 미리보기 버튼)",
            description = "`handle` 이 있으면 그 사람 전용 링크 — 같은 제안서 · 같은 아이디의 기다리는 건이 있으면 그 건을 다시 쓰고(보낸 사람 목록에 한 줄), "
                    + "같은 사본의 열린 링크도 다시 쓴다. 제안서를 고친 뒤면 새 코드가 나오지만 예전 코드도 같은 건으로 이어진다.\n\n"
                    + "`handle` 이 없으면 공용 링크(보낸 건을 만들지 않음 · 신청이 들어오면 그때 생김). 공용 링크를 닫았으면 409 "
                    + "`PROPOSAL_PUBLIC_LINK_CLOSED` — [새 링크 만들기](`POST .../public-link/renew`)로만 다시 연다(68 계획 · AK-52).\n\n"
                    + "`channel=GUIDE_TEXT` 면 `guideText` 를 함께 준다. `PDF` 면 이어서 `GET /v1/seller/proposals/invites/{code}/pdf`.\n\n"
                    + "넣은 아이디가 이미 입점한 인플루언서면 막지 않고 `registeredCreator` 를 싣는다.\n\n"
                    + "보내기 판정(기간 지남 · 상품 변동)에 걸리면 409 `PROPOSAL_PERIOD_NOT_SENDABLE` / `PROPOSAL_ITEMS_INVALID`. 정지 브랜드는 403.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "링크"),
            @ApiResponse(responseCode = "400", description = "아이디 형식 · channel 이 PDF · LINK · GUIDE_TEXT 가 아님"),
            @ApiResponse(responseCode = "409", description = "보낼 수 없는 제안서")
    })
    ResponseEntity<ProposalInviteResponse> createInvite(@Parameter(description = "제안서 ID") Long proposalId, ProposalInviteRequest request);

    @Operation(summary = "공용 링크 닫기(P4)",
            description = "이 제안서의 열린 공용 링크를 모두 닫는다. 이미 들어온 신청 건은 그대로다. 닫은 뒤에는 저절로 열리지 않는다 — "
                    + "[새 링크 만들기]로만(68 계획 · AK-52).\n\n**권한:** SELLER")
    ResponseEntity<Void> closePublicLinks(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "공용 링크 새로 만들기(68 계획 · AK-52)",
            description = "남은 공용 링크를 닫고 새 코드의 공용 링크를 만든다. 예전 링크(이미 건넨 PDF 의 QR)는 다시 열리지 않는다. "
                    + "보내기 판정은 초대 만들기와 같다.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "새 링크 — kind=PUBLIC"),
            @ApiResponse(responseCode = "409", description = "보낼 수 없는 제안서")
    })
    ResponseEntity<ProposalInviteResponse> renewPublicLink(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "안내문 미리보기(P3c)",
            description = "지금 원본으로 만든 안내문 — 받는 사람 · 메시지 없음 · 링크 자리는 `(제안 링크)`. 실제 보낼 글은 초대 API(`channel=GUIDE_TEXT`) 응답을 쓴다. "
                    + "글자 수가 1,000자를 넘으면 `overLimit=true`(막지 않음).\n\n**권한:** SELLER")
    ResponseEntity<ProposalGuideTextView> guideText(@Parameter(description = "제안서 ID") Long proposalId);

    @Operation(summary = "초대판 PDF 내려받기([PDF 내려받기])", description = "초대 API 가 준 코드의 PDF — 받는 사람(전용) · 메시지 · 회신 기한 · 회신 방법(QR · 링크)이 들어간다. 공용 링크면 「받은 날부터 N일」. 내 마켓의 코드만.\n\n응답은 `application/pdf` 바이트(`Content-Disposition: attachment` · 파일 이름 `{브랜드}_{제목}_제안서.pdf` · "
            + "`Cache-Control: no-store`). 렌더 실패는 503 `PROPOSAL_PDF_GENERATION_FAILED`.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "PDF", content = @Content(mediaType = "application/pdf")),
            @ApiResponse(responseCode = "404", description = "`PROPOSAL_INVITE_CLOSED` — 내 코드가 아님")})
    ResponseEntity<byte[]> invitePdf(@Parameter(description = "초대 코드") String code);
}
