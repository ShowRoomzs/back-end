package showroomz.api.creator.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.PreviousRejection;
import showroomz.api.admin.creator.dto.CreatorApplicationDetailResponse;
import showroomz.api.admin.creator.dto.CreatorApplicationDetailResponse.ProcessingHistoryItem;
import showroomz.api.admin.creator.dto.CreatorApplicationListResponse;
import showroomz.api.admin.creator.dto.CreatorApplicationRejectRequest;
import showroomz.api.admin.creator.dto.CreatorApplicationResponse;
import showroomz.api.admin.creator.dto.CreatorApplicationSearchCondition;
import showroomz.api.admin.creator.type.CreatorRejectionReasonType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.creator.auth.DTO.CreatorApplicationRequest;
import showroomz.api.creator.auth.DTO.MyCreatorApplicationResponse;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.domain.history.entity.CreatorApplicationHistory;
import showroomz.domain.history.repository.CreatorApplicationHistoryRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.terms.service.TermsConsentRecorder;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.service.MailService;
import showroomz.global.service.OnboardingMail;
import showroomz.global.service.MailLinks;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.global.utils.BusinessRegistrationNumberHasher;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
@Transactional(readOnly = true)
public class CreatorApplicationService {

    /** 크리에이터 신청 최소 나이(만) — 통합 요청 B1. */
    public static final int CREATOR_MIN_AGE = 19;

    private final showroomz.domain.common.AdminDuePolicy duePolicy;
    private final CreatorApplicationRepository creatorApplicationRepository;
    private final UserRepository userRepository;
    private final CreatorRepository creatorRepository;
    private final MailService mailService;
    private final MailLinks mailLinks;
    private final CreatorApplicationHistoryRepository applicationHistoryRepository;
    private final SellerRepository sellerRepository;
    private final TermsConsentRecorder termsConsentRecorder;
    private final showroomz.domain.proposal.service.ProposalInviteService proposalInviteService;
    private final showroomz.domain.proposal.repository.ProposalLinkApplicationRepository linkApplicationRepository;
    private final showroomz.domain.market.repository.MarketRepository marketRepository;

    @Transactional
    public void apply(Long userId, CreatorApplicationRequest request) {
        validateRequiredAgreements(request);

        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (user.getRoleType() == RoleType.CREATOR) {
            throw new BusinessException(ErrorCode.ALREADY_REGISTERED);
        }

        if (creatorApplicationRepository.existsByUser_IdAndStatus(userId, CreatorApplicationStatus.PENDING)) {
            throw new BusinessException(ErrorCode.DUPLICATE_APPLICATION);
        }

        validateMinimumAge(user.getBirthday(), KstDates.today());

        CreatorApplication application = CreatorApplication.createApplication(
                user,
                request.getSnsType(),
                request.getChannelUrl(),
                request.getAccountId(),
                request.getFollowerCount(),
                request.getBusinessEmail(),
                // 회원가입(C0-1) 시 본인인증(PASS)으로 이미 확인된 값을 그대로 사용 — 별도로 다시 받지 않는다
                user.getName(),
                user.getBirthday(),
                user.getPhoneNumber()
        );

        // 신청 동의는 신청 행에 따로 둔다(통합 요청 C1) — 소비자 계정 동의(users 동의 열 · 광고성 수신)를 덮어쓰지 않는다.
        boolean marketing = Boolean.TRUE.equals(request.getAgreeMarketingPolicy());
        application.recordAgreements(true, true, true, marketing);
        creatorApplicationRepository.save(application);

        // 동의 시점에 시행 중인 문서 id · 버전(통합 요청 C2) — 운영정책도 필수 동의로 남긴다.
        Map<TermsType, Boolean> choices = new LinkedHashMap<>();
        choices.put(TermsType.TERMS_OF_SERVICE, true);
        choices.put(TermsType.OPERATION_POLICY, true);
        choices.put(TermsType.PRIVACY_POLICY, true);
        choices.put(TermsType.MARKETING_CONSENT, marketing);
        termsConsentRecorder.record(TermsTarget.INFLUENCER, userId, TermsConsentContext.CREATOR_APPLICATION,
                application.getId(), choices, LocalDateTime.now());

        // 제안 초대 링크로 들어온 신청(61 설계서 6-5) — 묶을 수 없으면 초대만 무시한다(신청은 막지 않음).
        if (request.getInviteCode() != null && !request.getInviteCode().isBlank()) {
            proposalInviteService.onApplicationSubmitted(application, request.getInviteCode(), LocalDateTime.now());
        }
    }

