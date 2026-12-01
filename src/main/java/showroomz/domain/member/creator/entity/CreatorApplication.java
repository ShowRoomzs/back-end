package showroomz.domain.member.creator.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.market.type.SnsType;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "CREATOR_APPLICATION")
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreatorApplication extends BaseTimeEntity {

    public static final int REAPPLY_COOLDOWN_DAYS = 14;

    /** 반려 정보 보관 기간 — 반려 처리 + N일 뒤 배치가 파기한다(확정 정책 · 2026-11-10). */
    public static final int REJECTION_RETENTION_DAYS = 14;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "CREATOR_APPLICATION_ID")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "USER_ID", nullable = false)
    private Users user;

    @Enumerated(EnumType.STRING)
    @Column(name = "SNS_TYPE", nullable = false, length = 20)
    private SnsType snsType;

    @Column(name = "CHANNEL_URL", nullable = false, length = 512)
    private String channelUrl;

    @Column(name = "ACCOUNT_ID", nullable = false, length = 100)
    private String accountId;

    @Column(name = "FOLLOWER_COUNT")
    private Integer followerCount;

    @Column(name = "BUSINESS_EMAIL", length = 512)
    private String businessEmail;

    /** 신청 시 실명 (반려 시 파기) */
    @Column(name = "REAL_NAME", length = 64)
    private String realName;

    /** 신청 시 생년월일 YYYY-MM-DD (반려 시 파기) */
    @Column(name = "BIRTHDAY", length = 10)
    private String birthday;

    /** 신청 시 연락처 (반려 시 일방향 해시로 치환) */
    @Column(name = "PHONE_NUMBER", length = 128)
    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 20)
    private CreatorApplicationStatus status;

    @Column(name = "PROCESSED_AT")
    private LocalDateTime processedAt;

    @Column(name = "PROCESSOR_EMAIL", length = 512)
    private String processorEmail;

    @Column(name = "REJECT_REASON", length = 500)
    private String rejectReason;

    @Column(name = "REJECT_REASON_TYPE", length = 50)
    private String rejectReasonType;

    @Column(name = "REJECT_REASON_DETAIL", length = 1000)
    private String rejectReasonDetail;

    /** 반려 통지 메일 발송 성공 시각(58 계획 5-24) — 커밋 뒤 비동기 발송 결과를 따로 기록한다. */
    @Column(name = "NOTICE_MAIL_SENT_AT")
    private LocalDateTime noticeMailSentAt;

    @Column(name = "NOTICE_MAIL_FAILED_AT")
    private LocalDateTime noticeMailFailedAt;

    /** 반려 정보 파기 예정 — 반려 처리 + 14일(2026-11-10 · 즉시 파기에서 바뀌었다). */
    @Column(name = "personal_data_purge_due_at")
    private LocalDateTime personalDataPurgeDueAt;

    /** 반려 정보 파기 시각 — 비어 있으면 보관 중이다. */
    @Column(name = "personal_data_purged_at")
    private LocalDateTime personalDataPurgedAt;

    /**
     * 신청 때 받은 동의(통합 요청 C1) — 소비자 계정 동의({@code users} 동의 열)와 따로 둔다. 문서 id · 버전은 {@code terms_consent}
     * (context = CREATOR_APPLICATION · ref = 이 신청)에 있다. V236 이전 신청은 비어 있다. 반려 정보 파기 때 함께 지운다.
     */
    @Column(name = "agree_terms_of_service")
    private Boolean agreeTermsOfService;

    @Column(name = "agree_operation_policy")
    private Boolean agreeOperationPolicy;

    @Column(name = "agree_privacy_policy")
    private Boolean agreePrivacyPolicy;

    @Column(name = "agree_marketing")
    private Boolean agreeMarketing;

    public static CreatorApplication createApplication(
            Users user,
            SnsType snsType,
            String channelUrl,
            String accountId,
            Integer followerCount,
            String businessEmail,
            String realName,
            String birthday,
            String phoneNumber) {
        return CreatorApplication.builder()
                .user(user)
                .snsType(snsType)
                .channelUrl(channelUrl)
                .accountId(accountId)
                .followerCount(followerCount)
                .businessEmail(businessEmail)
                .realName(realName)
                .birthday(birthday)
                .phoneNumber(phoneNumber)
                .status(CreatorApplicationStatus.PENDING)
                .build();
    }

    /** 신청 동의 저장(통합 요청 C1) — 소비자 계정 동의 열은 건드리지 않는다. */
    public void recordAgreements(boolean termsOfService, boolean operationPolicy, boolean privacyPolicy, boolean marketing) {
        this.agreeTermsOfService = termsOfService;
        this.agreeOperationPolicy = operationPolicy;
        this.agreePrivacyPolicy = privacyPolicy;
        this.agreeMarketing = marketing;
    }

    /** 반려 통지 메일 결과 — 성공 true · 실패 false · 기록 없음 null(이 기록 이전 반려 · 업무 이메일 없음 · 발송 중). */
    public Boolean noticeSent() {
        if (noticeMailSentAt != null) {
            return true;
        }
        return noticeMailFailedAt != null ? false : null;
    }

    public void approve(String processorEmail) {
        this.status = CreatorApplicationStatus.APPROVED;
        this.processedAt = LocalDateTime.now();
        this.processorEmail = processorEmail;
    }

    public void reject(String rejectReasonType, String rejectReasonDetail, String rejectReason, String processorEmail) {
        this.status = CreatorApplicationStatus.REJECTED;
        this.rejectReasonType = rejectReasonType;
        this.rejectReasonDetail = rejectReasonDetail;
        this.rejectReason = rejectReason;
        this.processedAt = LocalDateTime.now();
        this.processorEmail = processorEmail;
        // 즉시 파기하지 않는다 — 14일 보관 뒤 배치가 파기한다(확정 정책 · 2026-11-10).
        this.personalDataPurgeDueAt = this.processedAt.plusDays(REJECTION_RETENTION_DAYS);
    }

    /**
     * 반려 정보 파기(보관 기간 경과 · 배치): 실명·생년월일·팔로워 수·업무용 이메일 · 신청 동의 삭제, 연락처는 일방향 해시만 보존
     */
    public void purgePersonalData(String phoneNumberHash, LocalDateTime now) {
        this.agreeTermsOfService = null;
        this.agreeOperationPolicy = null;
        this.agreePrivacyPolicy = null;
        this.agreeMarketing = null;
        this.realName = null;
        this.birthday = null;
        this.followerCount = null;
        this.businessEmail = null;
        this.phoneNumber = phoneNumberHash;
        this.personalDataPurgedAt = now;
    }

    public boolean isPersonalDataPurged() {
        return personalDataPurgedAt != null;
    }

    /** 반려 처리일 기준 재신청 가능 일시 (처리일 없으면 신청일 기준) */
    public LocalDateTime resolveReapplyAvailableAt() {
        LocalDateTime rejectedAt = processedAt != null ? processedAt : getCreatedAt();
        return rejectedAt.plusDays(REAPPLY_COOLDOWN_DAYS);
    }
}
