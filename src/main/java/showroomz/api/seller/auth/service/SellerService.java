package showroomz.api.seller.auth.service;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import showroomz.api.app.auth.DTO.RefreshTokenRequest;
import showroomz.api.app.auth.DTO.TokenResponse;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.auth.token.AuthToken;
import showroomz.api.app.auth.token.AuthTokenProvider;
import showroomz.api.seller.auth.DTO.SellerDto;
import showroomz.api.seller.auth.DTO.SellerLoginRequest;
import showroomz.api.seller.auth.DTO.SellerSignUpRequest;
import showroomz.api.seller.auth.DTO.CreatorSignUpRequest;
import showroomz.api.seller.auth.DTO.SellerCompleteRegistrationRequest;
import showroomz.api.seller.auth.refreshToken.SellerRefreshToken;
import showroomz.api.seller.auth.refreshToken.SellerRefreshTokenRepository;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.admin.market.type.RejectionReasonType;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.api.seller.market.service.MarketService;
import showroomz.domain.bank.entity.Bank;
import showroomz.domain.bank.repository.BankRepository;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.seller.entity.SellerApplication;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;
import showroomz.domain.order.service.FreeShippingPolicy;
import showroomz.domain.terms.service.TermsConsentRecorder;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.global.config.properties.AppProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.domain.member.seller.service.RepresentativeBirthdates;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.PersonalDataCipher;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SellerService {

    private final SellerRepository adminRepository;
    private final MarketRepository marketRepository;
    private final MarketService marketService;
    private final SellerApplicationRepository sellerApplicationRepository;
    private final BankRepository bankRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthTokenProvider tokenProvider;
    private final AppProperties appProperties;
    private final SellerRefreshTokenRepository adminRefreshTokenRepository;
    private final TermsConsentRecorder termsConsentRecorder;
    private final PersonalDataCipher personalDataCipher;

    private final static long THREE_DAYS_MSEC = 259200000;
    private final static long REGISTER_TOKEN_EXPIRY_MSEC = 30 * 60 * 1000;

    @Transactional
    public Map<String, String> registerAdmin(SellerSignUpRequest request) {
        // 브랜드명 — 프로필과 같은 규칙(AK-53). 글자가 맞을 때만 중복을 본다.
        if (!showroomz.global.utils.BrandNamePolicy.isValidFormat(request.getMarketName())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, showroomz.global.utils.BrandNamePolicy.FORMAT_MESSAGE);
        }
        // 1. 비밀번호 일치 확인
        if (!request.getPassword().equals(request.getPasswordConfirm())) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }

        // 2. 이메일 중복 체크 및 반려 계정 재가입 처리 [수정됨]
        Optional<Seller> sellerOpt = adminRepository.findByEmail(request.getEmail());
        if (sellerOpt.isPresent()) {
            Seller existingSeller = sellerOpt.get();
            // 반려된 계정인 경우 재가입(정보 업데이트) 진행
            if (existingSeller.getStatus() == SellerStatus.REJECTED) {
                return reRegisterRejectedSeller(existingSeller, request);
            }
            // 그 외(승인, 대기)의 경우 중복 에러
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL_SIGNUP);
        }
        
        // 3. 마켓명 중복 체크
        if (marketRepository.existsByMarketName(request.getMarketName())) {
             throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME);
        }

        // 4. Seller 엔티티 생성
        LocalDateTime now = LocalDateTime.now();
        Seller admin = new Seller(
                request.getEmail(),
                passwordEncoder.encode(request.getPassword()),
                request.getSellerName(),
                request.getSellerContact(),
                now
        );

        mapBusinessAndTermsInfo(admin, request);

        Seller savedAdmin = adminRepository.save(admin);
        recordBrandConsents(savedAdmin, now);

        // 5. Market 엔티티 생성 및 URL 자동 할당
        marketService.createMarket(savedAdmin, request.getMarketName(), request.getCsNumber());

        // 6. 입점 신청서 적재
        createPendingApplication(savedAdmin, request.getMarketName(), request.getCsNumber());

        // 토큰을 발급하지 않고 승인 대기 메시지 리턴
        return Map.of("message", "회원가입 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.");
    }

    /**
     * 크리에이터(쇼룸) 회원가입
     */
    @Transactional
    public Map<String, String> registerCreator(CreatorSignUpRequest request) {
        // 1. 비밀번호 일치 확인
        if (!request.getPassword().equals(request.getPasswordConfirm())) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }

        // 2. 이메일 중복 체크 및 반려 계정 재가입 처리
        Optional<Seller> sellerOpt = adminRepository.findByEmail(request.getEmail());
        if (sellerOpt.isPresent()) {
            Seller existingSeller = sellerOpt.get();
            // 반려된 계정인 경우 재가입(정보 업데이트) 진행
            if (existingSeller.getStatus() == SellerStatus.REJECTED) {
                return reRegisterRejectedCreator(existingSeller, request);
            }
            // 그 외(승인, 대기)의 경우 중복 에러
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL_SIGNUP);
        }

        // 3. 마켓명 중복 체크
        if (marketRepository.existsByMarketName(request.getMarketName())) {
            throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME);
        }

        // 4. Seller 생성 (활동명 포함, 크리에이터 권한 부여)
        LocalDateTime now = LocalDateTime.now();
        Seller seller = new Seller(
                request.getEmail(),
                passwordEncoder.encode(request.getPassword()),
                request.getSellerName(),
                request.getSellerContact(),
                request.getActivityName(),
                now
        );
        seller.setRoleType(RoleType.CREATOR);
        Seller savedSeller = adminRepository.save(seller);

        // 5. Market 생성 (CS 번호는 개인 연락처 사용)
        Market market = new Market(savedSeller, request.getMarketName(), request.getSellerContact());

        // 6. SNS 링크 추가 (요청의 enum 직접 사용)
        market.addSnsLink(request.getSnsType(), request.getSnsUrl());

        marketRepository.save(market);

        return Map.of("message", "쇼룸 개설 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.");
    }

    /**
     * 반려된 판매자 재가입 처리 (정보 업데이트 및 상태 변경) [추가됨]
     */
    private Map<String, String> reRegisterRejectedSeller(Seller seller, SellerSignUpRequest request) {
        if (sellerApplicationRepository.existsBySeller_IdAndStatus(seller.getId(), SellerStatus.PENDING)) {
            throw new BusinessException(ErrorCode.DUPLICATE_APPLICATION);
        }

        // 기존 마켓 정보 조회
        Market market = marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        // 마켓명 변경 시 중복 체크 (기존 이름과 다를 경우에만)
        if (!market.getMarketName().equals(request.getMarketName()) && 
            marketRepository.existsByMarketName(request.getMarketName())) {
            throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME);
        }

        // Seller 정보 업데이트 (기존 REJECTED 신청서는 유지)
        seller.setPassword(passwordEncoder.encode(request.getPassword()));
        seller.setName(request.getSellerName());
        seller.setPhoneNumber(request.getSellerContact());
        seller.setStatus(SellerStatus.PENDING);
        seller.setRejectionReason(null);
        seller.setRejectionReasonDetail(null);
        seller.setProcessedAt(null);
        seller.setModifiedAt(LocalDateTime.now());

        mapBusinessAndTermsInfo(seller, request);
        recordBrandConsents(seller, seller.getModifiedAt());

        // Market 정보 업데이트
        market.setMarketName(request.getMarketName());
        market.setCsNumber(request.getCsNumber());

        // 새 입점 신청서 생성
        createPendingApplication(seller, request.getMarketName(), request.getCsNumber());

        return Map.of("message", "재가입 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.");
    }

    /** 브랜드 가입 동의 — 시행 중인 문서 id · 버전을 남긴다(통합 요청 C2). 운영정책도 필수 동의로 기록한다(2026-12-01 결정). */
    private void recordBrandConsents(Seller seller, LocalDateTime at) {
        Map<TermsType, Boolean> consents = new LinkedHashMap<>();
        consents.put(TermsType.TERMS_OF_SERVICE, seller.getAgreeTermsOfService());
        consents.put(TermsType.OPERATION_POLICY, seller.getAgreeOperationPolicy());
        consents.put(TermsType.PRIVACY_POLICY, seller.getAgreePrivacyPolicy());
        termsConsentRecorder.record(TermsTarget.BRAND, seller.getId(), TermsConsentContext.BRAND_SIGNUP, null, consents, at);
    }

    private void createPendingApplication(Seller seller, String marketName, String csNumber) {
        sellerApplicationRepository.save(SellerApplication.createFrom(seller, marketName, csNumber));
    }

    private void mapBusinessAndTermsInfo(Seller seller, SellerSignUpRequest request) {
        seller.setBusinessType(request.getBusinessType());
        seller.setRepresentativeName(request.getRepresentativeName());
        seller.setRepresentativeContact(request.getRepresentativeContact());
        seller.setCompanyName(request.getCompanyName());
        seller.setBusinessRegistrationNumber(request.getBusinessRegistrationNumber());
        seller.setBusinessCondition(request.getBusinessCondition());
        seller.setBusinessAddress(request.getBusinessAddress());
        seller.setDetailAddress(request.getDetailAddress());
        seller.setTaxEmail(request.getTaxEmail());
        seller.setBusinessLicenseImageUrl(request.getBusinessLicenseImageUrl());

        if ("간이과세자".equals(request.getBusinessType())) {
            seller.setMailOrderRegImageUrl(null);
            seller.setMailOrderRegNumber(null);
        } else {
            seller.setMailOrderRegImageUrl(request.getMailOrderRegImageUrl());
            String formattedRegNum = String.format(
                    "제 %s - %s - %s 호",
                    request.getMailOrderRegNumberYear(),
                    request.getMailOrderRegNumberRegion(),
                    request.getMailOrderRegNumberSeq()
            );
            seller.setMailOrderRegNumber(formattedRegNum);
        }

        Bank bank = bankRepository.findById(request.getBankCode())
                .orElseThrow(() -> new BusinessException(ErrorCode.BANK_NOT_FOUND));

        seller.setBankName(bank.getName());
        seller.setAccountHolder(request.getAccountHolder());
        seller.setAccountNumber(request.getAccountNumber());
        seller.setBankbookImageUrl(request.getBankbookImageUrl());

        seller.setAgreePrivacyPolicy(request.getAgreePrivacyPolicy());
        seller.setAgreeTermsOfService(request.getAgreeTermsOfService());
        seller.setAgreeOperationPolicy(request.getAgreeOperationPolicy());
    }

    /**
     * 반려된 크리에이터(쇼룸) 재가입 처리 (정보 업데이트 및 상태 변경)
     */
    private Map<String, String> reRegisterRejectedCreator(Seller seller, CreatorSignUpRequest request) {
        // 기존 마켓 정보 조회
        Market market = marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        // 마켓명 변경 시 중복 체크 (기존 이름과 다를 경우에만)
        if (!market.getMarketName().equals(request.getMarketName())
                && marketRepository.existsByMarketName(request.getMarketName())) {
            throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME);
        }

        // Seller 정보 업데이트 (활동명 포함, 크리에이터 권한 복구)
        seller.setPassword(passwordEncoder.encode(request.getPassword()));
        seller.setName(request.getSellerName());
        seller.setPhoneNumber(request.getSellerContact());
        seller.setActivityName(request.getActivityName());
        seller.setRoleType(RoleType.CREATOR);
        seller.setStatus(SellerStatus.PENDING); // 상태를 다시 PENDING으로 변경
        seller.setRejectionReason(null); // 반려 사유 초기화
        seller.setModifiedAt(LocalDateTime.now());

        // Market 정보 및 SNS 정보 업데이트
        market.setMarketName(request.getMarketName());
        market.setCsNumber(request.getSellerContact());
        market.clearSnsLinks();
        market.addSnsLink(request.getSnsType(), request.getSnsUrl());

        // Dirty Checking으로 트랜잭션 종료 시 자동 Update 쿼리 실행

        return Map.of("message", "쇼룸 재가입 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.");
    }

    // 읽기 전용 트랜잭션으로 설정하여 성능 최적화
    @Transactional(readOnly = true)
    public SellerDto.CheckEmailResponse checkEmailDuplicate(String email) {
        // REJECTED 상태가 아닌 이메일만 체크 (반려된 계정의 이메일은 재사용 가능)
        if (adminRepository.existsByEmailAndStatusNotRejected(email, SellerStatus.REJECTED)) {
            return new SellerDto.CheckEmailResponse(false, "DUPLICATE", "이미 사용 중인 이메일입니다.");
        }
        return new SellerDto.CheckEmailResponse(true, "AVAILABLE", "사용 가능한 이메일입니다.");
    }

    /**
     * 사업자등록번호 중복 확인 (승인·심사대기만 대상, 반려·탈퇴 제외)
     */
    @Transactional(readOnly = true)
    public SellerDto.CheckBusinessRegistrationNumberResponse checkBusinessRegistrationNumber(
            String businessRegistrationNumber) {
        if (adminRepository.existsByBusinessRegistrationNumberAndStatusNotRejected(
                businessRegistrationNumber, SellerStatus.REJECTED)) {
            return new SellerDto.CheckBusinessRegistrationNumberResponse(
                    false, "DUPLICATE", "이미 사용 중인 사업자등록번호입니다.");
        }
        return new SellerDto.CheckBusinessRegistrationNumberResponse(
                true, "AVAILABLE", "사용 가능한 사업자등록번호입니다.");
    }

    /**
     * [판매자용] 로그인
     * - 미가입·탈퇴·심사대기·반려: 등록되지 않은 이메일
     * - 승인 계정 + 비밀번호 불일치: 비밀번호가 일치하지 않습니다
     */
    @Transactional
    public TokenResponse loginSeller(SellerLoginRequest request) {
        Seller seller = adminRepository.findByEmail(request.getEmail()).orElse(null);

        // 미가입·탈퇴(삭제)·심사대기·반려 계정은 동일 메시지
        if (seller == null || seller.getStatus() != SellerStatus.APPROVED) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_REGISTERED);
        }

        // RoleType 확인 (관리자가 판매자 페이지로 로그인하는 것 방지)
        // TODO: 프론트엔드에서 관리자 로그인을 /v1/admin/auth/login으로 변경하면 주석 해제
        // if (seller.getRoleType() != RoleType.SELLER) {
        //     throw new BusinessException(ErrorCode.EMAIL_NOT_REGISTERED);
        // }

        if (!passwordEncoder.matches(request.getPassword(), seller.getPassword())) {
            throw new BusinessException(ErrorCode.LOGIN_PASSWORD_MISMATCH);
        }

        seller.setLastLoginAt(LocalDateTime.now());

        if (Boolean.TRUE.equals(seller.getIsNewMember())) {
            return createRegisterTokenResponse(seller);
        }

        return issueTokenResponse(seller);
    }

    /**
     * [판매자용] 승인 후 필수 정보(배송 설정) 입력 완료
     */
    @Transactional
    public TokenResponse completeRegistration(String registerTokenStr, SellerCompleteRegistrationRequest request) {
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

        String email = claims.getSubject();
        Seller seller = adminRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (seller.getRoleType() != RoleType.SELLER) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        validateSellerStatus(seller);

        if (!Boolean.TRUE.equals(seller.getIsNewMember())) {
            throw new BusinessException(ErrorCode.ALREADY_REGISTERED);
        }

        Market market = marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));

        if (request.getMarketName() != null) {
            // 브랜드 프로필(1226 AK-20) — 프로필 칸이 없는 예전 화면은 브랜드명을 보내지 않는다. 그때는 가입 때 값을 그대로 둔다.
            showroomz.api.seller.basicinfo.service.BrandProfileWriter.apply(market, marketRepository, request.getMarketName(),
                    request.getMarketImageUrl(), request.getMarketDescription(), request.getBrandSiteUrl());
        }
        market.setShippingRecipientName(request.getRecipientName());
        market.setShippingContact(request.getContact());
        market.setShippingAddress(request.getAddress());
        market.setShippingDetailAddress(request.getDetailAddress());
        market.setDefaultDeliveryFee(request.getDefaultDeliveryFee());
        // 비우거나 0 이면 무료배송 없음(null) — 기본정보 관리와 같은 규칙(55 계획서 P3 · 시안 06).
        market.setFreeShippingThreshold(FreeShippingPolicy.effective(request.getFreeShippingThreshold()));
        market.setJejuSurcharge(request.getJejuSurcharge() != null ? request.getJejuSurcharge() : 0);
        market.setRemoteAreaSurcharge(
                request.getRemoteAreaSurcharge() != null ? request.getRemoteAreaSurcharge() : 0
        );
        // 발송 기한 N(공구 마감 후 N영업일) — 필수(§6-6 · 06 설계서 2-2).
        market.setShippingLeadDays(request.getShippingLeadDays());
        // 대표자 생년월일 — 온보딩 필수(12-03new 수정요청 I-6 · 파트너센터 약관 제9조①). 기본정보 직접 수정과 같은 규칙 · 암호화 저장.
        String birthdate = RepresentativeBirthdates.normalize(request.getRepresentativeBirthdate(), KstDates.today());
        if (birthdate == null) {
            throw new BusinessException(ErrorCode.INVALID_BIRTHDAY_FORMAT);
        }
        seller.updateRepresentativeBirthdateEnc(personalDataCipher.encrypt(birthdate));

        seller.setIsNewMember(false);
        seller.setModifiedAt(LocalDateTime.now());

        return issueTokenResponse(seller);
    }

    private TokenResponse createRegisterTokenResponse(Seller seller) {
        Date now = new Date();
        AuthToken registerToken = tokenProvider.createAuthToken(
                seller.getEmail(),
                new Date(now.getTime() + REGISTER_TOKEN_EXPIRY_MSEC)
        );
        TokenResponse response = new TokenResponse(registerToken.getToken(), seller.getRoleType().toString());
        // 온보딩 「브랜드 프로필」의 첫 값(1226 AK-20) — registerToken 으로는 기본정보를 읽을 수 없어 여기서 함께 준다.
        marketRepository.findBySeller(seller).ifPresent(market -> response.setBrandName(market.getMarketName()));
        return response;
    }

    /**
     * [관리자용] 로그인
     */
    @Transactional
    public TokenResponse loginAdmin(SellerLoginRequest request) {
        Seller admin = adminRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        // 1. RoleType 확인 (판매자가 관리자 페이지로 로그인하는 것 방지)
        if (admin.getRoleType() != RoleType.ADMIN) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        // 2. 비밀번호 검증
        if (!passwordEncoder.matches(request.getPassword(), admin.getPassword())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        // 3. 관리자도 활성 상태 체크가 필요하다면 추가 (현재는 별도 승인 로직 없으므로 패스하거나 PENDING 체크)
        // DB에 직접 넣을 때 STATUS='APPROVED'로 넣는다고 가정.
        if (admin.getStatus() == SellerStatus.PENDING) {
             throw new BusinessException(ErrorCode.ACCOUNT_NOT_APPROVED);
        }

        admin.setLastLoginAt(LocalDateTime.now());

        return issueTokenResponse(admin);
    }

    // 상태 검증 로직 분리
    private void validateSellerStatus(Seller seller) {
        if (seller.getStatus() == SellerStatus.PENDING) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_APPROVED);
        }
        if (seller.getStatus() == SellerStatus.REJECTED) {
            String reasonText = formatRejectionReasonForUser(
                    seller.getRejectionReason(), seller.getRejectionReasonDetail());
            if (reasonText != null && !reasonText.isBlank()) {
                throw new BusinessException(ErrorCode.ACCOUNT_REJECTED_WITH_REASON, reasonText);
            }
            throw new BusinessException(ErrorCode.ACCOUNT_REJECTED);
        }
    }

    private String formatRejectionReasonForUser(String rejectionReasonCode, String rejectionReasonDetail) {
        StringBuilder sb = new StringBuilder();
        if (rejectionReasonCode != null && !rejectionReasonCode.isBlank()) {
            String typeText = rejectionReasonCode;
            try {
                typeText = RejectionReasonType.valueOf(rejectionReasonCode).getDescription();
            } catch (IllegalArgumentException ignored) {
                // enum 이름이 아닌 기존 저장 문자열(설명 등)은 그대로 표시
            }
            sb.append(typeText);
        }
        if (rejectionReasonDetail != null && !rejectionReasonDetail.isBlank()) {
            if (sb.length() > 0) {
                sb.append(" - ");
            }
            sb.append(rejectionReasonDetail);
        }
        return sb.toString();
    }

    @Transactional
    public TokenResponse refreshToken(RefreshTokenRequest request) {
        // 1. Refresh Token 값 확인
        String refreshTokenStr = request.getRefreshToken();
        if (refreshTokenStr == null || refreshTokenStr.isEmpty()) {
            throw new BusinessException(ErrorCode.MISSING_REFRESH_TOKEN);
        }

        AuthToken authRefreshToken = tokenProvider.convertAuthToken(refreshTokenStr);

        // 2. Refresh Token 유효성 검사
        if (!authRefreshToken.validate()) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        // 3. 만료 여부 확인
        Claims claims = authRefreshToken.getTokenClaims();
        if (claims == null) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }
        
        Date expiration = claims.getExpiration();
        Date now = new Date();
        if (expiration.before(now)) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        }

        // 4. DB에서 Admin Email로 토큰 조회 및 일치 여부 확인
        String email = claims.getSubject();
        SellerRefreshToken adminRefreshToken = adminRefreshTokenRepository.findByAdminEmail(email);
        
        if (adminRefreshToken == null || !adminRefreshToken.getRefreshToken().equals(refreshTokenStr)) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        // 5. Admin 정보 조회
        Seller admin = adminRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (Boolean.TRUE.equals(admin.getIsNewMember())) {
            throw new BusinessException(ErrorCode.REGISTER_EXPIRED);
        }

        // 6. 새로운 Access Token 생성 (공통 메서드 사용)
        AuthToken newAccessToken = createAccessToken(admin, now);
        long accessTokenExpiry = appProperties.getAuth().getTokenExpiry();

        // 7. Refresh Token 갱신 로직 (만료 3일 전이면 갱신)
        long validTime = expiration.getTime() - now.getTime();
        if (validTime <= THREE_DAYS_MSEC) {
            long refreshTokenExpiry = appProperties.getAuth().getRefreshTokenExpiry();
            authRefreshToken = tokenProvider.createAuthToken(
                    admin.getEmail(),
                    new Date(now.getTime() + refreshTokenExpiry)
            );

            // DB 업데이트
            adminRefreshToken.setRefreshToken(authRefreshToken.getToken());
            adminRefreshTokenRepository.save(adminRefreshToken);
            
            refreshTokenStr = authRefreshToken.getToken();
        }

        long accessTokenExpiresInSeconds = accessTokenExpiry / 1000;
        long refreshTokenExpiresInSeconds = appProperties.getAuth().getRefreshTokenExpiry() / 1000;

        return new TokenResponse(
                newAccessToken.getToken(),
                refreshTokenStr,
                accessTokenExpiresInSeconds,
                refreshTokenExpiresInSeconds,
                false,
                admin.getRoleType().toString()
        );
    }

    @Transactional
    public void logout(String accessTokenStr, String refreshTokenStr) {
        // 1. Access Token 유효성 검사
        if (accessTokenStr == null || accessTokenStr.isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        AuthToken accessToken = tokenProvider.convertAuthToken(accessTokenStr);
        if (!accessToken.validate()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        // 2. 토큰에서 이메일 추출
        Claims claims = accessToken.getTokenClaims();
        if (claims == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        String email = claims.getSubject();

        // 3. DB에서 Refresh Token 삭제
        // Admin은 Email 당 하나의 Refresh Token만 유지하므로 Email로 찾아서 삭제
        SellerRefreshToken adminRefreshToken = adminRefreshTokenRepository.findByAdminEmail(email);
        if (adminRefreshToken != null) {
            adminRefreshTokenRepository.delete(adminRefreshToken);
        }
    }

    @Transactional
    public void withdraw(String accessTokenStr) {
        // 1. Access Token 유효성 검사
        if (accessTokenStr == null || accessTokenStr.isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        AuthToken accessToken = tokenProvider.convertAuthToken(accessTokenStr);
        if (!accessToken.validate()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        // 2. 토큰에서 이메일 추출
        Claims claims = accessToken.getTokenClaims();
        if (claims == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        String email = claims.getSubject();

        // 3. 관리자 정보 조회
        Seller user = adminRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        // 브랜드는 셀프 즉시 탈퇴가 없다 — 신청 → 운영자 승인(§51-5 · 52 설계서 0-5). 하드 삭제하면 배송할 주문 · 정산할 금액이 주인 없이 남는다.
        if (user.getRoleType() == RoleType.SELLER) {
            throw new BusinessException(ErrorCode.BRAND_WITHDRAWAL_REQUIRES_REQUEST);
        }

        // 4. Refresh Token 삭제
        SellerRefreshToken adminRefreshToken = adminRefreshTokenRepository.findByAdminEmail(email);
        if (adminRefreshToken != null) {
            adminRefreshTokenRepository.delete(adminRefreshToken);
        }

        // 5. 판매자 또는 크리에이터인 경우에만 마켓 삭제
        if (user.getRoleType() == RoleType.SELLER || user.getRoleType() == RoleType.CREATOR) {
            marketRepository.findBySeller(user).ifPresent(marketRepository::delete);
        }

        // 6. Admin 삭제
        adminRepository.delete(user);
    }

    /**
     * 공통 메서드: Access Token 생성
     */
    private AuthToken createAccessToken(Seller admin, Date now) {
        long accessTokenExpiry = appProperties.getAuth().getTokenExpiry();
        
        // [수정] DB에 저장된 RoleType을 그대로 사용
        // (로그인 시점에서 loginSeller/loginAdmin 분리하여 검증하므로 안전)
        String roleCode = admin.getRoleType().getCode();
        
        return tokenProvider.createAuthToken(
                admin.getEmail(),
                roleCode,
                admin.getId(),
                new Date(now.getTime() + accessTokenExpiry)
        );
    }

    /**
     * 공통 메서드: 토큰 발급 및 저장 (로그인, 회원가입용)
     */
    private TokenResponse issueTokenResponse(Seller admin) {
        Date now = new Date();

        // 1. Access Token 생성
        AuthToken accessToken = createAccessToken(admin, now);
        long accessTokenExpiry = appProperties.getAuth().getTokenExpiry();

        // 2. Refresh Token 생성
        long refreshTokenExpiry = appProperties.getAuth().getRefreshTokenExpiry();
        AuthToken refreshToken = tokenProvider.createAuthToken(
                admin.getEmail(),
                new Date(now.getTime() + refreshTokenExpiry)
        );

        // 3. Refresh Token DB 저장 (없으면 생성, 있으면 업데이트)
        SellerRefreshToken adminRefreshToken = adminRefreshTokenRepository.findByAdminEmail(admin.getEmail());
        if (adminRefreshToken == null) {
            adminRefreshToken = new SellerRefreshToken(admin.getEmail(), refreshToken.getToken());
            adminRefreshTokenRepository.saveAndFlush(adminRefreshToken);
        } else {
            adminRefreshToken.setRefreshToken(refreshToken.getToken());
            adminRefreshTokenRepository.saveAndFlush(adminRefreshToken);
        }

        // 4. 응답 생성 (마지막 인자에 role 추가)
        long accessTokenExpiresInSeconds = accessTokenExpiry / 1000;
        long refreshTokenExpiresInSeconds = refreshTokenExpiry / 1000;

        return new TokenResponse(
                accessToken.getToken(),
                refreshToken.getToken(),
                accessTokenExpiresInSeconds,
                refreshTokenExpiresInSeconds,
                false,
                admin.getRoleType().toString()
        );
    }

    /**
     * 관리자 승인 처리 메서드 (SuperAdminController에서 사용)
     */
}