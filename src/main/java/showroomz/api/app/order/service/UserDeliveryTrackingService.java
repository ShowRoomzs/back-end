package showroomz.api.app.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.domain.order.service.OrderShipmentService;
import showroomz.domain.order.service.OrderStallChoiceService;
import showroomz.domain.order.type.FulfillmentStatus;
import java.time.LocalDateTime;
import showroomz.api.app.order.dto.UserOrderDto;
import showroomz.api.app.order.dto.UserOrderDto.TrackingContext;
import showroomz.api.app.order.dto.UserOrderDto.TrackingState;
import showroomz.domain.order.service.ShipDuePolicy;
import showroomz.domain.order.entity.DeliveryTrackingEvent;
import showroomz.domain.order.entity.Order;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.DeliveryTrackingEventRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.OrderRepository;
import showroomz.domain.order.service.DeliveryArrivalEstimator;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * C10-2 배송 조회(앱 클레임 설계서 5-2) — 주문 항목이 든 하위주문의 송장. <b>저장해 둔 스캔 이력만 읽는다</b> —
 * 화면이 택배 API 를 부르지 않는다(1-6). 송장이 키인 화면이지만 경로는 소유자(주문 항목)로 연다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserDeliveryTrackingService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("MM.dd HH:mm");

    private final OrderRepository orderRepository;
    private final OrderProductRepository orderProductRepository;
    private final DeliveryTrackingEventRepository trackingEventRepository;
    private final OrderShipmentRepository shipmentRepository;
    private final DeliveryArrivalEstimator arrivalEstimator;

    public UserOrderDto.TrackingResponse trackOrderItem(Long userId, Long orderId, Long orderProductId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        if (!order.isOwnedBy(userId)) {
            throw new BusinessException(ErrorCode.ORDER_ACCESS_DENIED);
        }
        OrderProduct product = orderProductRepository.findById(orderProductId)
                .filter(item -> item.getOrder().getId().equals(orderId))
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_PRODUCT_NOT_FOUND));

        OrderDeliveryGroup group = product.getDeliveryGroup();
        // 이 상품이 실린 송장(68 계획 · AH-15) — 송장 행이 없는 옛 주문은 하위주문의 송장이다. 보낸 상품과 남은 상품이 섞인 상품준비중
        // 하위주문에서는 남은 상품이 다른 상품의 송장을 보이지 않는다.
        List<OrderShipment> shipments = group == null ? List.of() : shipmentRepository.findByDeliveryGroupId(group.getId());
        boolean perShipment = group != null && OrderShipmentService.tracksPerShipment(group, shipments);
        OrderShipment shipment = !perShipment ? null : shipments.stream().filter(s -> s.getId().equals(product.getShipmentId()))
                .findFirst().orElse(null);
        boolean notSent = group != null && shipment == null && !shipments.isEmpty()
                && group.getFulfillmentStatus() == FulfillmentStatus.PREPARING;
        DeliveryCarrier carrier = shipment != null ? shipment.getCarrier() : group == null || notSent ? null : group.getCarrier();
        String trackingNumber = shipment != null ? shipment.getTrackingNumber()
                : group == null || notSent ? null : group.getTrackingNumber();
        LocalDateTime deliveredAt = shipment != null && shipment.isDelivered() ? shipment.getDeliveredAt()
                : group == null ? null : group.getDeliveredAt();
        LocalDateTime pickedUpAt = shipment != null ? shipment.getPickedUpAt() : group == null ? null : group.getPickedUpAt();
        boolean hasInvoice = carrier != null && trackingNumber != null;

        List<DeliveryTrackingEvent> events = hasInvoice
                ? trackingEventRepository.findByCarrierAndTrackingNumberOrderBySeqDesc(carrier, trackingNumber)
                : List.of();
        TrackingState state = deliveredAt != null ? TrackingState.DELIVERED
                : hasInvoice ? TrackingState.IN_TRANSIT : TrackingState.NOT_SHIPPED;

        OrderStallChoiceService.View stall = group == null ? null
                : shipment != null ? OrderStallChoiceService.view(shipment, LocalDateTime.now())
                : OrderStallChoiceService.view(group, LocalDateTime.now());
        return UserOrderDto.TrackingResponse.builder()
                .stall(stall == null ? null : UserOrderDto.StallChoiceResponse.of(group.getId(),
                        shipment == null ? null : shipment.getId(), stall))
                .state(state)
                .context(TrackingContext.ORDER)
                .headline(headline(state, group, events, deliveredAt,
                        carrier, pickedUpAt))
                .stageIndex(stageIndex(state, events))
                .orderedAt(order.getCreatedAt())
                .orderId(order.getId())
                .item(UserOrderDto.TrackingItem.builder()
                        .productId(product.getVariant() != null && product.getVariant().getProduct() != null
                                ? product.getVariant().getProduct().getProductId() : null)
                        .shipLeadBusinessDays(group != null ? group.getShipDueBusinessDays() : null)
                        .brandName(group != null ? group.getMarketName() : null)
                        .productName(product.getProductName())
                        .optionName(product.getOptionName())
                        .quantity(product.getQuantity())
                        .amount((long) product.getPrice() * product.getQuantity())
                        .thumbnailUrl(product.getImageUrl())
                        .build())
                .carrier(hasInvoice ? UserOrderDto.TrackingCarrier.builder()
                        .code(carrier.name())
                        .label(carrier.getLabel())
                        .tel(carrier.getTel())
                        .trackingUrl(carrier.trackingUrl(trackingNumber))
                        .build() : null)
                .trackingNumber(hasInvoice ? trackingNumber : null)
                .scans(events.stream()
                        .map(event -> UserOrderDto.TrackingScan.builder()
                                .location(event.getLocation())
                                .description(event.getDescription())
                                .occurredAt(event.getOccurredAt())
                                .build())
                        .toList())
                .shipDueAt(state == TrackingState.NOT_SHIPPED && group != null ? group.getShipDueAt() : null)
                .groupBuyEndAt(state == TrackingState.NOT_SHIPPED && group != null && group.getGroupBuy() != null
                        ? group.getGroupBuy().getEndAt() : null)
                .build();
    }

    private UserOrderDto.TrackingHeadline headline(TrackingState state, OrderDeliveryGroup group,
                                                   List<DeliveryTrackingEvent> events, LocalDateTime deliveredAt,
                                                   DeliveryCarrier carrier, LocalDateTime pickedUpAt) {
        return switch (state) {
            case NOT_SHIPPED -> UserOrderDto.TrackingHeadline.builder()
                    .text("배송 준비 중이에요")
                    // 공구 진행 중이면 기한이 아직 없다 — 약정 문구(마감 후 N영업일)를 그대로 보여 준다.
                    .sub(group == null ? null : group.getShipDueAt() == null
                            ? ShipDuePolicy.noticeText(group.getShipDueBusinessDays())
                            : KstDates.toKst(group.getShipDueAt()).format(DAY) + "까지 발송 예정이에요")
                    .build();
            case IN_TRANSIT -> {
                LocalDate due = arrivalDueDate(carrier, pickedUpAt);
                yield UserOrderDto.TrackingHeadline.builder()
                        .date(due)
                        .text(due != null ? "도착 예정이에요" : "상품이 배송중이에요")
                        .sub(events.isEmpty() ? null : lastScan(events.get(0)))
                        .build();
            }
            case DELIVERED -> UserOrderDto.TrackingHeadline.builder()
                    .date(KstDates.toKstDate(deliveredAt))
                    .text("상품 배송이 완료되었어요")
                    .build();
        };
    }

    /** 주문 내역의 「MM.dd 도착 예정」과 같은 날짜여야 한다 — {@code UserOrderItemAssembler}와 같은 규칙. */
    private LocalDate arrivalDueDate(DeliveryCarrier carrier, LocalDateTime pickedUpAt) {
        LocalDate due = arrivalEstimator.estimate(carrier, pickedUpAt);
        return due == null || due.isBefore(KstDates.today()) ? null : due;
    }

    private static String lastScan(DeliveryTrackingEvent event) {
        String at = KstDates.toKst(event.getOccurredAt()).format(DAY_TIME);
        return event.getLocation() == null || event.getLocation().isBlank() ? at : event.getLocation() + " · " + at;
    }

    /** 3구간 바 — 배송 시작(0) · 배송중(1) · 배송 완료(2). 송장이 없으면 전부 빈 칸(-1). */
    private static int stageIndex(TrackingState state, List<DeliveryTrackingEvent> events) {
        return switch (state) {
            case NOT_SHIPPED -> -1;
            case IN_TRANSIT -> events.isEmpty() ? 0 : 1;
            case DELIVERED -> 2;
        };
    }
}
