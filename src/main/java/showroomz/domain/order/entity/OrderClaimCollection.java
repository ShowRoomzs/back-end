package showroomz.domain.order.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.order.type.ClaimFeeBearer;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.DeliveryCarrier;

import java.time.LocalDateTime;

/**
 * 클레임 요청(= 한 박스 · 35 설계서 1-4 · 앱 클레임 설계서 1-2) — 사유 · 회수 송장 · 수취 주소 · 배송비는 요청에 하나다.
 * 상태와 검수 판정은 항목({@link OrderClaim})에 있다. 한 묶음은 한 하위주문 안의 항목들이다.
 */
@Entity
@Table(name = "order_claim_collection",
        uniqueConstraints = @UniqueConstraint(name = "uk_order_claim_collection_idempotency",
                columnNames = {"user_id", "idempotency_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderClaimCollection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "collection_id")
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delivery_group_id", nullable = false)
    private OrderDeliveryGroup deliveryGroup;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 16)
    private ClaimType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 40)
    private ClaimReason reasonCode;

    @Column(name = "reason_detail", length = 1000)
    private String reasonDetail;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_bearer", nullable = false, length = 16)
    private ClaimFeeBearer feeBearer;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    // ── 회수 송장 — 소비자 입력. 브랜드 API 는 읽기만 ──

    @Enumerated(EnumType.STRING)
    @Column(name = "carrier", length = 30)
    private DeliveryCarrier carrier;

    @Column(name = "tracking_number", length = 50)
    private String trackingNumber;

    /** 입력 시각 = 회수 중 전환. 정정으로 바뀌지 않는다. */
    @Column(name = "invoice_registered_at")
    private LocalDateTime invoiceRegisteredAt;

    /** 회수 송장 등록 기한 — 지나면 자동 취소(전이 #14). 수정 기한도 같다. */
    @Column(name = "invoice_due_at", nullable = false)
    private LocalDateTime invoiceDueAt;

    @Column(name = "last_tracking_at")
    private LocalDateTime lastTrackingAt;

    @Column(name = "last_tracking_label", length = 100)
    private String lastTrackingLabel;

    /** 추적상 브랜드 도착 — 입고 확인과 따로 저장한다(기산점 미결 §35-9 A-5). */
    @Column(name = "arrived_at")
    private LocalDateTime arrivedAt;

    // ── 반품 수취 주소 스냅샷 — 신청 시점의 마켓 출고지 ──

    @Column(name = "return_recipient", length = 64)
    private String returnRecipient;

    @Column(name = "return_contact", length = 20)
    private String returnContact;

    @Column(name = "return_address", length = 255)
    private String returnAddress;

    @Column(name = "return_detail_address", length = 255)
    private String returnDetailAddress;

    /** 최초 배송비 차감액(무료배송 주문) — 하위주문당 한 번. 고객 귀책 반품만, 아니면 0. 판정이 끝나면 실제로 뺀 금액이다. */
    @Column(name = "return_deduction", nullable = false)
    private Integer returnDeduction;

    /** 반품 배송비 차감액(고정 금액 + 권역 추가비 · 요청 W) — 박스마다 한 번. 고정 금액 도입 전 주문이면 0. */
    @Column(name = "return_fee_deduction", nullable = false)
    private Integer returnFeeDeduction = 0;

    /** 하위주문이 전부 취소 · 반품돼 돌려준 최초 결제 배송비(기준서 8-5) — 브랜드 정산의 배송비 가산에서 뺀다. */
    @Column(name = "paid_fee_refund", nullable = false)
    private Integer paidFeeRefund = 0;

    // ── 재발송 수취지 스냅샷 — 교환 새 상품 · 반려 상품이 가는 곳. 기본은 원 주문 배송지 ──

    @Column(name = "reship_recipient", length = 64)
    private String reshipRecipient;

    @Column(name = "reship_phone", length = 20)
    private String reshipPhone;

    @Column(name = "reship_zip_code", length = 10)
    private String reshipZipCode;

    @Column(name = "reship_address", length = 255)
    private String reshipAddress;

    @Column(name = "reship_detail_address", length = 255)
    private String reshipDetailAddress;

    @Column(name = "reship_memo", length = 255)
    private String reshipMemo;

    /** 요청의 판정이 다 끝난 순간 확정되는 환불액. */
    @Column(name = "refund_amount")
    private Integer refundAmount;

    @Column(name = "finalized_at")
    private LocalDateTime finalizedAt;

    /** 반려 이의 처리 중이라 재발송비 결제 기한 · 고지 · 보관 기한을 멈춘 시각(1220 수정계획 4-2) — 아니면 null. */
    @Column(name = "dispute_paused_at")
    private LocalDateTime disputePausedAt;

    /** 검수 판정 요약(1021 기-17) — 통과 · 사유 번복 · 반려. */
    @Enumerated(EnumType.STRING)
    @Column(name = "inspection_result", length = 24)
    private showroomz.domain.order.type.ClaimInspectionResult inspectionResult;

    /** 사유 번복 판정 근거(소비자 전달). */
    @Column(name = "inspection_note", length = 1000)
    private String inspectionNote;

    /** 택배 도착 후 N영업일 자동 입고(1021 기-17) — 2026-11-10 폐지. 이전 행의 기록이다. */
    @Column(name = "auto_received", nullable = false)
    private boolean autoReceived;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Builder
    public OrderClaimCollection(Long orderId, OrderDeliveryGroup deliveryGroup, Long marketId, Long userId,
                                ClaimType type, ClaimReason reasonCode, String reasonDetail, ClaimFeeBearer feeBearer,
                                String idempotencyKey, LocalDateTime invoiceDueAt, String returnRecipient,
                                String returnContact, String returnAddress, String returnDetailAddress,
                                Integer returnDeduction, Integer returnFeeDeduction, String reshipRecipient, String reshipPhone,
                                String reshipZipCode, String reshipAddress, String reshipDetailAddress,
                                String reshipMemo, LocalDateTime createdAt) {
        this.orderId = orderId;
        this.deliveryGroup = deliveryGroup;
        this.marketId = marketId;
        this.userId = userId;
        this.type = type;
        this.reasonCode = reasonCode;
        this.reasonDetail = reasonDetail;
        this.feeBearer = feeBearer;
        this.idempotencyKey = idempotencyKey;
        this.invoiceDueAt = invoiceDueAt;
        this.returnRecipient = returnRecipient;
        this.returnContact = returnContact;
        this.returnAddress = returnAddress;
        this.returnDetailAddress = returnDetailAddress;
        this.returnDeduction = returnDeduction != null ? returnDeduction : 0;
        this.returnFeeDeduction = returnFeeDeduction != null ? returnFeeDeduction : 0;
        this.reshipRecipient = reshipRecipient;
        this.reshipPhone = reshipPhone;
        this.reshipZipCode = reshipZipCode;
        this.reshipAddress = reshipAddress;
        this.reshipDetailAddress = reshipDetailAddress;
        this.reshipMemo = reshipMemo;
        this.createdAt = createdAt;
    }

    /** 교환받을 배송지 변경 — 고른 배송지의 값을 복사한다(스냅샷). 바꿀 수 있는 단계인지는 호출자가 본다. */
    public void changeReshipAddress(String recipient, String phone, String zipCode, String address,
                                    String detailAddress, String memo) {
        this.reshipRecipient = recipient;
        this.reshipPhone = phone;
        this.reshipZipCode = zipCode;
        this.reshipAddress = address;
        this.reshipDetailAddress = detailAddress;
        this.reshipMemo = memo;
    }

    public boolean isFinalized() {
        return finalizedAt != null;
    }

    /** 판정 종료 — 그 요청의 클레임이 전부 검수 판정을 받았다. 환불할 것이 없으면(전체 반려 · 교환) 환불액은 null. */
    /**
     * 검수에서 브랜드 귀책으로 인정(1009 기획 수정본 5-b 귀책 변경) — 반품 배송비 차감을 돌려주고 반려 재발송비를 브랜드가 진다.
     * 판정 종료 전에만 의미가 있다(환불액은 종료 때 이 값으로 계산한다).
     */
    public void acceptSellerFault() {
        this.feeBearer = ClaimFeeBearer.SELLER;
        this.returnDeduction = 0;
        this.returnFeeDeduction = 0;
    }

    /** 환불액에서 빼는 배송비 합 — 최초 배송비 + 반품 배송비. */
    public int totalDeduction() {
        return returnDeduction + returnFeeDeduction;
    }

    /**
     * 판정 종료 — 차감액을 <b>실제로 뺄 수 있는 금액</b>으로 맞춘다. 환불할 상품이 없으면(전체 반려) 0이다. 이 값이 그대로 브랜드 정산에
     * 가산되므로, 소비자에게서 빼지 못한 금액이 남으면 안 된다.
     */
    public void settleDeductions(long deductible) {
        long available = Math.max(0, deductible);
        this.returnFeeDeduction = (int) Math.min(returnFeeDeduction, available);
        this.returnDeduction = (int) Math.min(returnDeduction, available - returnFeeDeduction);
    }

    /** 최초 결제 배송비를 돌려준다 — 하위주문당 한 번. */
    public void refundPaidFee(int amount) {
        this.paidFeeRefund = amount;
    }

    /** 사유 번복(1021 기-17) — 귀책을 소비자로 돌리고 최초 배송비 차감을 다시 판정한 값으로 둔다. */
    public void overturnToConsumer(int returnDeduction) {
        this.feeBearer = ClaimFeeBearer.CONSUMER;
        this.returnDeduction = returnDeduction;
    }

    public void recordInspectionResult(showroomz.domain.order.type.ClaimInspectionResult result) {
        // 일부 반려 · 사유 번복이 먼저 적혔으면 통과로 덮지 않는다.
        if (this.inspectionResult == null || result != showroomz.domain.order.type.ClaimInspectionResult.PASSED) {
            this.inspectionResult = result;
        }
    }

    /** 사유 번복 판정 근거 — 소비자에게 그대로 보인다. */
    public void recordOverturnExplanation(String explanation) {
        this.inspectionNote = explanation;
    }

    public void markAutoReceived() {
        this.autoReceived = true;
    }

    public void finalizeWith(Integer refundAmount, LocalDateTime now) {
        this.refundAmount = refundAmount;
        this.finalizedAt = now;
        if (disputePausedAt != null) {
            // 결제 기한은 지금 생긴다 — 멈춤도 지금부터 센다.
            this.disputePausedAt = now;
        }
    }

    /** 이의 접수 — 이미 멈췄으면 처음 시각을 지킨다. */
    public void pauseForDispute(LocalDateTime now) {
        if (disputePausedAt == null) {
            disputePausedAt = now;
        }
    }

    public void resumeFromDispute() {
        disputePausedAt = null;
    }

    /** 운영자가 집행한 금액으로 환불액을 확정한다 — 예정액과 다를 수 있다. */
    public void confirmRefund(int refundedAmount) {
        this.refundAmount = refundedAmount;
    }

    public boolean isOwnedBy(Long userId) {
        return this.userId.equals(userId);
    }

    public boolean hasInvoice() {
        return carrier != null && trackingNumber != null;
    }

    /** 회수 송장 입력 — 묶음을 회수 중으로 옮기는 전이(#2)는 호출자가 같은 트랜잭션에서 한다. */
    public void registerInvoice(DeliveryCarrier carrier, String trackingNumber, LocalDateTime now) {
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
        this.invoiceRegisteredAt = now;
    }

    /** 오입력 정정 — 입력 시각은 유지하고 추적 값만 리셋한다(새 송장의 이력이 0건부터 다시 쌓인다). */
    public void updateInvoice(DeliveryCarrier carrier, String trackingNumber) {
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
        this.lastTrackingAt = null;
        this.lastTrackingLabel = null;
    }
}
