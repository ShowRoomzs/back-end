package showroomz.api.common.proposal.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.proposal.docs.CommonProposalInviteControllerDocs;
import showroomz.api.common.proposal.dto.ProposalInviteContactRequest;
import showroomz.api.common.proposal.dto.ProposalInviteProductResponse;
import showroomz.api.common.proposal.dto.ProposalInviteViewResponse;
import showroomz.api.common.proposal.service.ProposalInvitePageService;
import showroomz.api.common.proposal.service.ProposalVisitorCookie;
import showroomz.domain.proposal.service.ProposalContactService;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalLinkVisitors;
import showroomz.global.config.properties.ProposalProperties;
import showroomz.global.ratelimit.RequestRateLimiter;
import showroomz.global.utils.ClientUtils;
import showroomz.global.utils.LockConflictRetry;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/v1/common/proposal-invites")
@RequiredArgsConstructor
public class CommonProposalInviteController implements CommonProposalInviteControllerDocs {

    private final ProposalInvitePageService pageService;
    private final ProposalInviteService inviteService;
    private final ProposalContactService contactService;
    private final ProposalLinkVisitors visitors;
    private final ProposalVisitorCookie visitorCookie;
    private final RequestRateLimiter rateLimiter;
    private final ProposalProperties properties;

    @Override
    @GetMapping("/{code}")
    public ResponseEntity<ProposalInviteViewResponse> view(@AuthenticationPrincipal UserPrincipal principal,
                                                           @PathVariable("code") String code,
                                                           @RequestParam(value = "preview", defaultValue = "false") boolean preview,
                                                           HttpServletRequest request, HttpServletResponse response) {
        limitRead(request);
        LocalDateTime now = LocalDateTime.now();
        ProposalInvitePageService.Page page = pageService.view(code, principal, visitorCookie.read(request),
                ClientUtils.getUserAgent(request), preview, now);
        if (page.countableProposalId() != null && !HttpMethod.HEAD.matches(request.getMethod())) {
            String visitor = visitorCookie.readOrIssue(request, response);
            LockConflictRetry.run(() -> visitors.open(page.countableProposalId(), visitor, now));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page.body());
    }

    @Override
    @GetMapping("/{code}/products/{productId}")
    public ResponseEntity<ProposalInviteProductResponse> product(@PathVariable("code") String code,
                                                                 @PathVariable("productId") Long productId,
                                                                 HttpServletRequest request) {
        limitRead(request);
        return ResponseEntity.ok(pageService.product(code, productId, LocalDateTime.now()));
    }

    @Override
    @PostMapping("/{code}/decline")
    public ResponseEntity<Void> decline(@PathVariable("code") String code, HttpServletRequest request, HttpServletResponse response) {
        limitAnswer("proposal-decline", request);
        String visitor = visitorCookie.readOrIssue(request, response);
        LockConflictRetry.run(() -> inviteService.decline(code, visitor, LocalDateTime.now()));
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/{code}/contact")
    public ResponseEntity<Void> contact(@PathVariable("code") String code, @RequestBody ProposalInviteContactRequest body,
                                        HttpServletRequest request, HttpServletResponse response) {
        limitAnswer("proposal-contact", request);
        String visitor = visitorCookie.readOrIssue(request, response);
        LockConflictRetry.run(() -> contactService.accept(code, body.toInput(), body.snapshotId(), visitor, LocalDateTime.now()));
        return ResponseEntity.noContent().build();
    }

    private void limitRead(HttpServletRequest request) {
        rateLimiter.check("proposal-read", ClientUtils.getRemoteIP(request), properties.getRateLimit().getReadPerMinute());
    }

    private void limitAnswer(String action, HttpServletRequest request) {
        rateLimiter.check(action, ClientUtils.getRemoteIP(request), properties.getRateLimit().getAnswerPerMinute());
    }
}
