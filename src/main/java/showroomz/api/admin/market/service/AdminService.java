package showroomz.api.admin.market.service;

import org.springframework.data.domain.PageRequest;
import showroomz.domain.common.AdminDuePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import showroomz.api.admin.market.DTO.AdminMarketDto;
import showroomz.api.admin.market.type.RejectionReasonType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.history.entity.SellerApplicationHistory;
import showroomz.domain.connection.service.OperatorChannelService;
import showroomz.domain.history.repository.SellerApplicationHistoryRepository;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.seller.entity.SellerApplication;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PaginationInfo;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.service.MailService;
import showroomz.global.service.OnboardingMail;
import showroomz.global.service.OnboardingMailLinks;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    /** 정산·판매 실적 연동 전까지 관리자 상세용 더미 값 */
    private static final long DUMMY_TOTAL_SALES_AMOUNT = 12_450_000L;
    private static final long DUMMY_MONTHLY_SALES_AMOUNT = 1_230_000L;
    private static final long DUMMY_TOTAL_ORDER_COUNT = 842L;
    private static final long DUMMY_MONTHLY_ORDER_COUNT = 67L;
    private static final LocalDate DUMMY_LAST_SETTLEMENT_DATE = LocalDate.of(2026, 4, 25);
    private static final long DUMMY_UNSETTLED_AMOUNT = 340_000L;

    private final AdminDuePolicy duePolicy;
    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final ProductRepository productRepository;
    private final MailService mailService;
    private final OnboardingMailLinks mailLinks;
    private final SellerApplicationRepository sellerApplicationRepository;
    private final SellerApplicationHistoryRepository sellerApplicationHistoryRepository;
    private final OperatorChannelService operatorChannelService;

    /**
     * 마켓(SELLER) 계정 승인/반려 처리
     */
    @Transactional
    public void updateAdminStatus(Long sellerId, SellerStatus status, 
                                  RejectionReasonType reasonType, String reasonDetail,
                                  Long processorId) {
        Seller seller = sellerRepository.findById(sellerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (seller.getRoleType() != RoleType.SELLER) {
            throw new BusinessException(ErrorCode.ACCOUNT_ROLE_MISMATCH);
        }

        if (seller.getStatus() != SellerStatus.PENDING) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_PENDING);
        }

        validateRejectionReasonTypeWhenRejected(status, reasonType);

        SellerApplication application = sellerApplicationRepository
                .findTopBySeller_IdAndStatusOrderByCreatedAtDesc(sellerId, SellerStatus.PENDING)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));

        SellerStatus previousStatus = application.getStatus();
        LocalDateTime processedAt = LocalDateTime.now();
        String marketName = marketRepository.findBySeller(seller)
                .map(Market::getMarketName)
                .filter(n -> n != null && !n.isBlank())
                .orElse(seller.getName());

        applySellerStatusAndRejectionFields(seller, status, reasonType, reasonDetail);

        String historyReason = null;
        if (status == SellerStatus.APPROVED) {
            application.approve();
            seller.setIsNewMember(true);
            sendResultMail(application.getId(), seller.getEmail(),
                    OnboardingMail.brandApproved(marketName, mailLinks.partnerLogin()));
            // §13-3 운영자 고정 채널 — 입점 승인 즉시 요청·수락 없이 CONNECTED로 열린다(연결·소통 §1-1).
            marketRepository.findBySeller(seller).ifPresent(operatorChannelService::ensureMarketChannel);
        } else if (status == SellerStatus.REJECTED) {
            String mailDetail = reasonDetail != null && !reasonDetail.isBlank() ? reasonDetail.strip() : "";
            String recipientEmail = seller.getEmail();

            // 주소는 파기 전에 읽는다 — 신청서·계정·마켓 개인정보는 바로 파기한다(브랜드명 + 사업자등록번호 해시만 보존)
            sendResultMail(application.getId(), recipientEmail, OnboardingMail.brandRejected(
                    marketName, reasonType.getDescription(), mailDetail, mailLinks.partnerSignup()));

            application.reject(reasonType.name(), reasonDetail);
            seller.purgePersonalDataOnRejection(application.getBusinessRegistrationNumber());
            marketRepository.findBySeller(seller).ifPresent(Market::purgePersonalDataOnRejection);

            historyReason = reasonType.getDescription();
            if (!mailDetail.isEmpty()) {
                historyReason += " - " + mailDetail;
            }
        }

        sellerApplicationHistoryRepository.save(SellerApplicationHistory.builder()
                .application(application)
                .previousStatus(previousStatus)
                .newStatus(status)
                .reason(historyReason)
                .processedBy(processorId)
                .build());

        seller.setProcessedAt(processedAt);
        seller.setModifiedAt(processedAt);
    }

    /** 심사 결과 메일(AF-26) — 커밋된 뒤 보내고 성공 · 실패를 신청 행에 남긴다(상세 {@code noticeSent}). */
    private void sendResultMail(Long applicationId, String to, OnboardingMail mail) {
        if (to == null || to.isBlank()) {
            return;
        }
        AfterCommit.run(() -> {
            var sending = mailService.sendOnboardingResult(to, mail);
            if (sending != null) {
                sending.whenComplete((ignored, error) -> recordResultMail(applicationId, error));
            }
        });
    }

    private void recordResultMail(Long applicationId, Throwable error) {
        try {
            if (error == null) {
                sellerApplicationRepository.markNoticeMailSent(applicationId, LocalDateTime.now());
            } else {
                log.warn("[입점 심사] 결과 메일 실패 - sellerApplicationId: {}", applicationId, error);
                sellerApplicationRepository.markNoticeMailFailed(applicationId, LocalDateTime.now());
            }
        } catch (RuntimeException e) {
            log.error("[입점 심사] 결과 메일 기록 실패 - sellerApplicationId: {}", applicationId, e);
        }
    }

    /**
     * 셀러 검토 메모 수정
     */
    @Transactional
    public void updateReviewMemo(Long sellerId, String reviewMemo) {
        Seller seller = sellerRepository.findById(sellerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (seller.getRoleType() != RoleType.SELLER) {
            throw new BusinessException(ErrorCode.ACCOUNT_ROLE_MISMATCH);
        }

        seller.setReviewMemo(reviewMemo);
        seller.setModifiedAt(LocalDateTime.now());
    }

    private void applySellerStatusAndRejectionFields(Seller seller, SellerStatus newStatus,
                                                     RejectionReasonType reasonType, String reasonDetail) {
        seller.setStatus(newStatus);
        seller.setRejectionReasonDetail(reasonDetail);

        if (newStatus == SellerStatus.REJECTED) {
            seller.setRejectionReason(reasonType.name());
        } else {
            seller.setRejectionReason(null);
        }
    }

    private void validateRejectionReasonTypeWhenRejected(SellerStatus status, RejectionReasonType reasonType) {
        if (status == SellerStatus.REJECTED && reasonType == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }

    /**
     * 마켓(SELLER) 가입 신청 목록 조회 (신청서 단위, 브랜드명 검색 + 상태 필터, 상태별 건수 포함)
     */
    @Transactional(readOnly = true)
    public AdminMarketDto.ApplicationListResponse getMarketApplications(
            AdminMarketDto.SearchCondition condition, Pageable pageable) {

        String keyword = condition.getKeyword();

        Page<SellerApplication> applicationPage = sellerApplicationRepository.searchSellerApplications(
                RoleType.SELLER,
                condition.getStatus(),
                keyword,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
        );

        LocalDateTime now = LocalDateTime.now();
        List<Long> sellerIds = applicationPage.getContent().stream()
                .map(app -> app.getSeller().getId())
                .distinct()
                .collect(Collectors.toList());

        var marketIdBySellerId = marketRepository.findBySeller_IdIn(sellerIds).stream()
                .collect(Collectors.toMap(m -> m.getSeller().getId(), Market::getId, (a, b) -> a));

        List<AdminMarketDto.ApplicationResponse> content = applicationPage.getContent().stream()
                .map(app -> AdminMarketDto.ApplicationResponse.builder()
                        .applicationId(app.getId())
                        .sellerId(app.getSeller().getId())
                        .marketId(marketIdBySellerId.get(app.getSeller().getId()))
                        .email(app.getSeller().getEmail())
                        .name(app.getSellerName())
                        .marketName(app.getMarketName())
                        .phoneNumber(app.getSellerContact())
                        .status(app.getStatus())
                        .rejectionReason(app.getRejectReason())
                        .createdAt(app.getCreatedAt())
                        .businessType(app.getBusinessType())
                        .businessNumber(app.getBusinessRegistrationNumber())
                        .processedAt(app.getProcessedAt())
                        .dueAt(app.getStatus() == SellerStatus.PENDING ? duePolicy.reviewDueAt(app.getCreatedAt()) : null)
                        .overdue(app.getStatus() == SellerStatus.PENDING
                                && AdminDuePolicy.isOverdue(duePolicy.reviewDueAt(app.getCreatedAt()), now))
                        .build())
                .collect(Collectors.toList());

        AdminMarketDto.ApplicationStatusCounts statusCounts = buildApplicationStatusCounts(keyword);

        return AdminMarketDto.ApplicationListResponse.builder()
                .content(content)
                .pageInfo(new PaginationInfo(applicationPage))
                .statusCounts(statusCounts)
                .build();
    }

    private AdminMarketDto.ApplicationStatusCounts buildApplicationStatusCounts(String keyword) {
        long pending = 0L;
        long approved = 0L;
        long rejected = 0L;

        List<Object[]> rows = sellerApplicationRepository.countByStatus(RoleType.SELLER, keyword);
        for (Object[] row : rows) {
            SellerStatus status = (SellerStatus) row[0];
            long count = ((Number) row[1]).longValue();
            switch (status) {
                case PENDING -> pending = count;
                case APPROVED -> approved = count;
                case REJECTED -> rejected = count;
            }
        }

        return AdminMarketDto.ApplicationStatusCounts.builder()
                .all(pending + approved + rejected)
                .pending(pending)
                .approved(approved)
                .rejected(rejected)
                .build();
    }

    /**
     * 크리에이터(CREATOR) 가입 신청 목록 조회 (검색 필터 적용)
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminMarketDto.CreatorApplicationResponse> getCreatorApplications(
            AdminMarketDto.CreatorSearchCondition condition, Pageable pageable) {

        LocalDateTime startDateTime = condition.getStartDate() != null
                ? condition.getStartDate().atStartOfDay()
                : null;
        LocalDateTime endDateTime = condition.getEndDate() != null
                ? condition.getEndDate().atTime(LocalTime.MAX)
                : null;

        String keywordTypeStr = condition.getKeywordType() != null
                ? condition.getKeywordType().toQueryType()
                : null;

        Page<Market> marketPage = marketRepository.searchApplications(
                RoleType.CREATOR,
                condition.getStatus(),
                startDateTime,
                endDateTime,
                condition.getKeyword(),
                keywordTypeStr,
                pageable
        );

        List<AdminMarketDto.CreatorApplicationResponse> content = marketPage.getContent().stream()
                .map(market -> AdminMarketDto.CreatorApplicationResponse.builder()
                        .creatorId(market.getSeller().getId())
                        .showroomName(market.getMarketName())
                        .createdAt(market.getSeller().getCreatedAt())
                        .name(market.getSeller().getName())
                        .phoneNumber(market.getSeller().getPhoneNumber())
                        .status(market.getSeller().getStatus())
                        .rejectionReason(market.getSeller().getRejectionReason())
                        .build())
                .collect(Collectors.toList());

        return new PageResponse<>(content, marketPage);
    }

    /**
     * 크리에이터 상세 정보 조회
     */
    @Transactional(readOnly = true)
    public AdminMarketDto.CreatorDetailResponse getCreatorDetail(Long sellerId) {
        Seller seller = sellerRepository.findById(sellerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        Market market = marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));

        String platformUrl = market.getSnsLinks().isEmpty()
                ? null
                : market.getSnsLinks().get(0).getSnsUrl();
        SnsType platformType = market.getSnsLinks().isEmpty()
                ? null
                : market.getSnsLinks().get(0).getSnsType();

        return AdminMarketDto.CreatorDetailResponse.builder()
                .creatorId(seller.getId())
                .email(seller.getEmail())
                .showroomName(market.getMarketName())
                .activityName(seller.getActivityName())
                .platformType(platformType)
                .platformUrl(platformUrl)
                .name(seller.getName())
                .phoneNumber(seller.getPhoneNumber())
                .status(seller.getStatus())
                .rejectionReason(seller.getRejectionReason())
                .build();
    }

    /**
     * 마켓 정보 관리용 상세 조회
     */
    @Transactional(readOnly = true)
    public AdminMarketDto.MarketAdminDetailResponse getMarketInfo(Long marketId) {
        Market market = marketRepository.findByIdWithSeller(marketId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));

        long registeredCount = productRepository.countByMarket_Id(marketId);

        Seller seller = market.getSeller();
        LocalDateTime processedAt = seller.getProcessedAt();
        int operatingMonths = computeOperatingMonths(processedAt);

        List<AdminMarketDto.SnsLinkResponse> snsLinks = market.getSnsLinks().stream()
                .map(sns -> new AdminMarketDto.SnsLinkResponse(sns.getSnsType().name(), sns.getSnsUrl()))
                .collect(Collectors.toList());

        return AdminMarketDto.MarketAdminDetailResponse.builder()
                .marketId(market.getId())
                .marketName(market.getMarketName())
                .csNumber(market.getCsNumber())
                .marketImageUrl(market.getMarketImageUrl())
                .marketDescription(market.getMarketDescription())
                .marketUrl(market.getMarketUrl())
                .mainCategoryId(market.getMainCategory() != null ? market.getMainCategory().getCategoryId() : null)
                .mainCategoryName(market.getMainCategory() != null ? market.getMainCategory().getName() : null)
                .snsLinks(snsLinks)
                .registeredProductCount(registeredCount)
                .totalSalesAmount(DUMMY_TOTAL_SALES_AMOUNT)
                .monthlySalesAmount(DUMMY_MONTHLY_SALES_AMOUNT)
                .totalOrderCount(DUMMY_TOTAL_ORDER_COUNT)
                .monthlyOrderCount(DUMMY_MONTHLY_ORDER_COUNT)
                .processedDate(processedAt)
                .operatingMonths(operatingMonths)
                .marketStatus(market.getStatus())
                .adminMemo(market.getAdminMemo())
                .joinedAt(seller.getCreatedAt())
                .lastSettlementDate(DUMMY_LAST_SETTLEMENT_DATE)
                .unsettledAmount(DUMMY_UNSETTLED_AMOUNT)
                .lastLoginAt(seller.getLastLoginAt())
                .businessType(seller.getBusinessType())
                .representativeName(seller.getRepresentativeName())
                .representativeContact(seller.getRepresentativeContact())
                .companyName(seller.getCompanyName())
                .businessRegistrationNumber(seller.getBusinessRegistrationNumber())
                .businessCondition(seller.getBusinessCondition())
                .businessAddress(seller.getBusinessAddress())
                .detailAddress(seller.getDetailAddress())
                .taxEmail(seller.getTaxEmail())
                .businessLicenseImageUrl(seller.getBusinessLicenseImageUrl())
                .mailOrderRegImageUrl(seller.getMailOrderRegImageUrl())
                .mailOrderRegNumber(seller.getMailOrderRegNumber())
                .bankName(seller.getBankName())
                .accountHolder(seller.getAccountHolder())
                .accountNumber(seller.getAccountNumber())
                .bankbookImageUrl(seller.getBankbookImageUrl())
                .build();
    }

    private static int computeOperatingMonths(LocalDateTime processedAt) {
        if (processedAt == null) {
            return 0;
        }
        long months = ChronoUnit.MONTHS.between(processedAt.toLocalDate(), LocalDate.now());
        return (int) Math.max(0, months);
    }
}

