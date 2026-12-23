package showroomz.domain.order.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.order.type.ClaimChargeStatus;
import showroomz.domain.order.type.ClaimChargeType;

import java.time.LocalDateTime;

/**
 * 소비자 추가 결제(35 설계서 1-9 · 앱 클레임 설계서 1-5) — 클레임 때문에 내는 재발송 배송비. 배송비는 박스(요청)에 붙는다.
 * 한 요청에 미정산 {@code REJECT_RESHIP}은 1건까지다 — 같은 박스에서 두 항목이 거절되면 한 건에 합류한다.
 */
@Entity
@Table(name = "order_claim_charge")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class OrderClaimCharge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "charge_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "collection_id", nullable = false)
    private OrderClaimCollection collection;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private ClaimChargeType type;

    @Column(name = "amount", nullable = false)
    private Integer amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ClaimChargeStatus status;

    /** {@code REJECT_RESHIP}의 결제 기한 — 지나면 미결제 고지가 시작된다. */
    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Column(name = "paid_payment_id", length = 64)
    private String paidPaymentId;

    @Column(name = "settled_at")
    private LocalDateTime settledAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** 회수 운임을 합친다 — 전체 반려라 환불액에서 뺄 수 없는 착불 운임을 재발송비와 함께 받는다. 결제 기한을 발급하기 전에만 부른다. */
    public void addCollectFreight(int collectFreight) {
        this.amount += collectFreight;
    }

    public boolean isPending() {
        return status == ClaimChargeStatus.PENDING;
    }

    /** 이의로 멈췄던 날수만큼 결제 기한을 미룬다. */
    public void postponeDue(int days) {
        this.dueAt = dueAt.plusDays(days);
    }

    /** 정산 — 결제(PAID) · 환불액 차감(DEDUCTED) · 교환 선결제분 충당(COVERED) · 소멸(VOID). 요청 행을 잠근 뒤에만 부른다. */
    public void settle(ClaimChargeStatus status, String paymentId, LocalDateTime now) {
        this.status = status;
        this.paidPaymentId = paymentId;
        this.settledAt = now;
    }

    /** 결제 취소로 돌려줌 — 선결제한 교환 요청이 통째로 사라졌을 때. 결제 id 는 남긴다(무엇을 취소했는지). */
    public void refund(LocalDateTime now) {
        this.status = ClaimChargeStatus.REFUNDED;
        this.settledAt = now;
    }

    /** 결제 기한 발급 — 요청의 판정이 다 끝나 결제가 필요하다고 정해진 순간. */
    public void openForPayment(LocalDateTime dueAt) {
        this.dueAt = dueAt;
    }
}
