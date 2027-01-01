package showroomz.api.app.proposal.controller;

import jakarta.servlet.http.HttpServletRequest;
import showroomz.api.common.proposal.dto.ProposalAcceptRequest;
import showroomz.api.common.proposal.service.ProposalVisitorCookie;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.RequestBody;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.app.proposal.docs.UserProposalInviteControllerDocs;
import showroomz.api.app.proposal.dto.ProposalInviteClaimResponse;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.LockConflictRetry;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/v1/user/proposal-invites")
@RequiredArgsConstructor
public class UserProposalInviteController implements UserProposalInviteControllerDocs {

    private final ProposalInviteService inviteService;
    private final UserRepository userRepository;
    private final ProposalVisitorCookie visitorCookie;

    @Override
    @PostMapping("/{code}/claim")
    public ResponseEntity<ProposalInviteClaimResponse> claim(@AuthenticationPrincipal UserPrincipal principal,
                                                             @PathVariable("code") String code,
                                                             @RequestBody(required = false) ProposalAcceptRequest body,
                                                             HttpServletRequest request) {
        if (principal == null || principal.getUserId() == null) {
            throw new BusinessException(ErrorCode.INVALID_AUTH_INFO);
        }
        Users user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        String visitor = visitorCookie.read(request);
        return ResponseEntity.ok(ProposalInviteClaimResponse.of(
                LockConflictRetry.call(() -> inviteService.claim(code, user,
                        ProposalAcceptRequest.snapshotIdOf(body), visitor, LocalDateTime.now()))));
    }
}
