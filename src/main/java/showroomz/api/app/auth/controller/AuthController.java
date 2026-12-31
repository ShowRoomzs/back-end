package showroomz.api.app.auth.controller;

import java.util.List;
import showroomz.domain.member.user.type.NotificationToggle;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import showroomz.api.app.auth.DTO.*;
import showroomz.api.app.auth.docs.AuthControllerDocs;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.auth.refreshToken.UserRefreshToken;
import showroomz.api.app.auth.refreshToken.UserRefreshTokenRepository;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.service.AppleTokenRevoker;
import showroomz.api.app.auth.service.AuthService;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.api.app.auth.service.IdentityVerificationService;
import showroomz.api.app.auth.service.SocialLoginService.SocialLoginResult;
import showroomz.api.app.auth.token.AuthToken;
import showroomz.api.app.auth.token.AuthTokenProvider;
import showroomz.api.app.auth.token.WebRefreshTokenCookie;
import showroomz.api.app.user.DTO.NicknameCheckResponse;
import showroomz.api.app.user.DTO.WithdrawalRequest;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.app.user.service.UserService;
import showroomz.domain.history.entity.UserConsentHistory;
import showroomz.domain.history.repository.UserConsentHistoryRepository;
import showroomz.domain.history.type.ConsentType;
import showroomz.domain.terms.service.TermsConsentRecorder;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.domain.member.user.entity.Users;
import showroomz.global.config.properties.AppProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.ClientUtils;
import showroomz.global.utils.HeaderUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/v1/user/auth")
@RequiredArgsConstructor
public class AuthController implements AuthControllerDocs {

    private final AppProperties appProperties;
    private final AuthTokenProvider tokenProvider;
    private final UserRefreshTokenRepository userRefreshTokenRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final AuthService authService;
    private final IdentityVerificationService identityVerificationService;
    private final UserConsentHistoryRepository userConsentHistoryRepository;
    private final WebRefreshTokenCookie webRefreshTokenCookie;
    private final AppleTokenRevoker appleTokenRevoker;
    private final TermsConsentRecorder termsConsentRecorder;
    
    private final static long THREE_DAYS_MSEC = 259200000;
    private final static long REGISTER_TOKEN_EXPIRY_MSEC = 5 * 60 * 1000;

    @Override
    @PostMapping("/social/login")
    public ResponseEntity<?> socialLogin(
            HttpServletRequest request,
            @RequestBody @Valid SocialLoginRequest socialLoginRequest) {

        SocialLoginResult result = authService.authenticateSocial(socialLoginRequest, true);

        // 신규 회원(GUEST)인 경우 registerToken 반환 (5분 유효)
        if (result.isNewMember()) {
            Date now = new Date();
            AuthToken registerToken = tokenProvider.createAuthToken(
                    result.getUser().getUsername(),
                    new Date(now.getTime() + REGISTER_TOKEN_EXPIRY_MSEC)
            );

            String clientIp = ClientUtils.getRemoteIP(request);
            String userAgent = ClientUtils.getUserAgent(request);
            if (result.getUser() != null) {
                authService.saveLoginHistory(result.getUser().getId(), clientIp, userAgent);
                // 가입 미완료(GUEST)여도 기기는 이미 특정된다. 가입을 마치고 다시 로그인할 때까지
                // 기다리면 첫 로그인 직후의 알림을 놓친다.
                authService.saveDeviceToken(result.getUser().getId(),
                        socialLoginRequest.getFcmToken(), socialLoginRequest.getPlatform());
            }

            return ResponseEntity.ok(new TokenResponse(registerToken.getToken()));
        }

        Users user = result.getUser();

        TokenResponse tokenResponse = authService.generateTokens(
                user.getUsername(),
                user.getRoleType(),
                user.getId(),
                false
        );

        String clientIp = ClientUtils.getRemoteIP(request);
        String userAgent = ClientUtils.getUserAgent(request);
        authService.saveLoginHistory(user.getId(), clientIp, userAgent);
        authService.saveDeviceToken(user.getId(),
                socialLoginRequest.getFcmToken(), socialLoginRequest.getPlatform());

        return withWebRefreshCookie(HttpStatus.OK,
                webRefreshTokenCookie.isWeb(socialLoginRequest.getPlatform()), tokenResponse);
    }
    
