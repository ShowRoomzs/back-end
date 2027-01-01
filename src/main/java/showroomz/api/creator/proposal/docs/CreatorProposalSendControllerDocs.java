package showroomz.api.creator.proposal.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.common.proposal.dto.ProposalAcceptRequest;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;

import java.util.List;

@Tag(name = "Creator - Proposal", description = "쇼룸 스튜디오 받은 제안(S14 ~ S19 · 61 설계서 7-4)")
public interface CreatorProposalSendControllerDocs {

    @Operation(summary = "받은 제안 상세(S19 · S19a)",
            description = "제안서 내용 전체(담당자 `content.contact` 포함 — 전화는 브랜드가 보여 주기를 켠 때만 · 탈퇴한 브랜드면 null · 기다리는 동안 브랜드가 고치면 고친 내용 — `contentModifiedAt`) · 받은 날 · 받은 길 · 상태 · 회신 기한. `actions.canRespond` 면 [거절] [수락]. "
                    + "연결 요청에 붙어 온 건이 아직 요청함에 있으면 `actions.answerInRequestInbox` — 요청함에서 답한다.\n\n**권한:** CREATOR")
    @ApiResponses({@ApiResponse(responseCode = "404", description = "`PROPOSAL_SEND_NOT_FOUND`")})
    ResponseEntity<ProposalSendDetailResponse> detail(Long sendId);

    @Operation(summary = "제안 수락(S16)",
            description = "기다리는 중 · 기한 안 · 연결된 스레드의 건만. 대화에 회색 한 줄이 남고 브랜드에게 알림이 간다. 되돌릴 수 없다.\n\n"
                    + "- `snapshotId` 에 화면에서 본 상세의 값을 보낸다 — 그 사이 브랜드가 고쳤으면 409 `PROPOSAL_CONTENT_CHANGED`. 빼면 검사하지 않는다\n"
                    + "- 기한 지남 → 409 `PROPOSAL_REPLY_EXPIRED` · 이미 답함 → 409 `PROPOSAL_SEND_NOT_PENDING`\n"
                    + "- 연결 요청이 아직 기다리는 중 → 409 `PROPOSAL_ANSWER_IN_REQUEST_INBOX`\n"
                    + "- 정지 중 → 409 `CREATOR_SUSPENDED`(거절은 된다)\n\n**권한:** CREATOR")
    @ApiResponses({@ApiResponse(responseCode = "409", description = "내용이 바뀜 · 기한 지남 · 이미 답함 · 요청함에서 답해야 함 · 정지")})
    ResponseEntity<ProposalSendDetailResponse> accept(Long sendId, ProposalAcceptRequest request);

    @Operation(summary = "제안 거절(S17)", description = "수락과 같은 조건 · 이유는 받지 않는다 · 정지 중에도 된다.\n\n**권한:** CREATOR")
    ResponseEntity<ProposalSendDetailResponse> reject(Long sendId);

    @Operation(summary = "스레드 제안 패널(S15)", description = "이 스레드 브랜드에게 받은 제안(최신 순).\n\n**권한:** CREATOR")
    ResponseEntity<List<ProposalSendSummaryItem>> threadProposals(Long threadId);

    @Operation(summary = "받은 제안 PDF(S15 · S19)", description = "스튜디오판 — 담당자 칸 · 회신 방법 없음. 취소 · 마감된 건도 받은 때 사본이라 받을 수 있다.\n\n응답은 `application/pdf` 바이트(`Content-Disposition: attachment` · 파일 이름 `{브랜드}_{제목}_제안서.pdf` · "
            + "`Cache-Control: no-store`). 렌더 실패는 503 `PROPOSAL_PDF_GENERATION_FAILED`.\n\n**권한:** CREATOR")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "PDF", content = @Content(mediaType = "application/pdf")),
            @ApiResponse(responseCode = "404", description = "`PROPOSAL_SEND_NOT_FOUND`")})
    ResponseEntity<byte[]> pdf(@Parameter(description = "보낸 건 ID") Long sendId);
}
