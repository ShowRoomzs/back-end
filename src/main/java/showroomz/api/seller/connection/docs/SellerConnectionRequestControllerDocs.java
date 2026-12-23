package showroomz.api.seller.connection.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateRequest;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateResponse;
import showroomz.api.seller.connection.dto.SentConnectionRequestDetail;
import showroomz.api.seller.connection.dto.SentConnectionRequestItem;
import showroomz.domain.connection.type.ConnectionRequestBox;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

@Tag(name = "Seller - Connection Request", description = "파트너센터 보낸 연결 요청(04 B1 ~ B7c · 61 설계서 7-3)")
public interface SellerConnectionRequestControllerDocs {

    @Operation(summary = "연결 요청 보내기",
            description = "쇼룸 검색(`GET /v1/seller/connections/creators`)에서 고른 쇼룸에게 연결 요청을 보낸다. 메시지 200자 · 첨부 3개(PDF · JPG · PNG · 20MB)는 선택.\n\n"
                    + "03a 보내기 창에서 `proposalId` 를 주면 제안서를 붙여 보낸다 — 회신 기한은 제안서의 회신 기한(보낸 날 KST + 7 · 14 · 30일 23:59:59).\n\n"
                    + "- 이미 연결된 쇼룸 → 409 `CONNECTION_ALREADY_CONNECTED`(대화방으로 보내기를 써야 함)\n"
                    + "- 이미 요청 중 → 409 `CONNECTION_ALREADY_EXISTS`\n"
                    + "- 정지 중인 브랜드 → 409 `BRAND_SUSPENDED` · 정지된 쇼룸 → 409 `CREATOR_COUNTERPARTY_SUSPENDED`\n\n"
                    + "**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "보냄 — 화면은 「보낸 요청」 탭의 그 줄을 연다"),
            @ApiResponse(responseCode = "400", description = "메시지 200자 초과 · 첨부 규칙 위반(`CONNECTION_REQUEST_ATTACHMENT_INVALID`) · 업로드 확인 전 첨부(`ATTACHMENT_NOT_UPLOADED`)"),
            @ApiResponse(responseCode = "409", description = "이미 연결됨 · 이미 요청 중 · 정지")
    })
    ResponseEntity<ConnectionRequestCreateResponse> create(ConnectionRequestCreateRequest request);

    @Operation(summary = "보낸 요청 목록(B7 왼쪽)",
            description = "`box=PENDING`(기다리는 중 · 기본) · `PROCESSED`(처리함 — 수락 · 거절 · 기한 지남 · 취소함, 기한 없이 모두). "
                    + "`keyword` 는 쇼룸명 부분 일치. 처리된 순(기다리는 중은 보낸 순) 최근 먼저. 「보낸 요청 N」 탭 숫자는 `GET /v1/seller/threads/summary` 의 `pendingSentRequests`.\n\n**권한:** SELLER")
    ResponseEntity<PageResponse<SentConnectionRequestItem>> list(
            @Parameter(description = "PENDING · PROCESSED") ConnectionRequestBox box,
            @Parameter(description = "쇼룸명 검색") String keyword,
            PagingRequest pagingRequest);

    @Operation(summary = "보낸 요청 상세(B7 · B7a 오른쪽)",
            description = "메시지 · 첨부 · 붙인 제안서 요약 · 회신 기한 · 상태 · 수락됐으면 대화방 id · [요청 취소] · [다시 요청] 가능 여부. 남의 요청은 404.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "404", description = "`CONNECTION_REQUEST_NOT_FOUND`")})
    ResponseEntity<SentConnectionRequestDetail> detail(Long requestId);

    @Operation(summary = "요청 취소(B7b)",
            description = "기다리는 중인 요청만. 붙은 제안서도 함께 취소된다. 스튜디오 요청함에서는 그 줄이 사라진다. 알림 없음.\n\n**권한:** SELLER")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "취소된 요청 상세"),
            @ApiResponse(responseCode = "409", description = "이미 처리된 요청 `CONNECTION_REQUEST_NOT_PENDING`")
    })
    ResponseEntity<SentConnectionRequestDetail> cancel(Long requestId);

    @Operation(summary = "첨부 업로드 URL 발급",
            description = "PDF · JPG · PNG · 1개 20MB. 응답의 `uploadUrl` 로 `requiredContentType` 을 실어 PUT 한 뒤 complete 를 부른다. 받는 사람을 고르기 전에도 올릴 수 있다. "
                    + "24시간 안에 요청에 붙지 않으면 지워진다.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "400", description = "`CONNECTION_REQUEST_ATTACHMENT_INVALID`")})
    ResponseEntity<PresignResponse> presign(PresignRequest request);

    @Operation(summary = "첨부 업로드 확인",
            description = "S3 에 실제로 올라간 크기 · 형식을 다시 본다. 규칙 밖이면 `status = REJECTED`(다시 올려야 함). 아직 안 올라갔으면 400 `ATTACHMENT_NOT_UPLOADED`.\n\n**권한:** SELLER")
    ResponseEntity<ConnectionRequestAttachmentItem> complete(Long attachmentId);

    @Operation(summary = "첨부 내려받기",
            description = "원래 파일 이름으로 저장되는 5분짜리 URL. 내가 올린 첨부만.\n\n**권한:** SELLER")
    ResponseEntity<AttachmentDownloadResponse> download(Long attachmentId);
}