    @Override
    @PostMapping("/social/signup")
    public ResponseEntity<?> register(
            HttpServletRequest request,
            @RequestBody @Valid RegisterRequest registerRequest) {
        // 1. registerToken 검증
        String registerTokenStr = HeaderUtil.getAccessToken(request);
        if (registerTokenStr == null || registerTokenStr.isEmpty()) {
            throw new BusinessException(ErrorCode.REGISTER_EXPIRED);
        }

        AuthToken registerToken = tokenProvider.convertAuthToken(registerTokenStr);
        if (!registerToken.validate()) {
            throw new BusinessException(ErrorCode.REGISTER_EXPIRED);
        }

        Claims claims = registerToken.getTokenClaims();
        if (claims == null) {
            throw new BusinessException(ErrorCode.REGISTER_EXPIRED);
        }

        String username = claims.getSubject();

        // 2. 닉네임 검증 (형식, 금칙어, 중복 체크)
        NicknameCheckResponse nicknameCheck = userService.checkNickname(registerRequest.getNickname());
        if (!nicknameCheck.getIsAvailable()) {
            if ("INVALID_FORMAT".equals(nicknameCheck.getCode()) || "INVALID_LENGTH".equals(nicknameCheck.getCode())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
            } else if ("PROFANITY".equals(nicknameCheck.getCode())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
            } else if ("DUPLICATE".equals(nicknameCheck.getCode())) {
                throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
            }
        }

        // 3. Users 조회
        Users user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        // 이미 회원가입이 완료된 사용자(GUEST가 아닌 경우)는 재가입 불가
        if (user.getRoleType() != RoleType.GUEST) {
            throw new BusinessException(ErrorCode.ALREADY_REGISTERED);
        }

        // 4. 본인인증(C0-2) 결과 결합 — 완료 API(POST /identity-verifications/{id}/complete)가 보관한 VERIFIED 행을 회원 행으로 옮긴다.
        //    실명·생년월일·성별·연락처·CI/DI 는 사용자 입력이 아니라 인증 결과다. 만 14세 판정은 완료 API 에서 끝났다(57 설계서 3-3).
        //    없으면 400 IDENTITY_VERIFICATION_REQUIRED.
        identityVerificationService.consumeForSignup(user, LocalDateTime.now());

        user.setNickname(registerRequest.getNickname());

        // 동의 항목 저장
        user.setAgeAgree(registerRequest.isAgeAgree());
        user.setServiceAgree(registerRequest.isServiceAgree());
        user.setPrivacyAgree(registerRequest.isPrivacyAgree());
        // 광고성 정보 수신은 C15 설정의 토글과 같은 값이다. 동의 일시를 남겨야 철회 통지 근거가 되므로
        // 값 설정과 이력 기록을 함께 처리한다.
        boolean marketingAgree = registerRequest.getMarketingAgree() != null && registerRequest.getMarketingAgree();
        if (user.updateMarketingAgree(marketingAgree)) {
            userConsentHistoryRepository.save(UserConsentHistory.builder()
                    .user(user)
                    .consentType(ConsentType.MARKETING)
                    .agreed(marketingAgree)
                    .build());
        }
        // C15 광고성 토글 3종(새 공구 · 새 게시물 · 마감 임박)도 가입 [선택] 동의를 따른다(1017 설계서 2-2) — 동의했으면 켜고 동의 일시 ·
        // 이력을 남긴다. 동의하지 않았으면 끈 채로 둔다(가입 시점의 미동의는 철회가 아니라 이력이 없다).
        LocalDateTime consentAt = LocalDateTime.now();
        // 마케팅 목적의 개인정보 이용은 광고성 정보 수신과 다른 동의다(1226 AF-53) — 보내지 않는 예전 앱은 미동의.
        boolean marketingPrivacyAgree = Boolean.TRUE.equals(registerRequest.getMarketingPrivacyAgree());
        user.updateMarketingPrivacyAgree(marketingPrivacyAgree, consentAt);
        for (NotificationToggle toggle : List.of(NotificationToggle.FOLLOW_GROUP_BUY, NotificationToggle.FOLLOW_POST,
                NotificationToggle.GROUP_BUY_ENDING)) {
            if (user.updateNotificationToggle(toggle, marketingAgree, consentAt) && marketingAgree) {
                userConsentHistoryRepository.save(UserConsentHistory.builder()
                        .user(user)
                        .consentType(toggle.getConsentType())
                        .agreed(true)
                        .build());
            }
        }
        
        // 회원가입 완료: GUEST -> USER로 권한 변경
        user.setRoleType(RoleType.USER);
        
        user.setModifiedAt(LocalDateTime.now());
        userRepository.save(user);

        // 동의 시점에 시행 중인 약관 문서 id · 버전(통합 요청 C2) — 선택 2종은 미동의도 남긴다.
        Map<TermsType, Boolean> consents = new LinkedHashMap<>();
        consents.put(TermsType.TERMS_OF_SERVICE, registerRequest.isServiceAgree());
        consents.put(TermsType.PRIVACY_POLICY, registerRequest.isPrivacyAgree());
        consents.put(TermsType.ADVERTISING_CONSENT, marketingAgree);
        consents.put(TermsType.MARKETING_CONSENT, marketingPrivacyAgree);
        termsConsentRecorder.record(TermsTarget.USER, user.getId(), TermsConsentContext.USER_SIGNUP, null, consents,
                consentAt);

        // 5. 로그인 이력 저장 (회원가입 완료 후 첫 로그인으로 간주)
        String clientIp = ClientUtils.getRemoteIP(request);
        String userAgent = ClientUtils.getUserAgent(request);
        authService.saveLoginHistory(user.getId(), clientIp, userAgent);

        // 6. 토큰 발급 및 반환
        return withWebRefreshCookie(HttpStatus.CREATED, webRefreshTokenCookie.isWeb(registerRequest.getPlatform()),
                authService.generateTokens(username, user.getRoleType(), user.getId(), false));
    }

