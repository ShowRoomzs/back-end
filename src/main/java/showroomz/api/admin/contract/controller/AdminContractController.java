package showroomz.api.admin.contract.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import showroomz.api.admin.contract.docs.AdminContractControllerDocs;
import showroomz.api.admin.contract.dto.AdminContractBoardDto.Board;
import showroomz.api.admin.contract.dto.AdminContractDto.*;
import showroomz.api.admin.contract.service.*;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.domain.contract.type.*;
import showroomz.global.dto.*;
import showroomz.global.error.exception.*;
import showroomz.global.privacy.PrivacyAccess;
import showroomz.global.privacy.PrivacyTarget;

@RestController
@RequestMapping("/v1/admin/contracts")
@RequiredArgsConstructor
public class AdminContractController implements AdminContractControllerDocs {
    private final AdminContractQueryService queries;
    private final AdminContractBoardService boards;
    private final AdminContractCommandService commands;
    private final AdminContractDocumentService documents;
    private final ContractDraftService drafts;

    @GetMapping
    public PageResponse<ListItem> list(@RequestParam(defaultValue = "ALL") AdminContractTab tab,
            @RequestParam(required = false) AdminContractQueue queue, @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long marketId, @RequestParam(required = false) Long creatorId,
            @RequestParam(required = false) AdminContractSort sort, @ModelAttribute PagingRequest paging) {
        if (paging.getSize() != 20 && paging.getSize() != 50) throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        if (sort == null) {   // 계약 성립 · 종료 탭은 최근 순이 기본(68 계획 · AG-24)
            sort = tab == AdminContractTab.CONCLUDED || tab == AdminContractTab.CLOSED
                    ? AdminContractSort.RECENT_DESC : AdminContractSort.REVIEW_REQUESTED_ASC;
        }
        return queries.list(tab, queue, keyword, marketId, creatorId, sort, paging.toPageable(Sort.unsorted()));
    }
    @GetMapping("/summary")
    public Summary summary() { return queries.summary(); }
    @GetMapping("/board")
    public Board board(@RequestParam(required = false) AdminContractBoardGroup group, @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "RECENT_DESC") AdminContractSort sort, @ModelAttribute PagingRequest paging) {
        if (paging.getSize() != 20 && paging.getSize() != 50 && paging.getSize() != 100) throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        return boards.board(group, keyword, sort, paging.toPageable(Sort.unsorted()));
    }
    @GetMapping("/{id}")
    public Detail detail(@PathVariable Long id) { return queries.detail(id); }
    @PostMapping("/{id}/review/approve")
    public ProcessResponse approve(@PathVariable Long id, @Valid @RequestBody ApproveRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.approve(id, operator(principal), request);
    }
    @PostMapping("/{id}/review/reject")
    public ProcessResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.reject(id, operator(principal), request);
    }
    @PutMapping("/{id}/signatures")
    public ProcessResponse signatures(@PathVariable Long id, @Valid @RequestBody SignatureRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.updateSignatures(id, operator(principal), request);
    }
    @PostMapping("/{id}/conclude")
    public ProcessResponse conclude(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal principal) { return commands.conclude(id, operator(principal)); }
    @PostMapping("/{id}/group-buy")
    public ProcessResponse createGroupBuy(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.createGroupBuy(id, operator(principal));
    }
    @PostMapping("/{id}/terminate")
    public ProcessResponse terminate(@PathVariable Long id, @Valid @RequestBody TerminateRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.terminate(id, operator(principal), request);
    }
    @PostMapping("/{id}/termination-request/reject")
    public ProcessResponse rejectTerminationRequest(@PathVariable Long id, @Valid @RequestBody TerminationRejectRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.rejectTerminationRequest(id, operator(principal), request);
    }
    @PostMapping("/{id}/close-consent-card")
    public CardResponse sendCancelConsentCard(@PathVariable Long id, @Valid @RequestBody CancelConsentCardRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.sendCancelConsentCard(id, operator(principal), request);
    }
    @PostMapping("/{id}/expire")
    public ProcessResponse expire(@PathVariable Long id, @Valid @RequestBody ExpireRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.expire(id, operator(principal), request);
    }
    @PostMapping("/{id}/cancel")
    public ProcessResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return commands.cancel(id, operator(principal), request);
    }
    @PostMapping("/{id}/resend/handle")
    public ProcessResponse resend(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal principal) { return commands.handleResend(id, operator(principal)); }
    @PostMapping("/{id}/documents/presign")
    public PresignResponse presign(@PathVariable Long id, @Valid @RequestBody PresignRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return documents.presign(id, operator(principal), request);
    }
    @PostMapping("/{id}/documents")
    public DownloadResponse register(@PathVariable Long id, @Valid @RequestBody RegisterDocumentRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        return documents.register(id, operator(principal), request);
    }
    @DeleteMapping("/{id}/documents/{type}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @PathVariable ContractDocumentType type, @AuthenticationPrincipal UserPrincipal principal) {
        documents.delete(id, operator(principal), type);
        return ResponseEntity.noContent().build();
    }
    @GetMapping("/{id}/documents/{type}")
    public DownloadResponse download(@PathVariable Long id, @PathVariable ContractDocumentType type) { return documents.download(id, type); }
    @GetMapping("/{id}/document-html")
    @PrivacyAccess(value = PrivacyTarget.CONTRACT, id = "id")
    public DocumentHtml documentHtml(@PathVariable Long id) { return drafts.html(id); }
    @GetMapping("/{id}/document-draft")
    @PrivacyAccess(value = PrivacyTarget.CONTRACT, id = "id")
    public DownloadResponse draft(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal principal) { return drafts.download(id, operator(principal)); }
    private Long operator(UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        return principal.getUserId();
    }
}
