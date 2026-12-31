package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderProductStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 하위주문 상태를 항목과 송장으로 다시 계산한다(68 계획 3-6 · AH-15 3 · 5 · 6 · 14번) — 상태는 가장 늦은 항목을 따른다.
 *
 * <ul>
 *   <li>보내지 않은 항목이 있으면 상품준비중, 모두 보냈으면 배송중, 모두 도착했으면 배송완료다. 취소 · 전량 반품된 항목은 빼고 센다.</li>
 *   <li>구매확정은 마지막 도착 + 7일이다. 남은 항목이 그보다 늦게 취소 · 환불됐으면 그 시각부터 센다(결정 7-28).</li>
 *   <li>마지막 항목이 도착했을 때 진행 중인 반품 · 교환이 있으면 구매확정 타이머를 멈춘 채로 시작한다 — 끝나면 7일을 센다.</li>
 * </ul>
 * 살아 있는 항목도 반품된 항목도 없으면(전부 취소) 아무것도 하지 않는다 — 하위주문 취소는 부른 쪽이 정한다.
 */
@Component
@RequiredArgsConstructor
public class DeliveryGroupProgress {

    private final OrderDeliveryGroupRepository groups;
    private final OrderProductRepository items;
    private final OrderShipmentRepository shipments;

    /** @param closedAt 항목이 취소 · 환불된 시각 — 송장 도착으로 부를 때는 null */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refresh(Long deliveryGroupId, LocalDateTime closedAt) {
        OrderDeliveryGroup group = groups.findForUpdate(deliveryGroupId).orElse(null);
        if (group == null || (group.getFulfillmentStatus() != FulfillmentStatus.PREPARING
                && group.getFulfillmentStatus() != FulfillmentStatus.SHIPPING)) {
            return;
        }
        List<OrderShipment> all = shipments.findByDeliveryGroupId(deliveryGroupId);
        List<OrderShipment> counted = countedShipments(deliveryGroupId, all);
        if (counted == null || counted.isEmpty()) {
            return;
        }
        if (group.getFulfillmentStatus() == FulfillmentStatus.PREPARING) {
            OrderShipment last = counted.get(counted.size() - 1);
            if (groups.startShippingByProgress(deliveryGroupId, last.getCarrier(), last.getTrackingNumber(),
                    last.getShippedAt()) != 1) {
                return;
            }
            if (all.size() == 1) {
                // 송장이 한 장이면 이제부터 하위주문 추적이 본다 — 송장에 쌓인 값을 넘긴다.
                groups.copyTracking(deliveryGroupId, last.getPickedUpAt(), last.getLastTrackingAt(), last.getTrackingAlert(),
                        last.getStallChoice(), last.getStallChoiceAt(), last.getStallChoiceOpenAt());
                if (last.getReturnDetectedAt() != null) {
                    groups.markReturning(deliveryGroupId, last.getCarrier(), last.getTrackingNumber(),
                            last.getReturnDetectedAt());
                    return;
                }
            }
        }
        if (counted.stream().anyMatch(shipment -> !shipment.isDelivered())) {
            return;
        }
        LocalDateTime arrived = counted.stream().map(OrderShipment::getDeliveredAt)
                .max(LocalDateTime::compareTo).orElseThrow();
        LocalDateTime base = latest(arrived, latest(closedAt, group.getConfirmRestartAt()));
        if (groups.markDeliveredByProgress(deliveryGroupId, arrived, base.isAfter(arrived) ? base : null) == 1
                && groups.existsTimerHoldingClaim(deliveryGroupId)) {
            groups.pauseConfirmTimer(deliveryGroupId, base);
        }
    }

    /**
     * 상태 계산에 넣을 송장(등록 순서) — 보내지 않은 항목이 남았으면 null. 살아 있는 항목이 없고 반품된 항목만 있으면 그 항목의 송장이다.
     */
    private List<OrderShipment> countedShipments(Long deliveryGroupId, List<OrderShipment> all) {
        List<OrderProduct> products = items.findByDeliveryGroupIds(List.of(deliveryGroupId));
        List<OrderProduct> alive = products.stream().filter(DeliveryGroupProgress::isAlive).toList();
        if (alive.stream().anyMatch(item -> !item.isShipped())) {
            return null;
        }
        List<OrderProduct> counted = !alive.isEmpty() ? alive
                : products.stream().filter(item -> item.getStatus() == OrderProductStatus.RETURNED).toList();
        Set<Long> shipmentIds = counted.stream().map(OrderProduct::getShipmentId).collect(Collectors.toSet());
        return all.stream().filter(shipment -> shipmentIds.contains(shipment.getId())).toList();
    }

    /** 취소도 전량 반품도 아닌 항목. */
    static boolean isAlive(OrderProduct item) {
        return item.getStatus() != OrderProductStatus.CANCELLED && item.getStatus() != OrderProductStatus.RETURNED;
    }

    private static LocalDateTime latest(LocalDateTime a, LocalDateTime b) {
        if (a == null || b == null) {
            return a == null ? b : a;
        }
        return a.isAfter(b) ? a : b;
    }
}