    @Override
    @PostMapping("/refresh")
    @Transactional
    public ResponseEntity<?> refreshToken(
            HttpServletRequest request,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest) {
        // 1. Refresh Token 확인 — 바디 우선(앱), 바디가 비면 웹 쿠키
        String bodyToken = refreshRequest != null ? refreshRequest.getRefreshToken() : null;
        boolean fromCookie = bodyToken == null || bodyToken.isEmpty();
        String refreshTokenStr = fromCookie ? webRefreshTokenCookie.read(request).orElse(null) : bodyToken;
        if (refreshTokenStr == null || refreshTokenStr.isEmpty()) {
            throw new BusinessException(ErrorCode.MISSING_REFRESH_TOKEN);
        }

        AuthToken authRefreshToken = tokenProvider.convertAuthToken(refreshTokenStr);

        // 2. Refresh Token 유효성 검사
        if (!authRefreshToken.validate()) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        // 3. Refresh Token 만료 여부 확인
        Claims refreshClaims = authRefreshToken.getTokenClaims();
        if (refreshClaims == null) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        Date expiration = refreshClaims.getExpiration();
        Date now = new Date();
        if (expiration.before(now)) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        }

        // 4. DB에서 Refresh Token으로 User ID 조회
        UserRefreshToken userRefreshToken = userRefreshTokenRepository.findByRefreshToken(refreshTokenStr);
        if (userRefreshToken == null) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        String username = userRefreshToken.getUserId();
        
        // 5. Users 조회하여 RoleType 가져오기
        Users user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        RoleType roleType = user.getRoleType();

        // 6. 새로운 Access Token 생성
        AuthToken newAccessToken = tokenProvider.createAuthToken(
                username,
                roleType.getCode(),
                user.getId(),
                new Date(now.getTime() + appProperties.getAuth().getTokenExpiry())
        );

        long validTime = expiration.getTime() - now.getTime();

        // 7. Refresh Token 갱신 로직 (만료 3일 전이면 갱신)
        if (validTime <= THREE_DAYS_MSEC) {
            long refreshTokenExpiry = appProperties.getAuth().getRefreshTokenExpiry();

            authRefreshToken = tokenProvider.createAuthToken(
                    username,
                    new Date(now.getTime() + refreshTokenExpiry)
            );

            // DB 업데이트
            userRefreshToken.setRefreshToken(authRefreshToken.getToken());
            userRefreshTokenRepository.save(userRefreshToken);
            
            // 갱신된 Refresh Token 문자열 사용
            refreshTokenStr = authRefreshToken.getToken();
        }

        // 8. 토큰 갱신 이력 저장 (옵션)
        String clientIp = ClientUtils.getRemoteIP(request);
        String userAgent = ClientUtils.getUserAgent(request);
        authService.saveLoginHistory(user.getId(), clientIp, userAgent);

        // 9. 응답 반환 (isNewMember 제외)
        long accessTokenExpiresInSeconds = appProperties.getAuth().getTokenExpiry() / 1000;
        long refreshTokenExpiresInSeconds = appProperties.getAuth().getRefreshTokenExpiry() / 1000;
        
        TokenResponse response = new TokenResponse();
        response.setTokenType("Bearer");
        response.setAccessToken(newAccessToken.getToken());
        response.setRefreshToken(refreshTokenStr);
        response.setAccessTokenExpiresIn(accessTokenExpiresInSeconds);
        response.setRefreshTokenExpiresIn(refreshTokenExpiresInSeconds);
        response.setRole(roleType.toString()); // 권한 정보 추가
        // isNewMember는 null로 유지하여 응답에서 제외

