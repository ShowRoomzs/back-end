package showroomz.api.creator.proposal.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.proposal.dto.ProposalAcceptRequest;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;
import showroomz.api.creator.proposal.docs.CreatorProposalSendControllerDocs;
import showroomz.api.creator.proposal.service.CreatorProposalSendService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class CreatorProposalSendController implements CreatorProposalSendControllerDocs {

    private final CreatorProposalSendService service;

    @Override
    @GetMapping("/v1/creator/proposal-sends/{sendId}")
    public ResponseEntity<ProposalSendDetailResponse> detail(@PathVariable("sendId") Long sendId) {
        return ResponseEntity.ok(service.detail(currentEmail(), sendId));
    }

    @Override
    @PostMapping("/v1/creator/proposal-sends/{sendId}/accept")
    public ResponseEntity<ProposalSendDetailResponse> accept(@PathVariable("sendId") Long sendId,
                                                             @RequestBody(required = false) ProposalAcceptRequest request) {
        return ResponseEntity.ok(service.accept(currentEmail(), sendId, ProposalAcceptRequest.snapshotIdOf(request)));
    }

    @Override
    @PostMapping("/v1/creator/proposal-sends/{sendId}/reject")
    public ResponseEntity<ProposalSendDetailResponse> reject(@PathVariable("sendId") Long sendId) {
        return ResponseEntity.ok(service.reject(currentEmail(), sendId));
    }

    @Override
    @GetMapping("/v1/creator/threads/{threadId}/proposals")
    public ResponseEntity<List<ProposalSendSummaryItem>> threadProposals(@PathVariable("threadId") Long threadId) {
        return ResponseEntity.ok(service.threadProposals(currentEmail(), threadId));
    }

    @Override
    @GetMapping("/v1/creator/proposal-sends/{sendId}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable("sendId") Long sendId) {
        return service.pdf(currentEmail(), sendId).toResponse();
    }

    static String currentEmail() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (!(principal instanceof UserPrincipal userPrincipal)) {
            throw new BusinessException(ErrorCode.INVALID_AUTH_INFO);
        }
        return userPrincipal.getUsername();
    }
}
