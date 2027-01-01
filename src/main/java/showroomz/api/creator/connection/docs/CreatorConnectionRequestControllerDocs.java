package showroomz.api.creator.connection.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.creator.connection.dto.ConnectionRequestAcceptRequest;
import showroomz.api.creator.connection.dto.ConnectionRequestAcceptResponse;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestDetail;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestItem;
import showroomz.domain.connection.type.ConnectionRequestBox;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

@Tag(name = "Creator - Connection Request", description = "쇼룸 스튜디오 받은 연결 요청(S12 ~ S12d · 61 설계서 7-4)")
public interface CreatorConnectionRequestControllerDocs {

    @Operation(summary = "받은 요청 목록(S12 왼쪽)",
            description = "`box=PENDING`(기다리는 중 · 기본) · `PROCESSED`(수락함 · 거절함 · 기한 지남). 브랜드가 취소한 요청은 내려오지 않는다. `keyword` 는 브랜드명 부분 일치.\n\n**권한:** CREATOR")
    ResponseEntity<PageResponse<ReceivedConnectionRequestItem>> list(
            @Parameter(description = "PENDING · PROCESSED") ConnectionRequestBox box,
            @Parameter(description = "브랜드명 검색") String keyword,
            PagingRequest pagingRequest);

    @Operation(summary = "받은 요청 상세(S12 · S12a)",
            description = "브랜드(이름 · 로고 · 소개 · 사이트) · 메시지 · 첨부 · 붙은 제안서 요약 · 회신 기한 · 버튼 상태. 기한이 지났는데 아직 마감 처리 전이면 `status = EXPIRED` 로 보인다.\n\n**권한:** CREATOR")
    @ApiResponses({
            @ApiResponse(responseCode = "404", description = "`CONNECTION_REQUEST_NOT_FOUND`"),
            @ApiResponse(responseCode = "410", description = "브랜드가 요청을 취소함 `CONNECTION_REQUEST_CANCELED`")
    })
    ResponseEntity<ReceivedConnectionRequestDetail> detail(Long requestId);

    @Operation(summary = "요청 수락(S12b ~ S12d)",
            description = "연결되고 스레드가 열린다(첫 카드 「연결 요청 수락」). 기본은 연결만 — `acceptProposal=true` 면 붙어 온 제안서도 함께 수락한다.\n\n"
                    + "- 회신 기한 지남 → 409 `CONNECTION_REQUEST_EXPIRED` · 이미 처리됨 → 409 `CONNECTION_REQUEST_NOT_PENDING` · 취소됨 → 410\n"
                    + "- 함께 수락하는데 `snapshotId` 가 지금 제안서와 다름 → 409 `PROPOSAL_CONTENT_CHANGED`(새로 불러와 보여 준다)\n"
                    + "- 정지 · 탈퇴 심사 중 → 409 · 상대 브랜드 정지 → 409 `BRAND_COUNTERPARTY_SUSPENDED`\n\n**권한:** CREATOR")
    ResponseEntity<ConnectionRequestAcceptResponse> accept(Long requestId, ConnectionRequestAcceptRequest request);

    @Operation(summary = "요청 거절",
            description = "붙어 온 제안서도 함께 거절된다. 이유는 받지 않는다. 정지 · 탈퇴 심사 중에도 거절할 수 있다.\n\n**권한:** CREATOR")
    @ApiResponses({@ApiResponse(responseCode = "204", description = "거절함")})
    ResponseEntity<Void> reject(Long requestId);

    @Operation(summary = "첨부 다운로드",
            description = "나에게 온 · 취소되지 않은 요청의 첨부만. 5분짜리 URL.\n\n**권한:** CREATOR")
    ResponseEntity<AttachmentDownloadResponse> download(Long attachmentId);
}
