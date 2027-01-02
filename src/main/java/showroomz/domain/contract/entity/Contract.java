package showroomz.domain.contract.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.contract.type.ContractActorType;
import showroomz.domain.contract.type.ContractCancelRequestChannel;
import showroomz.domain.contract.type.ContractCancelRequester;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.SanctionHoldParty;
import showroomz.domain.contract.type.FixedFeeTrigger;
import showroomz.domain.contract.type.SecondaryUsePeriodType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 계약 본체 — 파트너센터·스튜디오·어드민 3서피스가 공유하는 하나의 객체(§25-0).
 *
 * <p>작성중 계약은 필수값이 전부 비어 있는 행이므로 대부분의 컬럼이 nullable이다(설계서 0-3).
 * 「필수」 판정은 DB가 아니라 검토 요청 전이 시점의 애플리케이션 검증이 한다.
 *
 * <p>상태 전이에 딸린 부수 필드는 이 클래스가 채우고, 전이 자체의 경합 차단은
 * 리포지토리의 조건부 UPDATE가 한다(설계서 3-3). 둘은 같은 트랜잭션 안에 있다.
 */
@Entity
@Table(name = "contract")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Contract extends BaseTimeEntity {

    /** 게시 유지 기간(표준 조항 v1.9 제8조) — 계약마다 고르지 않는다. */
    public static final int POST_RETENTION_DAYS = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "contract_id")
    private Long id;

    /** CTR-YYYYMMDD-NNN · 검토 요청 시점에 부여된다(설계서 1-7). 작성중에는 null이다. */
    @Column(name = "contract_number", length = 30, unique = true)
    private String contractNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "market_id", nullable = false)
    private Market market;

    /** 계약 상대 — 작성중엔 미선택 가능. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_id")
    private Creator creator;

    /** 작성 시점의 연결 근거 · 「스레드 열기」 딥링크의 출처. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "connection_id")
    private Connection connection;

    @Column(name = "title", length = 40)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ContractStatus status;

    @Column(name = "group_buy_start_at")
    private LocalDateTime groupBuyStartAt;

    @Column(name = "group_buy_end_at")
    private LocalDateTime groupBuyEndAt;

    @Column(name = "fixed_fee_amount")
    private Integer fixedFeeAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "fixed_fee_trigger", length = 32)
    private FixedFeeTrigger fixedFeeTrigger;

    /** 고지 확인 체크 시각 — boolean이 아니라 시각으로 받는다(설계서 1-1). */
    @Column(name = "fixed_fee_notice_agreed_at")
    private LocalDateTime fixedFeeNoticeAgreedAt;

    // fixed_fee_paid_at 컬럼은 매핑하지 않는다 — 지급 기록 폐기(수정요청 J-6) · 옛 값은 DB 에만 남긴다.

    @Column(name = "content_feed_count")
    private Integer contentFeedCount;

    @Column(name = "content_reels_count")
    private Integer contentReelsCount;

    @Column(name = "content_story_count")
    private Integer contentStoryCount;

    /** 게시 완료 기한 = 공구 종료일(한국 날짜) — 따로 받지 않고 기간과 함께 정한다(71 계획 3-5). 그 전에 서명한 계약은 적힌 날짜 그대로다. */
    @Column(name = "content_due_date")
    private LocalDate contentDueDate;

    @Column(name = "secondary_use_allowed")
    private Boolean secondaryUseAllowed;

    @Enumerated(EnumType.STRING)
    @Column(name = "secondary_use_period_type", length = 16)
    private SecondaryUsePeriodType secondaryUsePeriodType;

    @Column(name = "secondary_use_months")
    private Integer secondaryUseMonths;

    @Column(name = "brand_pre_review")
    private Boolean brandPreReview;

    @Column(name = "note", length = 500)
    private String note;

    /** 2차 활용 범위(제9조 표) — 불허면 null. 비어 있으면 계약서에 「따로 정하지 않음」(생성규격 §4-4). */
    @Column(name = "secondary_use_scope", length = 200)
    private String secondaryUseScope;

    /** 게시 유지 기간(일) — 늘 30이다(표준 조항 v1.9 제8조 · 71 계획 3-5). 그 전에 서명한 계약은 60 · 90이거나 null 일 수 있다. */
    @Column(name = "post_retention_days")
    private Integer postRetentionDays;

    /** 샘플 제공 여부(제12조 · ⓗ). 배포 전 계약은 null — 고른 적 없는 무상 제공 의무를 찍지 않는다(D14). */
    @Column(name = "sample_provided")
    private Boolean sampleProvided;

    /** 샘플 구성(40자) — 제공 안 함이면 null. */
    @Column(name = "sample_composition", length = 40)
    private String sampleComposition;

    /** 샘플 비용(원, 배송비 · 부가가치세 포함) — 0 무료 · 제공인데 null 이면 유료 금액을 아직 적지 않음. 정산에 넣지 않는다(결정 7-111). */
    @Column(name = "sample_fee")
    private Integer sampleFee;

    /** 「제안서에서 가져오기」의 근거 — 수락한 보낸 건(61 설계서 9절). 값은 사본에서 왔다. */
    @Column(name = "source_proposal_send_id")
    private Long sourceProposalSendId;

    /** 표준 조항 스냅샷 — 검토 요청 시 현행 버전으로 고정된다(설계서 1-6). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clause_version_id")
    private ContractClauseVersion clauseVersion;

    /** 통과된 경고 W1~W6 CSV(설계서 2-3). */
    @Column(name = "warning_flags", length = 128)
    private String warningFlags;

    @Column(name = "review_requested_at")
    private LocalDateTime reviewRequestedAt;

    @Column(name = "review_approved_at")
    private LocalDateTime reviewApprovedAt;

    @Column(name = "review_rejected_at")
    private LocalDateTime reviewRejectedAt;

    @Column(name = "reject_reason_code", length = 64)
    private String rejectReasonCode;

    @Column(name = "reject_reason_detail", length = 1000)
    private String rejectReasonDetail;

    @Column(name = "signature_requested_at")
    private LocalDateTime signatureRequestedAt;

    /** 만료 판단의 유일한 기준(§25-3). 스케줄러가 아니라 어드민이 본다. */
    @Column(name = "signature_deadline_at")
    private LocalDateTime signatureDeadlineAt;

    @Column(name = "brand_signed_at")
    private LocalDateTime brandSignedAt;

    @Column(name = "creator_signed_at")
    private LocalDateTime creatorSignedAt;

    /** 서명 값이 사람 손으로 들어오므로 「언제 기준」인지를 함께 보관한다(§25-3 #2). */
    @Column(name = "signature_as_of")
    private LocalDateTime signatureAsOf;

    @Column(name = "creator_viewed_at")
    private LocalDateTime creatorViewedAt;

    /** 공구 생성 처리 시각 — 운영자가 [공구 생성]을 누른 때. 계약 성립 시각은 {@link #establishedAt}(1021 기-05). */
    @Column(name = "concluded_at")
    private LocalDateTime concludedAt;

    /** 계약 성립 = 양측 서명 완료 시각(나중 서명) — 1021 결정 노트 기-05 【잠정】. 서명이 하나라도 비면 null. */
    @Column(name = "established_at")
    private LocalDateTime establishedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "close_actor_type", length = 16)
    private ContractActorType closeActorType;

    @Column(name = "close_reason_code", length = 64)
    private String closeReasonCode;

    @Column(name = "close_reason_memo", length = 1000)
    private String closeReasonMemo;

    /** 운영자 [계약 취소]의 요청자 — 운영자가 기록한다. {@code ADMIN}은 직권. 기록 도입 이전 취소 건은 NULL(28-1 수정계획 1). */
    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_requester_type", length = 16)
    private ContractActorType cancelRequesterType;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_request_channel", length = 16)
    private ContractCancelRequestChannel cancelRequestChannel;

    @Column(name = "cancel_requested_at")
    private LocalDateTime cancelRequestedAt;

    /** 직권 취소 결과 카드가 등록된 운영팀 채널(36 설계 1-4) — 요청 경로가 스레드가 아니면 NULL. */
    @Column(name = "cancel_request_thread_id")
    private Long cancelRequestThreadId;

    /** 계약 1건 = 공구 1건. 공구 생성 게이트가 이 값의 NULL 여부로 중복을 막는다(설계서 1-8). */
    @Column(name = "group_buy_id")
    private Long groupBuyId;

    /** 재작성 출처 — 작성 화면 상단이 출처를 밝힌다(§26-5). */
    @Column(name = "source_contract_id")
    private Long sourceContractId;

    /**
     * 브랜드의 마지막 임시저장(PUT) 시각. {@code modifiedAt}은 어드민 반려·서명 반영에도 갱신되므로
     * 「마지막 저장」으로 쓸 수 없다. 버전 증가와 같은 조건부 UPDATE가 찍는다.
     */
    @Column(name = "last_saved_at")
    private LocalDateTime lastSavedAt;

    /**
     * 브랜드 삭제 시각 — 행은 남긴다. 검토 반려 계약은 계약번호·어드민 반려 이력·제출본 PDF를
     * 이미 가지고 있어 지우면 운영 기록이 함께 사라진다. 채워진 계약은 파트너센터·어드민 어디에도 보이지 않는다.
     */
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    /**
     * 당사자 정지로 보류가 시작된 시각(1017 설계서 8-4) — 이 동안 운영자는 검토 · 체결을 진행하지 않고(409), {@code SIGNING} 계약의
     * 서명 기한이 멈춘다. 보류가 끝나면 멈춘 만큼 기한을 뒤로 민다. 값은 bulk UPDATE 로만 바꾼다(버전을 올리지 않는다).
     */
    @Column(name = "sanction_hold_since")
    private LocalDateTime sanctionHoldSince;

    @Enumerated(EnumType.STRING)
    @Column(name = "sanction_hold_party", length = 16)
    private SanctionHoldParty sanctionHoldParty;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    /** 배열 index를 sort_order로 쓰는 전체 교체(PUT 시맨틱) 대상이다(설계서 4-2). */
    @OneToMany(mappedBy = "contract", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<ContractItem> items = new ArrayList<>();

    /** 빈 초안. 스레드 경유 진입이면 상대가 여기서 고정되고 이후 변경이 거부된다(§25-5-1). */
    public static Contract createDraft(Market market, Creator creator, Connection connection) {
        return Contract.builder()
                .market(market)
                .creator(creator)
                .connection(connection)
                .status(ContractStatus.DRAFT)
                .secondaryUseAllowed(true)
                .secondaryUsePeriodType(SecondaryUsePeriodType.FIXED)
                .secondaryUseMonths(12)
                .brandPreReview(false)
                .items(new ArrayList<>())
                .build();
    }

    public boolean isOwnedBy(Long marketId) {
        return market != null && market.getId().equals(marketId);
    }

    public boolean isEditable() {
        return status.isEditable();
    }

    public boolean isDeletable() {
        return status.isDeletable();
    }

    /** 제안서에서 가져온 근거를 남긴다(61 설계서 9-1) — 마지막으로 가져온 건. */
    public void markImportedFrom(Long proposalSendId) {
        this.sourceProposalSendId = proposalSendId;
    }

    /** 스레드 경유로 상대가 고정된 계약인지 — 고정된 상대는 PUT에서 바꿀 수 없다(§25-5-1). */
    public boolean isCounterpartyFixed() {
        return connection != null;
    }

    public void changeCounterparty(Creator creator, Connection connection) {
        this.creator = creator;
        this.connection = connection;
    }

    public void replaceItems(List<ContractItem> newItems) {
        this.items.clear();
        for (int i = 0; i < newItems.size(); i++) {
            ContractItem item = newItems.get(i);
            item.attachTo(this, i);
            this.items.add(item);
        }
    }

    /**
     * 재작성 출처를 남긴다(§26-5). 계약번호·상태·서명 이력·경고는 승계하지 않는다 —
     * 승계 대상은 {@code updateTerms}로 옮겨 담은 조건뿐이다.
     */
    public void markDuplicatedFrom(Long sourceContractId) {
        this.sourceContractId = sourceContractId;
    }

    /** 임시저장 — 부분 저장을 허용하고 형식 위반만 막는다(설계서 0-3). 원고료가 0원이면 지급 시점은 버린다(71 계획 3-5). */
    public void updateTerms(String title,
                            LocalDateTime groupBuyStartAt, LocalDateTime groupBuyEndAt,
                            Integer fixedFeeAmount, FixedFeeTrigger fixedFeeTrigger,
                            LocalDateTime fixedFeeNoticeAgreedAt,
                            Integer contentFeedCount, Integer contentReelsCount, Integer contentStoryCount,
                            Boolean secondaryUseAllowed, SecondaryUsePeriodType secondaryUsePeriodType,
                            Integer secondaryUseMonths, Boolean brandPreReview, String note) {
        this.title = title;
        this.groupBuyStartAt = groupBuyStartAt;
        this.groupBuyEndAt = endOfMinute(groupBuyEndAt);
        this.fixedFeeAmount = fixedFeeAmount;
        this.fixedFeeTrigger = fixedFeeAmount != null && fixedFeeAmount == 0 ? null : fixedFeeTrigger;
        this.fixedFeeNoticeAgreedAt = fixedFeeNoticeAgreedAt;
        this.contentFeedCount = contentFeedCount;
        this.contentReelsCount = contentReelsCount;
        this.contentStoryCount = contentStoryCount;
        this.contentDueDate = groupBuyEndAt == null ? null : KstDates.toKstDate(groupBuyEndAt);
        this.secondaryUseAllowed = secondaryUseAllowed;
        this.secondaryUsePeriodType = secondaryUsePeriodType;
        this.secondaryUseMonths = secondaryUseMonths;
        this.brandPreReview = brandPreReview;
        this.note = note;
    }

    /**
     * 종료 시각이 HH:59면 그 분의 마지막 초(HH:59:59)로 맞춘다 — 「그 초까지 결제 완료된 주문 포함」(수정요청 K-2).
     * 분은 UTC · KST가 같으므로 저장 시각(UTC) 그대로 본다. 다른 분 값은 손대지 않는다.
     */
    static LocalDateTime endOfMinute(LocalDateTime endAt) {
        if (endAt == null || endAt.getMinute() != 59) {
            return endAt;
        }
        return endAt.withSecond(59).withNano(0);
    }

    /**
     * 계약서 새 칸(제12조 샘플 · 제9조 범위). 임시저장이라 비워 둘 수 있다. 게시 유지 기간은 받지 않고 30일로 적는다.
     * 샘플 「제공 안 함」이면 구성 · 비용을, 2차 활용 불허면 범위를 지운다 — 계약서가 「—」로 찍는 값이라 남겨 둘 이유가 없다.
     */
    public void updateAgreementTerms(Boolean sampleProvided, String sampleComposition,
                                     Integer sampleFee, String secondaryUseScope) {
        this.postRetentionDays = POST_RETENTION_DAYS;
        this.sampleProvided = sampleProvided;
        this.sampleComposition = Boolean.FALSE.equals(sampleProvided) ? null : sampleComposition;
        this.sampleFee = Boolean.TRUE.equals(sampleProvided) ? sampleFee : null;
        this.secondaryUseScope = Boolean.FALSE.equals(this.secondaryUseAllowed) ? null : secondaryUseScope;
    }

    // ── 상태 전이에 딸린 부수 필드 ────────────────────────────────────────────

    /** 검토 요청 — 계약번호 부여·조항 버전 고정·경고 저장이 전이와 같은 트랜잭션에서 일어난다. */
    public void applyReviewRequested(String contractNumber, ContractClauseVersion clauseVersion,
                                     String warningFlags, LocalDateTime now) {
        if (this.contractNumber == null) {
            this.contractNumber = contractNumber;
        }
        this.clauseVersion = clauseVersion;
        this.warningFlags = warningFlags;
        this.reviewRequestedAt = now;
        this.reviewRejectedAt = null;
        this.rejectReasonCode = null;
        this.rejectReasonDetail = null;
        this.status = ContractStatus.REVIEW_PENDING;
    }

    /**
     * 검토 요청 취소 — 작성중으로 되돌린다. 종결이 아니고 사유도 받지 않는다(설계서 3-2).
     *
     * <p>계약번호는 반납하지 않는다. 이미 어드민 큐·통지에 나간 번호를 재사용하면
     * 같은 번호가 서로 다른 계약을 가리키게 된다.
     */
    public void applyReviewRequestCanceled() {
        this.reviewRequestedAt = null;
        this.status = ContractStatus.DRAFT;
    }

    /**
     * 운영자의 [계약 취소] — 서명 요청 발송 이후 체결 전 구간. 항상 종결이다.
     * 브랜드에게는 계약 취소가 없다(발송 전 되돌림은 [요청 취소]뿐).
     */
    public void applyCanceledByAdmin(String reasonCode, String memo, ContractCancelRequester requester,
                                     LocalDateTime now) {
        this.closedAt = now;
        this.closeActorType = ContractActorType.ADMIN;
        this.closeReasonCode = reasonCode;
        this.closeReasonMemo = memo;
        this.cancelRequesterType = requester.type();
        this.cancelRequestChannel = requester.channel();
        this.cancelRequestedAt = requester.requestedAt();
        this.status = ContractStatus.CANCELED;
    }

    /** 취소 결과 카드를 붙인 채널 — 요청자에서 서버가 유도한 값이다. 운영자가 고르지 않는다(36 설계 6절). */
    public void recordCancelRequestThread(Long threadId) {
        this.cancelRequestThreadId = threadId;
    }

    /** 1개당 금액으로 적은 계약(조항 1.9부터)인가 — %로 서명한 계약은 서명한 조건 그대로 읽는다. */
    public boolean isUnitRewardContract() {
        return !items.isEmpty() && items.stream().allMatch(item -> item.getRewardRate() == null);
    }

    public boolean hasFixedFee() {
        return fixedFeeAmount != null && fixedFeeAmount > 0;
    }

    public void approveReview(LocalDateTime requestedAt, LocalDateTime deadlineAt, LocalDateTime now) {
        status = ContractStatus.SIGNING;
        reviewApprovedAt = now;
        signatureRequestedAt = requestedAt;
        signatureDeadlineAt = deadlineAt;
    }

    public void rejectReview(String code, String detail, LocalDateTime now) {
        status = ContractStatus.REVIEW_REJECTED;
        reviewRejectedAt = now;
        rejectReasonCode = code;
        rejectReasonDetail = detail;
    }

    public void updateSignatures(LocalDateTime brand, LocalDateTime creator, LocalDateTime now) {
        brandSignedAt = brand;
        creatorSignedAt = creator;
        signatureAsOf = now;
        boolean both = brand != null && creator != null;
        status = both ? ContractStatus.CONCLUSION_PENDING : ContractStatus.SIGNING;
        // 계약 성립 = 양측 서명 완료(1021 기-05). 서명을 되돌리면 성립도 거둔다(운영자 정정).
        establishedAt = both ? (brand.isAfter(creator) ? brand : creator) : null;
    }

    /**
     * 해지(1021 설계서 1-4) — 성립 뒤 · 공구 오픈 전 종결. 종결 열은 취소 · 만료와 같은 자리를 쓴다.
     *
     * @param reasonCode {@code ContractTerminationReasonCode} 이름
     * @param explanation 양측에 전달하는 설명
     */
    public void terminate(String reasonCode, String explanation, LocalDateTime now) {
        status = ContractStatus.TERMINATED;
        closedAt = now;
        closeActorType = ContractActorType.ADMIN;
        closeReasonCode = reasonCode;
        closeReasonMemo = explanation;
    }

    public void conclude(LocalDateTime now) {
        status = ContractStatus.CONCLUDED;
        concludedAt = now;
    }

    /**
     * 체결을 완성한 서명 — 양측 중 나중에 서명한 쪽. 서명 순서가 브랜드 → 인플루언서라 같은 시각이면 인플루언서로 본다.
     * 서명 시각이 하나라도 비면 null.
     */
    public ContractActorType lastSigner() {
        if (brandSignedAt == null || creatorSignedAt == null) {
            return null;
        }
        return brandSignedAt.isAfter(creatorSignedAt) ? ContractActorType.SELLER : ContractActorType.CREATOR;
    }

    /**
     * 공구 생성 게이트({@code ContractRepository.assignGroupBuy})가 DB에 쓴 값을 엔티티에도 반영한다.
     * 게이트 자체는 조건부 UPDATE가 막는다 — 이 메서드는 같은 트랜잭션의 응답이 새 값을 읽게 할 뿐이다.
     */
    public void linkGroupBuy(Long groupBuyId) {
        this.groupBuyId = groupBuyId;
    }

    public void expire(LocalDateTime now) {
        expire(now, ContractActorType.ADMIN);
    }

    /** 서명 기한 경과 불성립(2026-11-10) — 시스템이 닫으면 {@code SYSTEM}. */
    public void expire(LocalDateTime now, ContractActorType actorType) {
        status = ContractStatus.EXPIRED;
        closedAt = now;
        closeActorType = actorType;
        closeReasonCode = null;
        closeReasonMemo = null;
    }

    /** 서명 기한이 지났는가 — 정지 보류 중에는 기한이 멈춰 있어 지나지 않은 것으로 본다(8-4). */
    public boolean isSignatureDeadlinePassed(LocalDateTime now) {
        return !isHeldBySanction() && signatureDeadlineAt != null && signatureDeadlineAt.isBefore(now);
    }

    /**
     * 공구 기간(일수) — 시작·종료 「일자」 기준의 양끝 포함 계산이다.
     * 화면의 「(17일)」과 하드 검증 H4(3~30일)가 같은 값을 봐야 하므로 한 곳에 둔다.
     */
    public Integer periodDays() {
        if (groupBuyStartAt == null || groupBuyEndAt == null) {
            return null;
        }
        return (int) ChronoUnit.DAYS.between(KstDates.toKstDate(groupBuyStartAt), KstDates.toKstDate(groupBuyEndAt)) + 1;
    }

    public int totalContentCount() {
        return nullToZero(contentFeedCount) + nullToZero(contentReelsCount) + nullToZero(contentStoryCount);
    }

    /** 지급 의무 소멸 — 종결 3종에서 화면이 바뀌는 근거(설계서 4-5 obligationAlive). */
    public boolean isObligationAlive() {
        return status != ContractStatus.DECLINED
                && status != ContractStatus.EXPIRED
                && status != ContractStatus.CANCELED
                && status != ContractStatus.TERMINATED;
    }

    private static int nullToZero(Integer value) {
        return value == null ? 0 : value;
    }

    /** 당사자 정지로 보류 중인가 — 서명 기한이 멈춰 있고 운영자 검토 · 체결이 막힌다. */
    public boolean isHeldBySanction() {
        return sanctionHoldSince != null;
    }
}
