package showroomz.api.creator.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.app.auth.DTO.RefreshTokenRequest;
import showroomz.api.app.auth.DTO.SocialLoginRequest;
import showroomz.api.app.auth.DTO.TokenResponse;
import showroomz.api.creator.auth.DTO.CreatorCompleteRegistrationRequest;
import showroomz.api.creator.auth.DTO.CreatorRegistrationInfoResponse;
import showroomz.api.creator.auth.DTO.ShowroomNameCheckResponse;
import showroomz.api.creator.auth.docs.CreatorAuthControllerDocs;
import showroomz.api.creator.auth.service.CreatorAuthService;
import showroomz.api.creator.auth.service.PendingApplicantInviteBinder;
import showroomz.api.creator.auth.service.PendingApplicantLoginException;
import showroomz.api.common.proposal.service.ProposalVisitorCookie;
import showroomz.global.utils.HeaderUtil;

@RestController
@RequestMapping("/v1/creator/auth")
@RequiredArgsConstructor
public class CreatorAuthController implements CreatorAuthControllerDocs {

    private final CreatorAuthService creatorAuthService;
    private final PendingApplicantInviteBinder inviteBinder;
    private final ProposalVisitorCookie visitorCookie;

    @Override
    @PostMapping("/social/login")
    public ResponseEntity<TokenResponse> socialLogin(
            HttpServletRequest request,
            @Valid @RequestBody SocialLoginRequest socialLoginRequest) {

        try {
            return ResponseEntity.ok(creatorAuthService.socialLogin(request, socialLoginRequest));
        } catch (PendingApplicantLoginException e) {
            throw inviteBinder.bind(e, socialLoginRequest.getInviteCode(), visitorCookie.read(request));
        }
    }

    @Override
    @GetMapping("/check-showroom-name")
    public ResponseEntity<ShowroomNameCheckResponse> checkShowroomName(
            @RequestParam("showroomName") String showroomName) {
        return ResponseEntity.ok(creatorAuthService.checkShowroomName(showroomName));
    }

    @Override
    @GetMapping("/registration-info")
    public ResponseEntity<CreatorRegistrationInfoResponse> getRegistrationInfo(HttpServletRequest request) {
        String registerToken = HeaderUtil.getAccessToken(request);
        return ResponseEntity.ok(creatorAuthService.getRegistrationInfo(registerToken));
    }

    @Override
    @PostMapping("/complete-registration")
    public ResponseEntity<TokenResponse> completeRegistration(
            HttpServletRequest request,
            @Valid @RequestBody CreatorCompleteRegistrationRequest registrationRequest) {

        String registerToken = HeaderUtil.getAccessToken(request);
        TokenResponse tokenResponse = creatorAuthService.completeRegistration(registerToken, registrationRequest);
        return ResponseEntity.ok(tokenResponse);
    }

    @Override
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody RefreshTokenRequest refreshRequest) {
        creatorAuthService.logout(refreshRequest.getRefreshToken());
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }
}
