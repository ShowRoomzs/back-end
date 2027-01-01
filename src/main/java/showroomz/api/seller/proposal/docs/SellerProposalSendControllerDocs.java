package showroomz.api.seller.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;

import java.util.List;

@Tag(name = "Seller - Proposal Send", description = "파트너센터 보낸 제안 한 건 · 스레드 제안 패널(04 A13 · A15 · A17 · 61 설계서 7-2)")
public interface SellerProposalSendControllerDocs {

    @Operation(summary = "보낸 제안 상세(A15)",
            description = "보낸 때 사본 전체 + 받는 사람 · 보낸 길 · 상태 · 회신 기한 · 연결 요청 첨부. `actions.canCancel` · `canCreateContract` 로 버튼을 고른다.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "404", description = "`PROPOSAL_SEND_NOT_FOUND`")})
    ResponseEntity<ProposalSendDetailResponse> detail(Long sendId);

    @Operation(summary = "보내기 취소(A17)",
            description = "기다리는 건만. 스레드 건이면 회색 한 줄 「보내기 취소」가 남는다. 연결 요청이 아직 기다리는 중인 건은 요청 취소(`POST /v1/seller/connection-requests/{id}/cancel`)로 "
                    + "거둬들인다(409). 알림 없음 · 정지 중에도 된다.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "409", description = "`PROPOSAL_SEND_NOT_PENDING`")})
    ResponseEntity<ProposalSendDetailResponse> cancel(Long sendId);

    @Operation(summary = "스레드 제안 패널(A13)",
            description = "이 스레드의 인플루언서에게 보낸 제안 전부(연결 요청 · 스레드 · 최신 순) — 제안서 이름 · 보낸 날 · 보낸 길 · 상태 · 요약(상품 · 공구가 · 리워드 · 기간 · 샘플 · 배송).\n\n**권한:** SELLER")
    ResponseEntity<List<ProposalSendSummaryItem>> threadProposals(Long threadId);

    @Operation(summary = "보낸 건 PDF(P4b)", description = "그 건의 사본 · 받는 사람 · 회신 기한. 링크로 보낸 건이면 회신 방법(QR · 링크)을 싣는다.\n\n응답은 `application/pdf` 바이트(`Content-Disposition: attachment` · 파일 이름 `{브랜드}_{제안서 이름}_제안서.pdf` · "
            + "`Cache-Control: no-store`). 렌더 실패는 503 `PROPOSAL_PDF_GENERATION_FAILED`.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "PDF", content = @Content(mediaType = "application/pdf")),
            @ApiResponse(responseCode = "404", description = "`PROPOSAL_SEND_NOT_FOUND`")})
    ResponseEntity<byte[]> pdf(@Parameter(description = "보낸 건 ID") Long sendId);
}
