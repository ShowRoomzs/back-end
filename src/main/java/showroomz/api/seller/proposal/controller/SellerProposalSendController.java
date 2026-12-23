package showroomz.api.seller.proposal.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;
import showroomz.api.seller.proposal.docs.SellerProposalSendControllerDocs;
import showroomz.api.seller.proposal.service.SellerProposalSendService;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SellerProposalSendController implements SellerProposalSendControllerDocs {

    private final SellerProposalSendService service;

    @Override
    @GetMapping("/v1/seller/proposal-sends/{sendId}")
    public ResponseEntity<ProposalSendDetailResponse> detail(@PathVariable("sendId") Long sendId) {
        return ResponseEntity.ok(service.detail(CurrentSeller.email(), sendId));
    }

    @Override
    @PostMapping("/v1/seller/proposal-sends/{sendId}/cancel")
    public ResponseEntity<ProposalSendDetailResponse> cancel(@PathVariable("sendId") Long sendId) {
        return ResponseEntity.ok(service.cancel(CurrentSeller.email(), sendId));
    }

    @Override
    @GetMapping("/v1/seller/threads/{threadId}/proposals")
    public ResponseEntity<List<ProposalSendSummaryItem>> threadProposals(@PathVariable("threadId") Long threadId) {
        return ResponseEntity.ok(service.threadProposals(CurrentSeller.email(), threadId));
    }

    @Override
    @GetMapping("/v1/seller/proposal-sends/{sendId}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable("sendId") Long sendId) {
        return service.pdf(CurrentSeller.email(), sendId).toResponse();
    }
}
