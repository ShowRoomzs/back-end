package showroomz.domain.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.TrackingAlert;

import java.time.LocalDateTime;

/**
 * 송장 한 장(68 계획 3-6 · AH-15 · 결정 7-27 · 7-28) — 하위주문 아래에 여러 장을 두고, 주문 항목이 송장 하나를 가리킨다
 * ({@code order_product.shipment_id}). 같은 하위주문의 두 항목이 같은 송장번호면 한 장으로 묶는다(한 상자 · 요청서 9번).
 *
 * <p>하위주문의 상태는 가장 늦은 항목을 따른다 — 보내지 않은 항목이 있으면 상품준비중, 모두 보내면 배송중, 모두 도착하면 배송완료.
 * 하위주문의 {@code carrier} · {@code tracking_number} 는 <b>대표 송장</b>(가장 늦게 등록한 송장)으로 채워 옛 응답 · 추적 배치가 그대로
 * 돈다. 대표가 아닌 송장은 {@code OrderShipmentTrackingService} 가 따로 추적한다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "order_shipment", indexes = {
        @Index(name = "idx_order_shipment_group", columnList = "delivery_group_id"),
        @Index(name = "idx_order_shipment_invoice", columnList = "carrier, tracking_number")})
public class OrderShipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "shipment_id")
    private Long id;

    @Column(name = "delivery_group_id", nullable = false)
    private Long deliveryGroupId;

    @Enumerated(EnumType.STRING)
    @Column(name = "carrier", nullable = false, length = 30)
    private DeliveryCarrier carrier;

    @Column(name = "tracking_number", nullable = false, length = 50)
    private String trackingNumber;

    /** 이 송장을 등록한 시각 — 송장 수정으로 바뀌지 않는다(발송기한 판정값). */
    @Column(name = "shipped_at", nullable = false)
    private LocalDateTime shippedAt;

    @Column(name = "picked_up_at")
    private LocalDateTime pickedUpAt;

    @Column(name = "last_tracking_at")
    private LocalDateTime lastTrackingAt;

    /** 마지막 스캔 위치 — 연동 업체 원문. */
    @Column(name = "last_location", length = 100)
    private String lastLocation;

    @Enumerated(EnumType.STRING)
    @Column(name = "tracking_alert", length = 30)
    private TrackingAlert trackingAlert;

    @Column(name = "return_detected_at")
    private LocalDateTime returnDetectedAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    /** 운영자가 배송완료일을 고친 시각 · 처리자(어드민 06a B3 · 송장마다). */
    @Column(name = "delivered_at_corrected_at")
    private LocalDateTime deliveredAtCorrectedAt;

    @Column(name = "delivered_at_corrected_by")
    private Long deliveredAtCorrectedBy;

    /** 조회 멈춤 소비자 선택(요청서 7번) — 송장이 여러 장인 하위주문만 여기 남긴다. 한 장이면 하위주문의 칸을 쓴다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "stall_choice", length = 16)
    private showroomz.domain.order.type.StallChoice stallChoice;

    @Column(name = "stall_choice_at")
    private LocalDateTime stallChoiceAt;

    @Column(name = "stall_choice_open_at")
    private LocalDateTime stallChoiceOpenAt;

    /** 반송 완료 시각 — 그 송장의 항목만 환불하고 다시 추적하지 않는다(요청서 13번). */
    @Column(name = "return_completed_at")
    private LocalDateTime returnCompletedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static OrderShipment register(Long deliveryGroupId, DeliveryCarrier carrier, String trackingNumber,
                                         LocalDateTime now) {
        OrderShipment shipment = new OrderShipment();
        shipment.deliveryGroupId = deliveryGroupId;
        shipment.carrier = carrier;
        shipment.trackingNumber = trackingNumber;
        shipment.shippedAt = now;
        shipment.createdAt = now;
        return shipment;
    }

    public boolean isDelivered() {
        return deliveredAt != null;
    }

    public boolean isInvoice(DeliveryCarrier carrier, String trackingNumber) {
        return this.carrier == carrier && this.trackingNumber.equals(trackingNumber);
    }

    /** 송장 수정 — 등록 시각은 그대로 두고 추적 값만 지운다(새 송장 기준으로 다시 판정). */
    public void changeInvoice(DeliveryCarrier carrier, String trackingNumber) {
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
        this.pickedUpAt = null;
        this.lastTrackingAt = null;
        this.lastLocation = null;
        this.trackingAlert = null;
        this.returnDetectedAt = null;
        // 고른 선택은 이력으로 남긴다 — 고르기 전이면 닫는다(하위주문 송장 수정과 같다).
        if (stallChoice == null) {
            this.stallChoiceOpenAt = null;
        }
    }

    /** 하위주문 추적이 판정한 값을 송장 행에 맞춘다 — 송장이 한 장인 하위주문의 화면 값. */
    public void mirror(TrackingAlert alert, LocalDateTime returnDetectedAt, LocalDateTime returnCompletedAt) {
        this.trackingAlert = alert;
        this.returnDetectedAt = returnDetectedAt;
        this.returnCompletedAt = returnCompletedAt;
    }

    /** 조회 멈춤 판정 — 처음 멈췄으면 true. 소비자 선택은 {@code openAt}에 열린다(이미 골랐거나 열려 있으면 그대로). */
    public boolean markStalled(LocalDateTime openAt) {
        if (stallChoice == null && stallChoiceOpenAt == null) {
            stallChoiceOpenAt = openAt;
        }
        boolean first = trackingAlert != TrackingAlert.STALLED;
        trackingAlert = TrackingAlert.STALLED;
        return first;
    }

    /** 추적 재개 — 배지를 내리고, 아직 고르지 않은 선택은 닫는다. */
    public void resumeTracking() {
        trackingAlert = null;
        if (stallChoice == null) {
            stallChoiceOpenAt = null;
        }
    }

    public void chooseStall(showroomz.domain.order.type.StallChoice choice, LocalDateTime now) {
        this.stallChoice = choice;
        this.stallChoiceAt = now;
    }

    public void markReturnCompleted(LocalDateTime at) {
        this.returnCompletedAt = at;
        this.trackingAlert = null;
    }

    public void touch(LocalDateTime lastEventAt, String location) {
        if (pickedUpAt == null) {
            pickedUpAt = lastEventAt;
        }
        lastTrackingAt = lastEventAt;
        if (location != null) {
            lastLocation = location.length() > 100 ? location.substring(0, 100) : location;
        }
    }

    public void markAlert(TrackingAlert alert) {
        this.trackingAlert = alert;
    }

    public void markReturnDetected(LocalDateTime at) {
        this.returnDetectedAt = at;
        this.trackingAlert = null;
    }

    public void markDelivered(LocalDateTime at) {
        if (deliveredAt == null) {
            deliveredAt = at;
        }
        trackingAlert = null;
    }

    public void correctDeliveredAt(LocalDateTime at, Long operatorId, LocalDateTime now) {
        this.deliveredAt = at;
        this.deliveredAtCorrectedAt = now;
        this.deliveredAtCorrectedBy = operatorId;
    }

    /** 화면에 보이는 송장 상태 — 도착 · 반송 · 배송 이상 · 배송중 · 집화 전. */
    public String statusCode() {
        if (deliveredAt != null) {
            return "DELIVERED";
        }
        if (returnDetectedAt != null) {
            return "RETURNING";
        }
        if (trackingAlert != null) {
            return trackingAlert.name();
        }
        return pickedUpAt != null ? "IN_TRANSIT" : "REGISTERED";
    }

    public String statusLabel() {
        return switch (statusCode()) {
            case "DELIVERED" -> "배송완료";
            case "RETURNING" -> "반송";
            case "PICKUP_UNCONFIRMED" -> "택배 수거 확인 필요";
            case "STALLED" -> "배송 조회 멈춤";
            case "IN_TRANSIT" -> "배송중";
            default -> "송장 등록";
        };
    }
}