        // 쿠키로 들어온 웹 요청은 쿠키로 돌려준다(갱신됐으면 새 토큰, 아니면 같은 토큰으로 수명만 맞춘다)
        return withWebRefreshCookie(HttpStatus.OK, fromCookie, response);
    }
    
    @Override
    @PostMapping("/logout")
    public ResponseEntity<?> logout(
            HttpServletRequest request,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest
    ) {
        // 1. Authorization 헤더에서 Access Token 확인
        String accessToken = HeaderUtil.getAccessToken(request);
        if (accessToken == null || accessToken.isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        AuthToken authToken = tokenProvider.convertAuthToken(accessToken);
        
        // Access Token 유효성 검사
        if (!authToken.validate()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        // 2. Refresh Token 확인 — 바디 우선(앱), 바디가 비면 웹 쿠키
        String bodyToken = refreshRequest != null ? refreshRequest.getRefreshToken() : null;
        Optional<String> cookieToken = webRefreshTokenCookie.read(request);
        String refreshToken = (bodyToken != null && !bodyToken.isEmpty()) ? bodyToken : cookieToken.orElse(null);
        if (refreshToken == null || refreshToken.isEmpty()) {
            throw new BusinessException(ErrorCode.MISSING_REFRESH_TOKEN_LOGOUT);
        }

        // 3. DB에서 해당 Refresh Token 삭제
        userRefreshTokenRepository.deleteByRefreshToken(refreshToken);

        // 3-1. 이 기기를 푸시 발송 대상에서 뺀다 (fcmToken을 보낸 경우).
        //      다른 기기의 로그인은 건드리지 않는다 — 폰에서 로그아웃했다고 태블릿 알림까지 끊기면 안 된다.
        authService.removeDeviceToken(refreshRequest != null ? refreshRequest.getFcmToken() : null);

        // 4. SecurityContext 초기화
        SecurityContextHolder.clearContext();

        // 5. 성공 응답 반환 (웹 쿠키가 있었으면 지운다)
        return clearingWebRefreshCookie(request).body(Map.of("message", "로그아웃이 완료되었습니다."));
    }

    @Override
    @DeleteMapping("/withdraw")
    @Transactional
    public ResponseEntity<?> withdraw(HttpServletRequest request, @RequestBody @Valid WithdrawalRequest withdrawalRequest) {
        // 1. Authorization 헤더에서 Access Token 확인
        String accessToken = HeaderUtil.getAccessToken(request);
        if (accessToken == null || accessToken.isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        AuthToken authToken = tokenProvider.convertAuthToken(accessToken);
        
        // Access Token 유효성 검사
        if (!authToken.validate()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        // 2. 토큰에서 사용자명 추출
        Claims claims = authToken.getTokenClaims();
        if (claims == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        String username = claims.getSubject();

        // 3. 사용자 조회
        Users user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        // 4. 사용자 관련 리프레시 토큰 삭제
        UserRefreshToken userRefreshToken = userRefreshTokenRepository.findByUserId(username);
        if (userRefreshToken != null) {
            userRefreshTokenRepository.delete(userRefreshToken);
        }

        // 4. 회원 탈퇴 처리 (논리 삭제: 상태를 WITHDRAWN으로 변경)
        userService.withdrawUser(username, withdrawalRequest);

        // 4-1. 애플 로그인 회원이면 커밋 뒤 애플 토큰 철회(App Store 5.1.1(v)) — 실패해도 탈퇴는 되돌리지 않는다.
        if (user.getProviderType() == ProviderType.APPLE) {
            String appleCode = withdrawalRequest.getAppleAuthorizationCode();
            AfterCommit.run(() -> appleTokenRevoker.revoke(appleCode));
        }

        // 5. SecurityContext 초기화
        SecurityContextHolder.clearContext();

        // 6. 성공 응답 반환 (웹 쿠키가 있었으면 지운다)
        return clearingWebRefreshCookie(request).body(Map.of("message", "회원 탈퇴가 완료되었습니다."));
    }

    /** {@code platform=WEB} 이면 리프레시 토큰을 httpOnly 쿠키로 옮기고 바디에서는 뺀다. 앱은 그대로 바디로 받는다. */
    private ResponseEntity<TokenResponse> withWebRefreshCookie(HttpStatus status, boolean web, TokenResponse body) {
        if (!web || body.getRefreshToken() == null) {
            return ResponseEntity.status(status).body(body);
        }
        String cookie = webRefreshTokenCookie.issue(body.getRefreshToken());
        body.setRefreshToken(null);
        return ResponseEntity.status(status).header(HttpHeaders.SET_COOKIE, cookie).body(body);
    }

    private ResponseEntity.BodyBuilder clearingWebRefreshCookie(HttpServletRequest request) {
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok();
        if (webRefreshTokenCookie.read(request).isPresent()) {
            ok.header(HttpHeaders.SET_COOKIE, webRefreshTokenCookie.expire());
        }
        return ok;
    }
}
