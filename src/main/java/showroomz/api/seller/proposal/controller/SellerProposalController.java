package showroomz.api.seller.proposal.controller;

import org.springframework.http.CacheControl;
import showroomz.api.seller.proposal.dto.ProposalContactResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import showroomz.api.seller.proposal.docs.SellerProposalControllerDocs;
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
import showroomz.api.seller.proposal.service.SellerProposalInviteService;
import showroomz.api.seller.proposal.service.SellerProposalSendService;
import showroomz.api.seller.proposal.service.SellerProposalService;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.type.ProposalRecipientTab;
import showroomz.global.utils.LockConflictRetry;

import java.util.List;

@RestController
@RequestMapping("/v1/seller/proposals")
@RequiredArgsConstructor
public class SellerProposalController implements SellerProposalControllerDocs {

    private final SellerProposalService service;
    private final SellerProposalSendService sendService;
    private final SellerProposalInviteService inviteService;

    @Override
    @GetMapping
    public ResponseEntity<ProposalListResponse> list() {
        return ResponseEntity.ok(service.list(CurrentSeller.email()));
    }

    @Override
    @GetMapping("/form-sources")
    public ResponseEntity<ProposalFormSourcesResponse> formSources() {
        return ResponseEntity.ok(service.formSources(CurrentSeller.email()));
    }

    @Override
    @PostMapping
    public ResponseEntity<ProposalSaveResponse> create(@RequestBody ProposalForm form) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentSeller.email(), form));
    }

    @Override
    @GetMapping("/{proposalId}")
    public ResponseEntity<ProposalDetailResponse> detail(@PathVariable("proposalId") Long proposalId) {
        return ResponseEntity.ok(service.detail(CurrentSeller.email(), proposalId));
    }

    @Override
    @PutMapping("/{proposalId}")
    public ResponseEntity<ProposalSaveResponse> update(@PathVariable("proposalId") Long proposalId, @RequestBody ProposalForm form) {
        return ResponseEntity.ok(LockConflictRetry.call(() -> service.update(CurrentSeller.email(), proposalId, form)));
    }

    @Override
    @GetMapping("/{proposalId}/duplicate-form")
    public ResponseEntity<ProposalForm> duplicateForm(@PathVariable("proposalId") Long proposalId) {
        return ResponseEntity.ok(service.duplicateForm(CurrentSeller.email(), proposalId));
    }

    @Override
    @GetMapping("/delete-preview")
    public ResponseEntity<ProposalDeletePreviewResponse> deletePreview(@RequestParam("ids") List<Long> ids) {
        return ResponseEntity.ok(sendService.deletePreview(CurrentSeller.email(), ids));
    }

    @Override
    @PostMapping("/delete")
    public ResponseEntity<ProposalDeleteResponse> delete(@Valid @RequestBody ProposalDeleteRequest request) {
        return ResponseEntity.ok(sendService.delete(CurrentSeller.email(), request.ids()));
    }

    @Override
    @GetMapping("/{proposalId}/recipients")
    public ResponseEntity<ProposalRecipientListResponse> recipients(@PathVariable("proposalId") Long proposalId,
                                                                    @RequestParam(value = "tab", defaultValue = "ALL") ProposalRecipientTab tab,
                                                                    @RequestParam(value = "keyword", required = false) String keyword) {
        return ResponseEntity.ok(service.recipients(CurrentSeller.email(), proposalId, tab, keyword));
    }

    @Override
    @PostMapping("/{proposalId}/thread-sends")
    public ResponseEntity<ProposalThreadSendResponse> sendToThread(@PathVariable("proposalId") Long proposalId,
                                                                   @Valid @RequestBody ProposalThreadSendRequest request) {
        ProposalThreadSendResponse r = sendService.sendToThread(CurrentSeller.email(), proposalId, request);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(r);
    }

    @Override
    @PostMapping("/{proposalId}/invites")
    public ResponseEntity<ProposalInviteResponse> createInvite(@PathVariable("proposalId") Long proposalId) {
        return ResponseEntity.ok(LockConflictRetry.call(() -> inviteService.copyPublicLink(CurrentSeller.email(), proposalId)));
    }

    @Override
    @PostMapping("/{proposalId}/public-link/close")
    public ResponseEntity<Void> closePublicLinks(@PathVariable("proposalId") Long proposalId) {
        LockConflictRetry.run(() -> inviteService.closePublicLinks(CurrentSeller.email(), proposalId));
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/{proposalId}/public-link/renew")
    public ResponseEntity<ProposalInviteResponse> renewPublicLink(@PathVariable("proposalId") Long proposalId) {
        return ResponseEntity.ok(LockConflictRetry.call(() -> inviteService.renewPublicLink(CurrentSeller.email(), proposalId)));
    }

    @Override
    @GetMapping("/{proposalId}/guide-text")
    public ResponseEntity<ProposalGuideTextView> guideText(@PathVariable("proposalId") Long proposalId) {
        return ResponseEntity.ok(inviteService.guideTextPreview(CurrentSeller.email(), proposalId));
    }

    @Override
    @GetMapping("/{proposalId}/contacts/{contactId}")
    public ResponseEntity<ProposalContactResponse> contact(@PathVariable("proposalId") Long proposalId,
                                                           @PathVariable("contactId") Long contactId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(inviteService.contact(CurrentSeller.email(), proposalId, contactId));
    }
}
