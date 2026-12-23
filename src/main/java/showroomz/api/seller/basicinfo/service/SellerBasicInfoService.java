package showroomz.api.seller.basicinfo.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.refreshToken.SellerRefreshToken;
import showroomz.api.seller.auth.refreshToken.SellerRefreshTokenRepository;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.api.seller.basicinfo.dto.SellerBasicInfoDto;
import showroomz.api.seller.changerequest.service.BrandChangeRequestService;
import showroomz.domain.changerequest.service.ChangeRequestFieldResolver;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.brand.entity.MarketShipLeadHistory;
import showroomz.domain.member.brand.repository.MarketShipLeadHistoryRepository;
import showroomz.domain.member.brand.service.BrandSanctionReader;
import showroomz.domain.member.brand.service.BrandWithdrawalGuard;
import showroomz.domain.member.brand.type.BrandBlockedAction;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.seller.service.RepresentativeBirthdates;
import showroomz.domain.order.service.FreeShippingPolicy;
import showroomz.domain.order.service.ShipDuePolicy;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.PersonalDataCipher;
import showroomz.global.service.MailService;
import showroomz.global.utils.SettlementAccountMasker;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.BrandNamePolicy;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerBasicInfoService {

    private static final DateTimeFormatter NEXT_CHANGEABLE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    /** 계정 탭 잠금 사유 — 탈퇴 신청 심사 중(51 설계서 3절 · 시안 4-I 「탈퇴 검토 중에는 변경할 수 없습니다」). */
    static final String IDENTITY_LOCK_WITHDRAWAL_PENDING = "WITHDRAWAL_PENDING";

    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final BrandChangeRequestService brandChangeRequestService;
    private final MailService mailService;
    private final PasswordEncoder passwordEncoder;
    private final SellerRefreshTokenRepository sellerRefreshTokenRepository;
    private final MarketShipLeadHistoryRepository shipLeadHistoryRepository;
    private final BrandSanctionReader brandSanctionReader;
    private final SellerWithdrawalService withdrawalService;
    private final BrandWithdrawalGuard withdrawalGuard;
    private final PersonalDataCipher personalDataCipher;
    private final showroomz.domain.order.service.ClaimFeePolicy claimFeePolicy;

    public SellerBasicInfoDto.BusinessInfoResponse getBusinessInfo(String sellerEmail) {
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();

        return SellerBasicInfoDto.BusinessInfoResponse.builder()
                .brandName(market.getMarketName())
                .brandStatus(market.getStatus())
                .sanction(brandSanctionReader.openSanction(market.getId())
                        .map(s -> SellerBasicInfoDto.SanctionInfo.builder()
                                .reason(s.getReason().name())
                                .reasonLabel(s.getReason().getLabel())
                                .suspendedAt(s.getSuspendedAt())
                                .payoutHeld(s.isPayoutHeld())
                                .build())
                        .orElse(null))
                .businessType(seller.getBusinessType())
                .marketName(market.getMarketName())
                .representativeName(seller.getRepresentativeName())
                .companyName(seller.getCompanyName())
                .businessRegistrationNumber(seller.getBusinessRegistrationNumber())
                .businessCondition(seller.getBusinessCondition())
                .businessAddress(ChangeRequestFieldResolver.combineAddress(seller.getBusinessAddress(), seller.getDetailAddress()))
                .mailOrderRegNumber(seller.getMailOrderRegNumber())
                .taxEmail(seller.getTaxEmail())
                .brandSiteUrl(market.getBrandSiteUrl())
                .representativeBirthdateRegistered(seller.getRepresentativeBirthdateEnc() != null)
                .representativeBirthdate(seller.getRepresentativeBirthdateEnc() == null ? null
                        : RepresentativeBirthdates.display(personalDataCipher.decrypt(seller.getRepresentativeBirthdateEnc())))
                .reviewDocuments(buildReviewDocuments(seller))
                .changeRequest(brandChangeRequestService.getBanner(sellerEmail, ChangeRequestType.BUSINESS_INFO))
                .build();
    }

    @Transactional
    public void updateBusinessInfo(String sellerEmail, SellerBasicInfoDto.UpdateBusinessInfoRequest request) {
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();
        seller.setTaxEmail(request.getTaxEmail());
        // 브랜드 사이트 링크는 화면에서 브랜드 프로필 카드로 옮겼다(Y-15). 이 탭이 더는 보내지 않으므로 null 은 「그대로」,
        // 빈 문자열만 「지움」으로 읽는다 — 예전처럼 null 을 지움으로 읽으면 사업자 정보를 저장할 때마다 링크가 사라진다.
        if (request.getBrandSiteUrl() != null) {
            market.setBrandSiteUrl(normalizeBlank(request.getBrandSiteUrl()));
        }
        String birthdate = RepresentativeBirthdates.normalize(request.getRepresentativeBirthdate(), KstDates.today());
        if (birthdate != null && seller.getRepresentativeBirthdateEnc() != null) {
            // 등록된 값은 변경 요청으로만 바꾼다(1220 V-1 · V-4) — 같은 값이면 그대로 둔다. 비어 있던 브랜드의 첫 입력만 여기서 받는다.
            if (!birthdate.equals(personalDataCipher.decrypt(seller.getRepresentativeBirthdateEnc()))) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "대표자 생년월일은 사업자 정보 변경 요청으로 바꿀 수 있습니다.");
            }
        } else if (birthdate != null) {
            // PG 지급대행 서브몰 필수값(60 이니시스 전환 계획서 D-4) — 계좌 · 주민번호와 같이 암호화해 둔다. 「정산 정보 미입력」 보류는
            // 지급 배치 앞단이 서브몰을 다시 등록하며 푼다.
            seller.updateRepresentativeBirthdateEnc(personalDataCipher.encrypt(birthdate));
        }
    }

    /** 브랜드 프로필(Y-15 · ui-partner-06 4-A) — 이미지 · 브랜드명 · 소개 · 사이트 링크. */
    public SellerBasicInfoDto.BrandProfileResponse getBrandProfile(String sellerEmail) {
        return toBrandProfile(getMyMarket(sellerEmail));
    }

    /**
     * 브랜드 프로필 저장(Y-15 · 4-P1) — 운영팀 검토 없이 바로 반영한다. 카드 전체를 받아 덮어쓴다(빈 값 = 지움).
     * 브랜드명은 사업자 정보 변경 요청 항목에서 빠졌다(계약서 · 세금계산서에는 사업자등록증 상호가 들어가므로 영향 없음).
     * 이미지 형식 · 용량 · 크기는 업로드 API가 막는다.
     */
    @Transactional
    public SellerBasicInfoDto.BrandProfileResponse updateBrandProfile(String sellerEmail,
                                                                      SellerBasicInfoDto.UpdateBrandProfileRequest request) {
        Market market = getMyMarket(sellerEmail);
        String name = request.getMarketName() == null ? null : request.getMarketName().strip();
        if (!BrandNamePolicy.isValidFormat(name)) {
            throw new BusinessException(ErrorCode.INVALID_BRAND_NAME_FORMAT);
        }
        if (!name.equals(market.getMarketName())) {
            if (marketRepository.existsByMarketNameAndIdNot(name, market.getId())) {
                throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME, BrandNamePolicy.DUPLICATE_MESSAGE);
            }
            market.setMarketName(name);
        }
        market.setMarketImageUrl(normalizeBlank(request.getMarketImageUrl()));
        market.setMarketDescription(normalizeBlank(request.getMarketDescription()));
        market.setBrandSiteUrl(normalizeBlank(request.getBrandSiteUrl()));
        return toBrandProfile(market);
    }

    /** 브랜드명 중복 확인(4-P3) — 내 브랜드의 지금 이름은 쓸 수 있다(바꾸지 않고 저장하는 경우). */
    public SellerBasicInfoDto.BrandNameCheckResponse checkBrandName(String sellerEmail, String marketName) {
        Market market = getMyMarket(sellerEmail);
        String candidate = marketName == null ? null : marketName.strip();
        if (!BrandNamePolicy.isValidFormat(candidate)) {
            return new SellerBasicInfoDto.BrandNameCheckResponse(false, "INVALID_FORMAT", BrandNamePolicy.FORMAT_MESSAGE);
        }
        if (marketRepository.existsByMarketNameAndIdNot(candidate, market.getId())) {
            return new SellerBasicInfoDto.BrandNameCheckResponse(false, "DUPLICATE", BrandNamePolicy.DUPLICATE_MESSAGE);
        }
        return new SellerBasicInfoDto.BrandNameCheckResponse(true, "AVAILABLE", "쓸 수 있는 브랜드명이에요.");
    }

    private static SellerBasicInfoDto.BrandProfileResponse toBrandProfile(Market market) {
        return SellerBasicInfoDto.BrandProfileResponse.builder()
                .marketImageUrl(market.getMarketImageUrl())
                .marketName(market.getMarketName())
                .marketDescription(market.getMarketDescription())
                .brandSiteUrl(market.getBrandSiteUrl())
                .build();
    }

    /** §A-0 — 빈 값은 빈 문자열이 아니라 null로 저장한다(미입력 시 소비자 앱 버튼 비노출 판정과 일치). */
    private String normalizeBlank(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    public SellerBasicInfoDto.SettlementInfoResponse getSettlementInfo(String sellerEmail) {
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();

        return SellerBasicInfoDto.SettlementInfoResponse.builder()
                .bankName(seller.getBankName())
                .maskedAccountNumber(SettlementAccountMasker.mask(seller.getAccountNumber()))
                .accountHolder(seller.getAccountHolder())
                .changeRequest(brandChangeRequestService.getBanner(sellerEmail, ChangeRequestType.SETTLEMENT_ACCOUNT))
                .build();
    }

    public SellerBasicInfoDto.ManagerInfoResponse getManagerInfo(String sellerEmail) {
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();

        return SellerBasicInfoDto.ManagerInfoResponse.builder()
                .managerName(seller.getName())
                .managerContact(seller.getPhoneNumber())
                .csNumber(market.getCsNumber())
                .returnAddress(SellerBasicInfoDto.ReturnAddress.builder()
                        .recipientName(market.getShippingRecipientName())
                        .recipientContact(market.getShippingContact())
                        .address(market.getShippingAddress())
                        .detailAddress(market.getShippingDetailAddress())
                        .build())
                .build();
    }

    @Transactional
    public void updateManagerInfo(String sellerEmail, SellerBasicInfoDto.UpdateManagerInfoRequest request) {
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();

        seller.setName(request.getManagerName());
        seller.setPhoneNumber(request.getManagerContact());
        market.setCsNumber(request.getCsNumber());
        market.setShippingRecipientName(request.getRecipientName());
        market.setShippingContact(request.getRecipientContact());
        market.setShippingAddress(request.getAddress());
        market.setShippingDetailAddress(request.getDetailAddress());
    }

    /** 배송·반품 정책(1009 기획 수정본 1-4 · ui-partner-06 rev.3) — 발송 기한 N 과 배송비. */
    public SellerBasicInfoDto.DeliveryPolicyResponse getDeliveryPolicy(String sellerEmail) {
        Market market = getMyMarket(sellerEmail);
        int businessDays = ShipDuePolicy.businessDaysOf(market);
        return SellerBasicInfoDto.DeliveryPolicyResponse.builder()
                .shippingLeadDays(businessDays)
                .shipDueText(ShipDuePolicy.noticeText(businessDays))
                .defaultDeliveryFee(market.getDefaultDeliveryFee())
                .returnDeliveryFee(claimFeePolicy.currentReturnFee())
                .exchangeDeliveryFee(claimFeePolicy.currentExchangeFee())
                .freeShippingThreshold(market.getFreeShippingThreshold())
                .jejuSurcharge(market.getJejuSurcharge())
                .remoteAreaSurcharge(market.getRemoteAreaSurcharge())
                .withdrawalRestrictionNotice(market.getWithdrawalRestrictionNotice())
                .withdrawalRestrictionNoticeShown(showroomz.domain.product.type.WithdrawalRestrictionPolicy.DEFAULT_NOTICE)
                .build();
    }

    /**
     * 배송·반품 정책 저장 — 이후 접수되는 주문에만 적용된다. 발송 기한 N 과 배송비는 주문 생성 때 하위주문에 스냅샷되므로
     * (ship_due_business_days · base_delivery_fee) 이미 접수된 주문은 그대로다.
     */
    @Transactional
    public void updateDeliveryPolicy(String sellerEmail, SellerBasicInfoDto.UpdateDeliveryPolicyRequest request) {
        Market market = getMyMarket(sellerEmail);
        // 발송 기한 N 변경 이력(52 설계서 0-14) — 어드민 브랜드 상세 보조줄 「08.20 2→3 변경」 · 주문별 기한이 다른 이유. 값이 바뀔 때만.
        Integer previousDays = market.getShippingLeadDays();
        Integer newDays = request.getShippingLeadDays();
        if (newDays != null && !newDays.equals(previousDays)) {
            shipLeadHistoryRepository.save(MarketShipLeadHistory.of(
                    market.getId(), previousDays, newDays, LocalDateTime.now()));
        }
        market.setShippingLeadDays(request.getShippingLeadDays());
        market.setDefaultDeliveryFee(request.getDefaultDeliveryFee());
        // 0 은 「무료배송 없음」 — null 로 저장한다(55 계획서 P3 · 시안 06).
        market.setFreeShippingThreshold(FreeShippingPolicy.effective(request.getFreeShippingThreshold()));
        market.setJejuSurcharge(request.getJejuSurcharge() != null ? request.getJejuSurcharge() : 0);
        market.setRemoteAreaSurcharge(request.getRemoteAreaSurcharge() != null ? request.getRemoteAreaSurcharge() : 0);
        if (request.getWithdrawalRestrictionNotice() != null) {
            market.setWithdrawalRestrictionNotice(normalizeBlank(request.getWithdrawalRestrictionNotice()));
        }
    }

    public SellerBasicInfoDto.AccountInfoResponse getAccountInfo(String sellerEmail) {
        Seller seller = getMySeller(sellerEmail);
        return toAccountInfoResponse(seller);
    }

    @Transactional
    public void changePassword(String sellerEmail, SellerBasicInfoDto.ChangePasswordRequest request) {
        Seller seller = getMySeller(sellerEmail);
        // 탈퇴 신청 심사 중이면 비밀번호 일치 여부와 무관하게 409(51 설계서 7-2 · 시안 4-I).
        requireNoPendingWithdrawal(seller, BrandBlockedAction.PASSWORD_CHANGE);
        if (!passwordEncoder.matches(request.getCurrentPassword(), seller.getPassword())) {
            throw new BusinessException(ErrorCode.LOGIN_PASSWORD_MISMATCH, "현재 비밀번호가 일치하지 않습니다.");
        }
        if (!request.getNewPassword().equals(request.getNewPasswordConfirm())) {
            throw new BusinessException(ErrorCode.NEW_PASSWORD_CONFIRM_MISMATCH);
        }
        seller.setPassword(passwordEncoder.encode(request.getNewPassword()));
    }

    /** §15-5 로그인 이메일 변경 — 1개월 롤링 제한, 구 이메일 통지, 리프레시 토큰 정리까지 한 트랜잭션에서 처리한다. */
    @Transactional
    public SellerBasicInfoDto.AccountInfoResponse changeEmail(String sellerEmail, SellerBasicInfoDto.ChangeEmailRequest request) {
        Seller seller = getMySeller(sellerEmail);
        // 탈퇴 결과 메일을 받을 주소다 — 심사 중에는 바꾸지 않는다(51 설계서 1-8 · 7-2). 월 1회 제한보다 먼저 본다.
        requireNoPendingWithdrawal(seller, BrandBlockedAction.LOGIN_EMAIL_CHANGE);

        if (!passwordEncoder.matches(request.getCurrentPassword(), seller.getPassword())) {
            throw new BusinessException(ErrorCode.LOGIN_PASSWORD_MISMATCH, "현재 비밀번호가 일치하지 않습니다.");
        }

        String newEmail = request.getNewEmail();
        if (newEmail.equalsIgnoreCase(seller.getEmail())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "현재 이메일과 동일합니다.");
        }

        LocalDateTime now = LocalDateTime.now();
        if (seller.getEmailChangedAt() != null) {
            LocalDateTime nextChangeableAt = seller.getEmailChangedAt().plusMonths(1);
            if (now.isBefore(nextChangeableAt)) {
                throw new BusinessException(ErrorCode.EMAIL_CHANGE_LIMIT_EXCEEDED,
                        "로그인 이메일은 월 1회만 변경할 수 있습니다. 다음 변경 가능일은 "
                                + KstDates.toKst(nextChangeableAt).format(NEXT_CHANGEABLE_DATE_FORMAT) + "입니다.");
            }
        }

        if (sellerRepository.existsByEmailAndStatusNotRejected(newEmail, SellerStatus.REJECTED)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL_SIGNUP);
        }

        String oldEmail = seller.getEmail();
        seller.setEmail(newEmail);
        seller.setEmailChangedAt(now);

        mailService.sendLoginEmailChangedNotice(oldEmail, newEmail, now);

        // 이메일이 리프레시 토큰 키다 — 갱신하지 않으면 구 이메일 키로 남아 토큰 갱신이 조용히 깨진다.
        SellerRefreshToken refreshToken = sellerRefreshTokenRepository.findByAdminEmail(oldEmail);
        if (refreshToken != null) {
            sellerRefreshTokenRepository.delete(refreshToken);
        }

        return toAccountInfoResponse(seller);
    }

    private SellerBasicInfoDto.AccountInfoResponse toAccountInfoResponse(Seller seller) {
        LocalDateTime emailChangedAt = seller.getEmailChangedAt();
        LocalDateTime nextChangeableAt = emailChangedAt != null ? emailChangedAt.plusMonths(1) : null;
        boolean withinMonthlyLimit = nextChangeableAt == null || !LocalDateTime.now().isBefore(nextChangeableAt);
        java.util.Optional<Market> market = marketRepository.findBySeller(seller);
        boolean locked = market.map(m -> withdrawalGuard.hasPending(m.getId())).orElse(false);

        return SellerBasicInfoDto.AccountInfoResponse.builder()
                .loginEmail(seller.getEmail())
                .emailChangeable(withinMonthlyLimit && !locked)
                .lastEmailChangedAt(emailChangedAt)
                .nextEmailChangeableAt(emailChangedAt != null ? nextChangeableAt : null)
                .passwordChangeable(!locked)
                .identityLock(locked ? IDENTITY_LOCK_WITHDRAWAL_PENDING : null)
                .withdrawal(market.map(withdrawalService::read).orElse(null))
                .build();
    }

    private void requireNoPendingWithdrawal(Seller seller, BrandBlockedAction action) {
        marketRepository.findBySeller(seller).ifPresent(market -> withdrawalGuard.requireNoPending(market.getId(), action));
    }

    private List<SellerBasicInfoDto.ReviewDocumentItem> buildReviewDocuments(Seller seller) {
        List<SellerBasicInfoDto.ReviewDocumentItem> documents = new ArrayList<>();
        addReviewDocumentIfPresent(documents, "BUSINESS_LICENSE", "사업자등록증", seller.getBusinessLicenseImageUrl());
        addReviewDocumentIfPresent(documents, "MAIL_ORDER_REPORT", "통신판매업신고증", seller.getMailOrderRegImageUrl());
        addReviewDocumentIfPresent(documents, "BANKBOOK", "통장사본", seller.getBankbookImageUrl());
        return documents;
    }

    private void addReviewDocumentIfPresent(List<SellerBasicInfoDto.ReviewDocumentItem> documents,
                                             String documentType, String label, String fileUrl) {
        if (fileUrl == null || fileUrl.isBlank()) {
            return;
        }
        documents.add(SellerBasicInfoDto.ReviewDocumentItem.builder()
                .documentType(documentType)
                .label(label)
                .fileUrl(fileUrl)
                .extension(extractExtension(fileUrl))
                .build());
    }

    private String extractExtension(String url) {
        int dotIndex = url.lastIndexOf('.');
        if (dotIndex == -1 || dotIndex == url.length() - 1) {
            return "";
        }
        String tail = url.substring(dotIndex + 1);
        int queryIndex = tail.indexOf('?');
        return (queryIndex == -1 ? tail : tail.substring(0, queryIndex)).toLowerCase();
    }

    private Seller getMySeller(String sellerEmail) {
        return sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.SELLER_NOT_FOUND));
    }

    private Market getMyMarket(String sellerEmail) {
        Seller seller = getMySeller(sellerEmail);
        return marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));
    }
}