    /**
     * 만 19세 이상만 신청할 수 있다(통합 요청 B1) — 생일(PASS 본인인증 값) 기준 한국 날짜. 생일이 없는 계정(본인인증 없이 가입)은
     * 막지 않는다(2026-12-01 결정 · 어드민 심사에 맡긴다). 형식이 깨진 값도 같다.
     */
    static void validateMinimumAge(String birthday, LocalDate today) {
        if (birthday == null || birthday.isBlank()) {
            return;
        }
        LocalDate born;
        try {
            born = LocalDate.parse(birthday.strip());
        } catch (DateTimeParseException e) {
            return;
        }
        if (Period.between(born, today).getYears() < CREATOR_MIN_AGE) {
            throw new BusinessException(ErrorCode.CREATOR_APPLICATION_UNDER_AGE);
        }
    }

    public MyCreatorApplicationResponse getMyRejectedApplication(Long userId) {
        CreatorApplication application = creatorApplicationRepository
                .findTopByUser_IdAndStatusOrderByCreatedAtDesc(userId, CreatorApplicationStatus.REJECTED)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));

        return new MyCreatorApplicationResponse(application);
    }

    public CreatorApplicationListResponse getApplications(
            CreatorApplicationSearchCondition condition,
            PagingRequest pagingRequest) {

        String keyword = normalizeKeyword(condition.getKeyword());

        Page<CreatorApplication> applicationPage = creatorApplicationRepository.search(
                condition.getStatus(),
                keyword,
                pagingRequest.toPageable(org.springframework.data.domain.Sort.unsorted())
        );

        List<CreatorApplicationResponse> content = applicationPage.getContent().stream()
                .map(application -> new CreatorApplicationResponse(application, reviewDueAt(application)))
                .toList();

        return new CreatorApplicationListResponse(
                content,
                applicationPage,
                buildStatusCounts(keyword)
        );
    }

    /** 심사 기한 — 신청 + 3영업일 23:59:59(1226 AF-3). 처리한 신청은 null. */
    private LocalDateTime reviewDueAt(CreatorApplication application) {
        return application.getStatus() == CreatorApplicationStatus.PENDING
                ? duePolicy.reviewDueAt(application.getCreatedAt()) : null;
    }

    private CreatorApplicationListResponse.StatusCounts buildStatusCounts(String keyword) {
        long pending = 0L;
        long approved = 0L;
        long rejected = 0L;

        for (Object[] row : creatorApplicationRepository.countByStatus(keyword)) {
            CreatorApplicationStatus status = (CreatorApplicationStatus) row[0];
            long count = ((Number) row[1]).longValue();
            switch (status) {
                case PENDING -> pending = count;
                case APPROVED -> approved = count;
                case REJECTED -> rejected = count;
            }
        }

        return CreatorApplicationListResponse.StatusCounts.builder()
                .all(pending + approved + rejected)
                .pending(pending)
                .approved(approved)
                .rejected(rejected)
                .build();
    }

    private static String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim();
    }

    public CreatorApplicationDetailResponse getApplicationDetail(Long applicationId) {
        CreatorApplication application = creatorApplicationRepository.findByIdWithUser(applicationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));

        Users user = application.getUser();
        // 반려 정보는 14일 보관 뒤 파기된다(B-8 · 2026-11-10) — 파기 전에는 원래 값을 보인다.
        boolean rejected = application.getStatus() == CreatorApplicationStatus.REJECTED && application.isPersonalDataPurged();

        return CreatorApplicationDetailResponse.builder()
                .applicationId(application.getId())
                .status(application.getStatus())
                .appliedAt(application.getCreatedAt())
                .dueAt(reviewDueAt(application))
                .overdue(showroomz.domain.common.AdminDuePolicy.isOverdue(reviewDueAt(application), LocalDateTime.now()))
                .processedAt(application.getProcessedAt())
                .processorEmail(application.getProcessorEmail())
                .rejectReasonType(application.getRejectReasonType())
                .applicantNotice(application.getApplicantNotice())
                .rejectReasonDetail(application.getRejectReasonDetail())
                .noticeSent(application.noticeSent())
                .personalDataPurgeDueAt(application.getPersonalDataPurgeDueAt())
                .personalDataPurgedAt(application.getPersonalDataPurgedAt())
                .name(rejected ? null : application.getRealName())
                .birthday(rejected ? null : application.getBirthday())
                .phoneNumber(rejected ? null : application.getPhoneNumber())
                .previousRejections(previousRejections(application))
                .verificationMethod(CreatorApplicationDetailResponse.VERIFICATION_METHOD_PASS)
                .verificationMethodLabel(CreatorApplicationDetailResponse.VERIFICATION_METHOD_PASS_LABEL)
                .identityVerifiedAt(rejected ? null : user.getIdentityVerifiedAt())
                .snsType(application.getSnsType())
                .channelUrl(application.getChannelUrl())
                .accountId(application.getAccountId())
                .followerCount(application.getFollowerCount())
                .businessEmail(application.getBusinessEmail())
                // 신청 때 받은 마케팅 동의(통합 요청 C1) — V236 이전 신청은 따로 저장되지 않아 소비자 계정 값으로 보인다.
                .marketingAgree(rejected ? null : application.getAgreeMarketing() != null
                        ? application.getAgreeMarketing() : user.isMarketingAgree())
                .invitingBrands(invitingBrands(application))
                .processingHistory(buildProcessingHistory(application))
                .build();
    }

    private List<CreatorApplicationDetailResponse.InvitingBrand> invitingBrands(CreatorApplication application) {
        return linkApplicationRepository.findByCreatorApplicationIdOrderByIdAsc(application.getId()).stream()
                .map(link -> new CreatorApplicationDetailResponse.InvitingBrand(link.getMarketId(),
                        marketRepository.findById(link.getMarketId())
                                .map(showroomz.domain.market.entity.Market::getMarketName).orElse(null),
                        link.getProposalId(), link.getAppliedAt()))
                .toList();
    }

    /**
     * 이전 반려 이력(12-03 수정요청 A-1 · A-2) — 같은 연락처로 반려된 다른 신청. 이 신청이 파기 전이면 연락처 원문과 그 해시를,
     * 파기 뒤면 남은 해시를 키로 쓴다(파기 전 반려 행은 원문, 파기 뒤 행은 해시를 들고 있다). 참고 표시만 하고 막지 않는다.
     */
    private List<PreviousRejection> previousRejections(CreatorApplication application) {
        String phone = application.getPhoneNumber();
        if (phone == null || phone.isBlank()) {
            return List.of();
        }
        Set<String> keys = new LinkedHashSet<>();
        keys.add(phone);
        if (!application.isPersonalDataPurged()) {
            keys.add(BusinessRegistrationNumberHasher.hash(phone));
        }
        return creatorApplicationRepository.findRejectedByPhoneKeys(keys, application.getId()).stream()
                .map(previous -> new PreviousRejection(
                        previous.getId(),
                        previous.getProcessedAt(),
                        previous.getRejectReasonType(),
                        CreatorRejectionReasonType.fromCode(previous.getRejectReasonType())
                                .map(CreatorRejectionReasonType::getDescription).orElse(previous.getRejectReason()),
                        previous.getRejectReasonDetail()))
                .toList();
    }

    private List<ProcessingHistoryItem> buildProcessingHistory(CreatorApplication application) {
        List<ProcessingHistoryItem> history = new ArrayList<>();

        history.add(ProcessingHistoryItem.builder()
                .type("APPLICATION_RECEIVED")
                .label("신청 접수")
                .processedAt(application.getCreatedAt())
                .build());

        List<CreatorApplicationHistory> statusHistories =
                applicationHistoryRepository.findByApplication_IdOrderByCreatedAtAsc(application.getId());

        for (CreatorApplicationHistory statusHistory : statusHistories) {
            if (statusHistory.getNewStatus() == CreatorApplicationStatus.APPROVED) {
                history.add(ProcessingHistoryItem.builder()
                        .type("APPLICATION_APPROVED")
                        .label("승인 처리")
                        .processedAt(statusHistory.getCreatedAt())
                        .processorEmail(statusHistory.getProcessorEmail())
                        .build());
            } else if (statusHistory.getNewStatus() == CreatorApplicationStatus.REJECTED) {
                history.add(ProcessingHistoryItem.builder()
                        .type("APPLICATION_REJECTED")
                        .label("반려")
                        .processedAt(statusHistory.getCreatedAt())
                        .processorEmail(statusHistory.getProcessorEmail())
                        .build());
            }
        }

        return history;
    }

    @Transactional
    public void approve(Long applicationId, Long adminUserId) {
        CreatorApplication application = creatorApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));

        if (application.getStatus() != CreatorApplicationStatus.PENDING) {
            throw new BusinessException(ErrorCode.INVALID_APPLICATION_STATUS);
        }

        String processorEmail = resolveProcessorEmail(adminUserId);
        CreatorApplicationStatus previousStatus = application.getStatus();

        application.approve(processorEmail);

        Users user = application.getUser();
        user.updateRoleType(RoleType.CREATOR);

        Creator creator = Creator.builder()
                .user(user)
                .snsType(application.getSnsType())
                .channelUrl(application.getChannelUrl())
                .accountId(application.getAccountId())
                .followerCount(application.getFollowerCount())
                .businessEmail(application.getBusinessEmail())
                .realName(application.getRealName())
                .birthday(application.getBirthday())
                .phoneNumber(application.getPhoneNumber())
                .isNewMember(true)
                .build();
        creatorRepository.save(creator);

        applicationHistoryRepository.save(CreatorApplicationHistory.builder()
                .application(application)
                .previousStatus(previousStatus)
                .newStatus(CreatorApplicationStatus.APPROVED)
                .processorEmail(processorEmail)
                .build());

        // 초대로 묶인 제안 → 연결 요청 자동 생성(61 설계서 6-5) — 새 creator_id 가 있어야 하고, 메일에 브랜드명을 넣으므로 메일 앞.
        List<String> proposalBrands = proposalInviteService.onApplicationApproved(application, creator, LocalDateTime.now());

        sendResultMail(application, OnboardingMail.creatorApproved(applicantName(application), proposalBrands, mailLinks.studioLogin()));
    }

    @Transactional
    public void reject(Long applicationId, CreatorApplicationRejectRequest request, Long adminUserId) {
        CreatorApplication application = creatorApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));

        if (application.getStatus() != CreatorApplicationStatus.PENDING) {
            throw new BusinessException(ErrorCode.INVALID_APPLICATION_STATUS);
        }

        String processorEmail = resolveProcessorEmail(adminUserId);
        CreatorApplicationStatus previousStatus = application.getStatus();

        String reasonSummary = request.getRejectReasonType().getDescription();
        String applicantNotice = resolveApplicantNotice(request.getRejectReasonType(), request.getApplicantNotice());
        String reasonDetail = request.getRejectReasonDetail();

        String fullRejectReason = reasonSummary;
        if (reasonDetail != null && !reasonDetail.isBlank()) {
            fullRejectReason += " - " + reasonDetail;
        }

        application.reject(
                request.getRejectReasonType().name(),
                applicantNotice,
                reasonDetail,
                fullRejectReason,
                processorEmail
        );

        // 통지(1021 기-36 · AF-24) — 정형 사유, 「기타」면 신청자에게 보낼 사유. 상세 사유는 내부 기록이라 나가지 않는다.
        sendResultMail(application, rejectionNotice(application, request.getRejectReasonType(), applicantNotice,
                KstDates.toKstDate(application.getProcessedAt())).mail());

        // 개인정보 · 약관 동의는 즉시 파기하지 않는다 — 14일 보관 뒤 CreatorRejectionPurgeScheduler 가 파기한다(B-8 · 2026-11-10).

        // 묶인 제안은 기한 지남 · 링크 닫음(61 설계서 6-5) — 브랜드에 알리지 않는다.
        proposalInviteService.onApplicationRejected(application, LocalDateTime.now());

        applicationHistoryRepository.save(CreatorApplicationHistory.builder()
                .application(application)
                .previousStatus(previousStatus)
                .newStatus(CreatorApplicationStatus.REJECTED)
                .reason(fullRejectReason)
                .processorEmail(processorEmail)
                .build());
    }

    /** 신청자에게 보낼 사유(AF-24) — 「기타」면 필수, 다른 사유면 받지 않는다(정형 라벨이 나간다). */
    private static String resolveApplicantNotice(CreatorRejectionReasonType reasonType, String applicantNotice) {
        boolean blank = applicantNotice == null || applicantNotice.isBlank();
        if (reasonType != CreatorRejectionReasonType.OTHER) {
            if (!blank) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "신청자에게 보낼 사유는 「기타」를 골랐을 때만 적을 수 있습니다.");
            }
            return null;
        }
        if (blank) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "신청자에게 보낼 사유를 입력해 주세요.");
        }
        return applicantNotice.strip();
    }

    private CreatorRejectionNotice rejectionNotice(CreatorApplication application, CreatorRejectionReasonType reasonType,
                                                   String applicantNotice, LocalDate rejectedOn) {
        return CreatorRejectionNotice.of(reasonType, applicantNotice, applicantName(application), rejectedOn,
                mailLinks.studioLogin());
    }

    /** 메일에서 부르는 이름 — 본인인증 실명(2027-01-02 메일 문구 요청 3번), 없으면 소비자 계정 닉네임. */
    private static String applicantName(CreatorApplication application) {
        String realName = application.getRealName();
        if (realName != null && !realName.isBlank()) {
            return realName;
        }
        String nickname = application.getUser().getNickname();
        return nickname == null || nickname.isBlank() ? "신청자" : nickname;
    }

    /** 심사 결과 메일(AF-26) — 신청서의 업무 이메일로, 커밋된 뒤 보내고 성공 · 실패를 신청 행에 남긴다. */
    private void sendResultMail(CreatorApplication application, OnboardingMail mail) {
        String to = application.getBusinessEmail();
        if (to == null || to.isBlank()) {
            return;
        }
        Long id = application.getId();
        AfterCommit.run(() -> {
            var sending = mailService.sendOnboardingResult(to, mail);
            if (sending != null) {
                sending.whenComplete((ignored, error) -> recordNoticeMail(id, error));
            }
        });
    }

    /** 심사 결과 메일 기록(58 계획 5-24) — 기록이 실패해도 심사는 이미 커밋됐다. */
    private void recordNoticeMail(Long applicationId, Throwable error) {
        try {
            if (error == null) {
                creatorApplicationRepository.markNoticeMailSent(applicationId, LocalDateTime.now());
            } else {
                log.warn("[입점 심사] 결과 메일 실패 - applicationId: {}", applicationId, error);
                creatorApplicationRepository.markNoticeMailFailed(applicationId, LocalDateTime.now());
            }
        } catch (RuntimeException e) {
            log.error("[입점 심사] 결과 메일 기록 실패 - applicationId: {}", applicationId, e);
        }
    }

    /** 어드민 C1 「신청자 통지 미리보기」 — 실제 발송과 같은 템플릿. 반려일은 오늘. */
    @Transactional(readOnly = true)
    public CreatorRejectionNotice previewRejectionNotice(Long applicationId, CreatorRejectionReasonType reasonType,
                                                         String applicantNotice) {
        CreatorApplication application = creatorApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));
        if (application.getStatus() != CreatorApplicationStatus.PENDING) {
            throw new BusinessException(ErrorCode.INVALID_APPLICATION_STATUS);
        }
        if (reasonType == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반려 사유를 선택해 주세요.");
        }
        // 「기타」인데 아직 적지 않았으면 「기타」로 보인다 — 반려 처리는 막힌다.
        return rejectionNotice(application, reasonType, applicantNotice, KstDates.today());
    }

    private String resolveProcessorEmail(Long adminUserId) {
        if (adminUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        // 관리자(SUPER/ADMIN/SELLER)는 Seller 테이블에 존재
        Seller admin = sellerRepository.findById(adminUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (admin.getEmail() == null || admin.getEmail().isBlank()) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        return admin.getEmail();
    }

    private void validateRequiredAgreements(CreatorApplicationRequest request) {
        if (!Boolean.TRUE.equals(request.getAgreeTermsOfService())
                || !Boolean.TRUE.equals(request.getAgreeOperationalPolicy())
                || !Boolean.TRUE.equals(request.getAgreePrivacyPolicy())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }
}
