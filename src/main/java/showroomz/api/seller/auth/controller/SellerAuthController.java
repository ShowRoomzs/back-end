package showroomz.api.seller.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import showroomz.api.app.auth.DTO.RefreshTokenRequest;
import showroomz.api.app.auth.DTO.TokenResponse;
import showroomz.api.seller.auth.DTO.SellerDto;
import showroomz.api.seller.auth.DTO.SellerPasswordConfirmDto;
import showroomz.api.seller.auth.DTO.SellerLoginRequest;
import showroomz.api.seller.auth.DTO.SellerSignUpRequest;
import showroomz.api.seller.auth.DTO.SellerCompleteRegistrationRequest;
import showroomz.api.seller.auth.docs.SellerAuthControllerDocs;
import showroomz.api.seller.auth.service.SellerService;
import showroomz.global.utils.HeaderUtil;

import java.util.Map;

@RestController
@RequestMapping("/v1/seller/auth")
@RequiredArgsConstructor
public class SellerAuthController implements SellerAuthControllerDocs {

    private final SellerService sellerService;
    private final showroomz.api.seller.auth.service.SellerPasswordConfirmService passwordConfirmService;

    @Override
    @PostMapping("/signup")
    public ResponseEntity<?> registerAdmin(@Valid @RequestBody SellerSignUpRequest request) {
        return ResponseEntity.status(201).body(sellerService.registerAdmin(request));
    }

    @Override
    @GetMapping("/check-email")
    public ResponseEntity<SellerDto.CheckEmailResponse> checkEmail(@RequestParam("email") String email) {
        return ResponseEntity.ok(sellerService.checkEmailDuplicate(email));
    }

    @Override
    @GetMapping("/check-business-registration-number")
    public ResponseEntity<SellerDto.CheckBusinessRegistrationNumberResponse> checkBusinessRegistrationNumber(
            @RequestParam("businessRegistrationNumber") String businessRegistrationNumber) {
        return ResponseEntity.ok(sellerService.checkBusinessRegistrationNumber(businessRegistrationNumber));
    }

    @Override
    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody SellerLoginRequest request) {
        TokenResponse tokenResponse = sellerService.loginSeller(request);
        return ResponseEntity.ok(tokenResponse);
    }

    @Override
    @PostMapping("/complete-registration")
    public ResponseEntity<TokenResponse> completeRegistration(
            HttpServletRequest request,
            @Valid @RequestBody SellerCompleteRegistrationRequest registrationRequest) {
        String registerToken = HeaderUtil.getAccessToken(request);
        TokenResponse tokenResponse = sellerService.completeRegistration(registerToken, registrationRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(tokenResponse);
    }

    @Override
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refreshToken(@RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(sellerService.refreshToken(request));
    }

    @Override
    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request, @RequestBody RefreshTokenRequest refreshTokenRequest) {
        String accessToken = HeaderUtil.getAccessToken(request);
        
        // 서비스 로그아웃 로직 수행
        sellerService.logout(accessToken, refreshTokenRequest.getRefreshToken());
        
        // SecurityContext 초기화
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(Map.of("message", "로그아웃이 완료되었습니다."));
    }

    @Override
    @DeleteMapping("/withdraw")
    public ResponseEntity<?> withdraw(HttpServletRequest request) {
        // 1. Authorization 헤더에서 Access Token 추출
        String accessToken = HeaderUtil.getAccessToken(request);
        
        // 2. 서비스 탈퇴 로직 수행
        sellerService.withdraw(accessToken);
        
        // 3. SecurityContext 초기화 (로그인 상태 해제)
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(Map.of("message", "판매자 회원 탈퇴가 완료되었습니다."));
    }

    @Override
    @PostMapping("/password-confirm")
    public ResponseEntity<SellerPasswordConfirmDto.Response> confirmPassword(
            @Valid @RequestBody SellerPasswordConfirmDto.Request request) {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (!(principal instanceof showroomz.api.app.auth.entity.UserPrincipal userPrincipal)) {
            throw new showroomz.global.error.exception.BusinessException(
                    showroomz.global.error.exception.ErrorCode.INVALID_AUTH_INFO);
        }
        return ResponseEntity.ok(passwordConfirmService.confirm(userPrincipal.getUsername(), request.password()));
    }
}