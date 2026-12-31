package showroomz.domain.order.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.order.type.ClaimOpenedBy;
import showroomz.domain.order.type.ClaimRejectLegalBasis;
import showroomz.domain.order.type.ClaimCancelReason;
import showroomz.domain.order.type.ClaimFeeBearer;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimRejectReason;
import showroomz.domain.order.type.ClaimResult;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.DeliveryCarrier;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 반품·교환 클레임 — 주문 항목 단위(35 설계서 1-1). 접수번호는 컬럼이 아니라 PK 의 표기다({@link #claimNumber()}).
 *
 * <p>상태 쓰기는 {@code OrderClaimRepository}의 조건부 UPDATE 로만 한다 — 엔티티에 전이 메서드를 두지 않는다(2절).
 * 주문·하위주문·마켓·소비자 id 는 비정규화다 — 타 브랜드 비노출과 앱 조회가 WHERE 한 줄이 된다.
 */
@Entity
@Table(name = "order_claim")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "claim_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "collection_id", nullable = false)
    private OrderClaimCollection collection;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delivery_group_id", nullable = false)
    private OrderDeliveryGroup deliveryGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_product_id", nullable = false)
    private OrderProduct orderProduct;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 16)
    private ClaimType type;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    /** 요청의 사본 — 브랜드 목록 필터가 클레임 행을 읽는다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 40)
    private ClaimReason reasonCode;

    @Column(name = "reason_detail", length = 1000)
    private String reasonDetail;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_bearer", nullable = false, length = 16)
    private ClaimFeeBearer feeBearer;

    @Column(name = "exchange_variant_id")
    private Long exchangeVariantId;

    @Column(name = "exchange_option_name", length = 255)
    private String exchangeOptionName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ClaimStatus status;

    /** 현재 상태 진입 시각 — 「경과」 열과 탭 기본 정렬의 기준. 모든 전이가 같이 쓴다. */
    @Column(name = "stage_entered_at", nullable = false)
    private LocalDateTime stageEnteredAt;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    /** 기한 ① — 신청 + N영업일. 발급 뒤 규칙이 바뀌어도 움직이지 않는다(귀책 판정값). */
    @Column(name = "collect_due_at", nullable = false)
    private LocalDateTime collectDueAt;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @Column(name = "received_by")
    private Long receivedBy;

    /** 기한 ② — 반품을 돌려받은 날 + N영업일(2026-11-10). 추적상 도착 때 발급, 도착 감지가 없으면 입고 확인 때 발급. */
    @Column(name = "inspect_due_at")
    private LocalDateTime inspectDueAt;

    @Column(name = "inspected_at")
    private LocalDateTime inspectedAt;

    @Column(name = "inspected_by")
    private Long inspectedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "reject_reason_code", length = 30)
    private ClaimRejectReason rejectReasonCode;

    /** 소비자에게 그대로 전달된다(약관 제20조③). */
    @Column(name = "reject_detail", length = 1000)
    private String rejectDetail;

    /** 재발송 사유의 판별자(NULL = 교환 재발송 · 값 = 거절 반송)이자 구매확정 보류 해제의 판별자다. */
    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    /** 미결제 고지 횟수 — {@code order_claim_notice}의 집계 캐시. */
    @Column(name = "notice_count", nullable = false)
    private Integer noticeCount = 0;

    /** 최종 고지 시각 — 보관 기한의 기산점. 보관 기한 자체는 저장하지 않는다(계산값). */
    @Column(name = "last_notice_at")
    private LocalDateTime lastNoticeAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "reship_carrier", length = 30)
    private DeliveryCarrier reshipCarrier;

    @Column(name = "reship_tracking_number", length = 50)
    private String reshipTrackingNumber;

    @Column(name = "reship_registered_at")
    private LocalDateTime reshipRegisteredAt;

    @Column(name = "reship_registered_by")
    private Long reshipRegisteredBy;

    @Column(name = "reship_last_tracking_at")
    private LocalDateTime reshipLastTrackingAt;

    @Column(name = "reship_delivered_at")
    private LocalDateTime reshipDeliveredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", length = 16)
    private ClaimResult result;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_reason", length = 20)
    private ClaimCancelReason cancelReason;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** 운영자가 집행한 확정액 — 예정액과 다를 수 있다. */
    @Column(name = "refunded_amount")
    private Integer refundedAmount;

    /** 거절 종결이 보관 기간 만료 후 폐기였을 때 — 반송 완료와 구분한다. */
    @Column(name = "disposed_at")
    private LocalDateTime disposedAt;

    // ── 검수 반려 6항목(1009 기획 수정본 5-b) — 사유 · 법적 근거 · 범위 · 귀책 변경 · 증빙 · 소비자 메시지 ─────────

    /** 법적 근거 — 반려 사유에서 정해진다(근거가 없는 사유는 null). 소비자에게 그대로 보인다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "reject_legal_basis", length = 20)
    private ClaimRejectLegalBasis rejectLegalBasis;

    /** 소비자에게 보내는 메시지 — 반려 상세(브랜드 · 어드민 내부용)와 따로 둔다. */
    @Column(name = "reject_consumer_message", length = 500)
    private String rejectConsumerMessage;

    /** 귀책 변경 — 브랜드 귀책으로 인정했다(반품 배송비 차감 환원 · 반려 재발송비 브랜드 부담). 어드민 06b 「귀책」 열. */
    @Column(name = "fault_changed_to_seller", nullable = false)
    private boolean faultChangedToSeller;

    /** 일부 반려로 갈라져 나온 행이면 원래 클레임 — 반려 수량만큼이 이 행이다. */
    @Column(name = "split_from_claim_id")
    private Long splitFromClaimId;

    /** 검수 기한 경과 자동 알림 횟수(1009 기획 수정본 8-4) — 미결제 고지(notice_count)와 다른 축이다. */
    @Column(name = "inspect_notice_count", nullable = false)
    private int inspectNoticeCount;

    @Column(name = "last_inspect_notice_at")
    private LocalDateTime lastInspectNoticeAt;

    // ── 개설 주체(1009 기획 수정본 8-1 B6) ─────────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(name = "opened_by", nullable = false, length = 16)
    private ClaimOpenedBy openedBy = ClaimOpenedBy.CONSUMER;

    /** 운영자 개설 사유 — 「구매확정 후 하자」. */
    @Column(name = "open_reason", length = 100)
    private String openReason;

    @Column(name = "opened_by_admin_id")
    private Long openedByAdminId;

    /** 하자 인지일 — 운영자 개설 클레임의 법정 청약철회 기한(인지 + 30일) 기산점(V184 · 46 수정계획 3-2). 입력이 없으면 null. */
    @Column(name = "defect_noticed_on")
    private LocalDate defectNoticedOn;

    /** 반려 이의 — 앱 「이의 제기」로 쓴 가장 최근 1:1 문의(V176 · 기획 §38-8 B-12 자동 연결). 이의가 없으면 null. */
    @Column(name = "dispute_inquiry_id")
    private Long disputeInquiryId;

    /** 가장 최근 이의 접수 시각. */
    @Column(name = "disputed_at")
    private LocalDateTime disputedAt;

    /** 마지막 고지 뒤 이의로 멈췄던 일수 — 다음 고지일 · 보관 기한에 더한다. 고지를 새로 보내면 0으로 돌아간다. */
    @Column(name = "dispute_paused_days", nullable = false)
    private int disputePausedDays;

    /** 이의 판정(68 계획 3-8 · AH-25) — ACCEPTED(받아들임) · REJECT_KEPT(반려 유지). 판정 전 · 이의 없음은 null. */
    @Column(name = "dispute_decision", length = 16)
    private String disputeDecision;

    /** 판정 사유 — 연결된 1:1 문의의 답변으로도 등록된다. 브랜드 상세에 「운영팀」 이름으로 보인다. */
    @Column(name = "dispute_decision_reason", length = 500)
    private String disputeDecisionReason;

    @Column(name = "dispute_decided_at")
    private LocalDateTime disputeDecidedAt;

    @Column(name = "dispute_decided_by")
    private Long disputeDecidedBy;

    @Builder
    public OrderClaim(OrderClaimCollection collection, Long orderId, OrderDeliveryGroup deliveryGroup,
                      OrderProduct orderProduct, Long marketId, Long userId, ClaimType type, Integer quantity,
                      ClaimReason reasonCode, String reasonDetail, ClaimFeeBearer feeBearer, Long exchangeVariantId,
                      String exchangeOptionName, ClaimStatus status, LocalDateTime requestedAt,
                      LocalDateTime collectDueAt) {
        this.collection = collection;
        this.orderId = orderId;
        this.deliveryGroup = deliveryGroup;
        this.orderProduct = orderProduct;
        this.marketId = marketId;
        this.userId = userId;
        this.type = type;
        this.quantity = quantity;
        this.reasonCode = reasonCode;
        this.reasonDetail = reasonDetail;
        this.feeBearer = feeBearer;
        this.exchangeVariantId = exchangeVariantId;
        this.exchangeOptionName = exchangeOptionName;
        this.status = status;
        this.stageEnteredAt = requestedAt;
        this.requestedAt = requestedAt;
        this.collectDueAt = collectDueAt;
        this.openedBy = ClaimOpenedBy.CONSUMER;
    }

    /** 운영자 개설 표시 — 신청 트랜잭션 안에서 저장 전에 단다. */
    public void markOpenedByOperator(Long adminId, String reason, LocalDate defectNoticedOn) {
        this.openedBy = ClaimOpenedBy.OPERATOR;
        this.openedByAdminId = adminId;
        this.openReason = reason;
        this.defectNoticedOn = defectNoticedOn;
    }

    /** 반려 이의 접수 — 소비자가 반려 보류 중에 「이의 제기」 문의를 썼다. 다시 쓰면 최근 문의로 바뀐다. */
    public void markDisputed(Long inquiryId, LocalDateTime now) {
        this.disputeInquiryId = inquiryId;
        this.disputedAt = now;
    }

    /** 이의 문의가 지워졌을 때 — 그 문의가 지금 걸린 이의일 때만 푼다. 풀었으면 true. */
    public boolean clearDispute(Long inquiryId) {
        if (inquiryId == null || !inquiryId.equals(this.disputeInquiryId)) {
            return false;
        }
        this.disputeInquiryId = null;
        this.disputedAt = null;
        return true;
    }

    /** 판정을 기다리는 이의가 걸려 있는가 — 이의가 있고 판정 전(AH-25 · 판정되면 멈춘 기한이 다시 흐른다). */
    public boolean isDisputeOpen() {
        return disputeInquiryId != null && disputeDecidedAt == null;
    }

    /**
     * 이의를 확인하는 동안 원래 상품을 보낼 수 없는가(68 계획 · AH-26) — 반려한 원래 상품의 재발송 대기만. 검수를 통과한 교환 재발송은 막지
     * 않는다.
     */
    public boolean isReshipHeldByDispute() {
        return rejectedAt != null && status == ClaimStatus.RESHIP_READY && isDisputeOpen();
    }

    /** 이의로 멈췄던 날수를 고지 간격 · 보관 기한에 더한다. */
    public void extendByDispute(int days) {
        this.disputePausedDays += days;
    }

    /** 이의 처리 중이라 재발송비 결제 · 고지 · 보관 기한이 멈췄는가 — 같은 박스의 다른 건에 걸린 이의도 함께 멈춘다. */
    public boolean isDeadlinePaused() {
        return status == ClaimStatus.REJECT_HOLD && collection.getDisputePausedAt() != null;
    }

    /** 운영자가 이의를 인용해 환불로 닫힌 반려인가 — 반려된 건이 환불로 끝나는 길은 인용뿐이다. */
    public boolean isDisputeAccepted() {
        return rejectedAt != null && status == ClaimStatus.COMPLETED && result == ClaimResult.REFUNDED;
    }

    /**
     * 일부 반려의 갈라진 행 — 원래 클레임과 같은 요청 · 같은 항목 · 같은 입고 정보로 반려 수량만큼 새로 만든다. 상태는 입고 확인
     * (검수 직전)이고, 곧바로 반려 판정을 받는다. 원래 행은 통과 수량만 남는다.
     */
    public static OrderClaim splitOf(OrderClaim origin, int quantity, LocalDateTime now) {
        OrderClaim split = new OrderClaim(origin.collection, origin.orderId, origin.deliveryGroup, origin.orderProduct,
                origin.marketId, origin.userId, origin.type, quantity, origin.reasonCode, origin.reasonDetail,
                origin.feeBearer, origin.exchangeVariantId, origin.exchangeOptionName, ClaimStatus.RECEIVED,
                origin.requestedAt, origin.collectDueAt);
        split.stageEnteredAt = now;
        split.receivedAt = origin.receivedAt;
        split.receivedBy = origin.receivedBy;
        split.inspectDueAt = origin.inspectDueAt;
        split.splitFromClaimId = origin.id;
        split.openedBy = origin.openedBy;
        split.openReason = origin.openReason;
        split.openedByAdminId = origin.openedByAdminId;
        return split;
    }

    /** 접수번호 — PK 의 표기일 뿐이다(발번 시퀀스도 UNIQUE 도 필요 없다). */
    public String claimNumber() {
        return "CLM-" + id;
    }

    /** 진행 중 — 수량을 점유하고 화면에 진행으로 보인다. */
    public boolean isOpen() {
        return status != ClaimStatus.COMPLETED;
    }

    /** 구매확정을 세우는가 — 진행 중이고 거절되지 않은 것. 거절 보류·거절 반송은 진행 중이지만 보류는 아니다. */
    public boolean blocksPurchaseConfirm() {
        return isOpen() && rejectedAt == null;
    }
}
