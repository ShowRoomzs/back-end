package showroomz.api.common.proposal.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import showroomz.api.common.proposal.docs.CommonProposalInviteControllerDocs;
import showroomz.api.common.proposal.dto.ProposalInviteViewResponse;
import showroomz.domain.proposal.service.ProposalInviteService;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/v1/common/proposal-invites")
@RequiredArgsConstructor
public class CommonProposalInviteController implements CommonProposalInviteControllerDocs {

    private final ProposalInviteService inviteService;

    @Override
    @GetMapping("/{code}")
    public ResponseEntity<ProposalInviteViewResponse> view(@PathVariable("code") String code) {
        return ResponseEntity.ok(ProposalInviteViewResponse.of(inviteService.view(code, LocalDateTime.now())));
    }

    @Override
    @PostMapping("/{code}/decline")
    public ResponseEntity<Void> decline(@PathVariable("code") String code) {
        inviteService.decline(code, LocalDateTime.now());
        return ResponseEntity.noContent().build();
    }
}
