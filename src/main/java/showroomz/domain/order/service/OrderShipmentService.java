package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.domain.order.type.DeliveryCarrier;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

/**
 * 상품마다 다른 송장(68 계획 3-6 · AH-15 · 결정 7-27 · 7-28) — 송장 등록 · 항목 옮기기 · 화면 값을 한 곳에서 정한다.
 *
 * <ul>
 *   <li>등록에 항목 번호를 받는다. 비우면 아직 보내지 않은 항목 전부(지금과 같은 동작 · 요청서 2번).</li>
 *   <li>하위주문은 남은 항목이 없을 때에만 배송중이 된다 — 그때 하위주문의 송장 칸(대표 송장)과 {@code shipped_at} 을 마지막 송장으로
 *       채운다. 그래서 발송기한 준수율 · 평균 발송 소요는 마지막 항목의 송장 등록 시각으로 계산된다(요청서 16번). 일부만 보낸
 *       하위주문은 상품준비중 그대로라 발송 기한도 그대로다(요청서 3 · 4번).</li>
 *   <li>같은 하위주문의 두 항목이 같은 송장번호면 송장 한 장으로 묶는다(요청서 9번).</li>
 *   <li>상품주문번호의 번호는 하위주문 안의 {@code order_product_id} 순서다(1부터) — 항목은 결제 때 한 번 만들어지고 지워지지 않는다.</li>
 * </ul>
 * 같은 상품을 수량으로 나눠 여러 송장으로 보내는 것은 하지 않는다(요청서 12번).
 */
@Service
@RequiredArgsConstructor
public class OrderShipmentService {

    private final OrderShipmentRepository shipments;
    private final OrderProductRepository items;
    private final OrderDeliveryGroupRepository groups;

    // ------------------------------------------------------------------ 등록

    public enum Outcome { ALL_SHIPPED, PARTIAL, REJECTED }

    /** 등록 결과 — 거부면 {@code code} · {@code message} 에 사유(줄 단위 결과에 그대로 싣는다). */
    public record Registration(Outcome outcome, String code, String message, List<Integer> itemNos) {
        static Registration rejected(String code, String message) {
            return new Registration(Outcome.REJECTED, code, message, List.of());
        }

        public boolean succeeded() {
            return outcome != Outcome.REJECTED;
        }
    }

    /**
     * 송장 한 장 등록 — 호출자의 트랜잭션 안에서 돈다.
     *
     * @param itemNos      보낼 항목 번호(1부터) — 비우면 보내지 않은 항목 전부
     * @param marketId     브랜드면 그 마켓, 운영자 대행이면 null
     * @param fullTransition 남은 항목이 없을 때 하위주문을 배송중으로 바꾸는 조건부 UPDATE(브랜드 · 운영자 경로가 다르다) — 1 이면 성공
     */
    @Transactional
    public Registration register(Long deliveryGroupId, Long marketId, Collection<Integer> itemNos, DeliveryCarrier carrier,
                                 String trackingNumber, LocalDateTime now, IntSupplier fullTransition) {
        // 상품준비중이 아니면(이미 배송중 · 취소 · 남의 주문) 항목을 보기 전에 상태 변경으로 거른다 — 옛 줄 단위 사유와 같다.
        if (groups.countShippable(deliveryGroupId, marketId) != 1) {
            return Registration.rejected("STATE_CHANGED", null);
        }
        List<OrderProduct> all = itemsInOrder(deliveryGroupId);
        List<OrderProduct> unshipped = all.stream().filter(i -> !i.isCancelled() && !i.isShipped()).toList();
        List<OrderProduct> targets;
        if (itemNos == null || itemNos.isEmpty()) {
            targets = unshipped;
        } else {
            targets = new ArrayList<>();
            for (Integer no : Set.copyOf(itemNos)) {
                if (no == null || no < 1 || no > all.size()) {
                    return Registration.rejected("ITEM_NOT_IN_ORDER", "이 주문에 없는 상품이에요.");
                }
                OrderProduct item = all.get(no - 1);
                if (item.isCancelled()) {
                    return Registration.rejected("ITEM_CANCELLED", "취소된 주문이에요.");
                }
                if (item.isShipped()) {
                    return Registration.rejected("ITEM_ALREADY_SHIPPED", "이미 배송중인 상품이에요.");
                }
                targets.add(item);
            }
        }
        if (targets.isEmpty()) {
            return Registration.rejected("ITEM_ALREADY_SHIPPED", "보낼 상품이 없어요.");
        }
        List<Long> targetIds = targets.stream().map(OrderProduct::getId).toList();
        boolean last = targets.size() == unshipped.size();
        if (last && fullTransition.getAsInt() != 1) {
            return Registration.rejected("STATE_CHANGED", null);
        }
        OrderShipment shipment = shipments.findByDeliveryGroupId(deliveryGroupId).stream()
                .filter(s -> s.isInvoice(carrier, trackingNumber) && !s.isDelivered())
                .findFirst()
                .orElseGet(() -> shipments.save(OrderShipment.register(deliveryGroupId, carrier, trackingNumber, now)));
        if (items.assignShipment(targetIds, shipment.getId()) != targetIds.size()) {
            throw new IllegalStateException("송장 배정 경합 — deliveryGroupId " + deliveryGroupId);
        }
        List<Integer> nos = numbersOf(all, targetIds);
        return new Registration(last ? Outcome.ALL_SHIPPED : Outcome.PARTIAL, null, null, nos);
    }

    // ------------------------------------------------------------------ 수정(요청서 8번)

    public record Change(String before, String after, boolean representativeChanged) {
    }

    /**
     * 송장 수정 — 아직 도착하지 않은 송장만. 항목 번호를 주면 그 항목만 새 송장으로 옮기고(비우면 송장 전체), 등록 시각(발송 기한
     * 판정값)은 원래대로 둔다. 바뀐 송장이 대표 송장이면 하위주문의 송장 칸도 고친다.
     *
     * @param shipmentId 고칠 송장 — 비우면 하위주문의 송장이 한 장일 때 그 송장
     * @return 이력에 남길 전후 값
     */
    @Transactional
    public Change change(OrderDeliveryGroup group, Long shipmentId, Collection<Integer> itemNos, DeliveryCarrier carrier,
                         String trackingNumber, LocalDateTime now) {
        List<OrderShipment> list = shipments.findByDeliveryGroupId(group.getId());
        OrderShipment source = resolve(list, shipmentId)
                .orElseThrow(() -> new IllegalArgumentException("SHIPMENT_NOT_FOUND"));
        if (source.isDelivered()) {
            throw new IllegalStateException("SHIPMENT_DELIVERED");
        }
        String before = source.getCarrier().getLabel() + " " + source.getTrackingNumber();
        List<OrderProduct> all = itemsInOrder(group.getId());
        List<OrderProduct> inSource = all.stream().filter(i -> Objects.equals(i.getShipmentId(), source.getId())).toList();
        List<OrderProduct> moving;
        if (itemNos == null || itemNos.isEmpty()) {
            moving = inSource;
        } else {
            moving = new ArrayList<>();
            for (Integer no : Set.copyOf(itemNos)) {
                if (no == null || no < 1 || no > all.size()
                        || !Objects.equals(all.get(no - 1).getShipmentId(), source.getId())) {
                    throw new IllegalArgumentException("ITEM_NOT_IN_SHIPMENT");
                }
                moving.add(all.get(no - 1));
            }
        }
        boolean wasRepresentative = isRepresentative(group, source);
        if (moving.size() == inSource.size()) {
            Optional<OrderShipment> merge = list.stream()
                    .filter(s -> !s.getId().equals(source.getId()) && s.isInvoice(carrier, trackingNumber) && !s.isDelivered())
                    .findFirst();
            if (merge.isPresent()) {
                items.moveShipment(ids(moving), source.getId(), merge.get().getId());
                shipments.deleteIfEmpty(source.getId());
            } else {
                source.changeInvoice(carrier, trackingNumber);
                shipments.saveAndFlush(source);
            }
        } else {
            OrderShipment target = list.stream()
                    .filter(s -> s.isInvoice(carrier, trackingNumber) && !s.isDelivered())
                    .findFirst()
                    .orElseGet(() -> shipments.save(OrderShipment.register(group.getId(), carrier, trackingNumber,
                            source.getShippedAt())));
            items.moveShipment(ids(moving), source.getId(), target.getId());
        }
        boolean representativeChanged = false;
        if (wasRepresentative || moving.size() < inSource.size()) {
            OrderShipment representative = representative(group.getId());
            if (representative != null && (group.getCarrier() != representative.getCarrier()
                    || !representative.getTrackingNumber().equals(group.getTrackingNumber()))) {
                representativeChanged = groups.updateRepresentativeInvoice(group.getId(), representative.getCarrier(),
                        representative.getTrackingNumber()) == 1;
            }
        }
        String after = carrier.getLabel() + " " + trackingNumber
                + (moving.size() < inSource.size() ? " (상품 " + numbersOf(all, ids(moving)) + ")" : "");
        return new Change(before, after, representativeChanged);
    }

    /** 대표 송장 — 가장 늦게 등록한 송장. */
    public OrderShipment representative(Long deliveryGroupId) {
        List<OrderShipment> list = shipments.findByDeliveryGroupId(deliveryGroupId);
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    /** 하위주문 송장 칸이 비어 있지 않은 옛 주문의 송장 한 장을 찾아 준다 — 송장 수정이 송장을 지정하지 않을 때. */
    private static Optional<OrderShipment> resolve(List<OrderShipment> list, Long shipmentId) {
        if (shipmentId != null) {
            return list.stream().filter(s -> s.getId().equals(shipmentId)).findFirst();
        }
        List<OrderShipment> open = list.stream().filter(s -> !s.isDelivered()).toList();
        return open.size() == 1 ? Optional.of(open.get(0)) : Optional.empty();
    }

    private static boolean isRepresentative(OrderDeliveryGroup group, OrderShipment shipment) {
        return group.getTrackingNumber() != null && shipment.isInvoice(group.getCarrier(), group.getTrackingNumber());
    }

    // ------------------------------------------------------------------ 추적(요청서 7번 · 대표 송장은 하위주문 추적이 본다)

    /**
     * 대표 송장이 도착했을 때 — 송장 행에 도착을 남기고, 다른 송장이 모두 도착했으면 하위주문의 배송완료 시각(마지막 도착)을 돌려준다.
     * 아직 도착하지 않은 송장이 있으면 빈 값 — 하위주문은 배송중으로 남는다(요청서 3번).
     */
    @Transactional
    public Optional<LocalDateTime> onRepresentativeDelivered(Long deliveryGroupId, DeliveryCarrier carrier,
                                                             String trackingNumber, LocalDateTime deliveredAt) {
        List<OrderShipment> list = shipments.findByDeliveryGroupId(deliveryGroupId);
        if (list.isEmpty()) {
            return Optional.of(deliveredAt); // 이관 전 주문 — 지금과 같다
        }
        list.stream().filter(s -> s.isInvoice(carrier, trackingNumber)).forEach(s -> s.markDelivered(deliveredAt));
        shipments.saveAllAndFlush(list);
        if (list.stream().anyMatch(s -> !s.isDelivered())) {
            return Optional.empty();
        }
        return list.stream().map(OrderShipment::getDeliveredAt).max(Comparator.naturalOrder());
    }

    /** 대표 송장의 추적 값을 송장 행에도 — 화면의 위치 · 상태. */
    @Transactional
    public void touchRepresentative(Long deliveryGroupId, DeliveryCarrier carrier, String trackingNumber,
                                    LocalDateTime lastEventAt, String location) {
        shipments.findByDeliveryGroupId(deliveryGroupId).stream()
                .filter(s -> s.isInvoice(carrier, trackingNumber))
                .forEach(s -> {
                    s.touch(lastEventAt, location);
                    shipments.save(s);
                });
    }

    // ------------------------------------------------------------------ 화면 값(요청서 11번)

    /** 항목 한 줄 — 번호는 상품주문번호의 N. */
    public record ShipmentItem(int itemNo, Long orderProductId, String productOrderNumber, String productName,
                               String optionName, int quantity) {
    }

    /** 송장 한 장 — 항목 · 택배사 · 송장번호 · 상태 · 위치 · 도착 시각. */
    public record ShipmentLine(Long shipmentId, DeliveryCarrier carrier, String carrierLabel, String trackingNumber,
                               String status, String statusLabel, String lastLocation, LocalDateTime shippedAt,
                               LocalDateTime deliveredAt, List<ShipmentItem> items) {
    }

    /** 하위주문 한 건의 송장 요약 — 「보낸 항목 수 / 전체 항목 수」(취소된 항목은 뺀다). */
    public record Summary(int itemCount, int shippedItemCount, List<ShipmentLine> shipments) {
        public static final Summary EMPTY = new Summary(0, 0, List.of());
    }

    @Transactional(readOnly = true)
    public Map<Long, Summary> summaries(Collection<Long> deliveryGroupIds, Map<Long, String> subOrderNumbers) {
        if (deliveryGroupIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<OrderProduct>> itemsByGroup = items.findByDeliveryGroupIds(deliveryGroupIds).stream()
                .collect(Collectors.groupingBy(i -> i.getDeliveryGroup().getId(), LinkedHashMap::new, Collectors.toList()));
        Map<Long, List<OrderShipment>> shipmentsByGroup = shipments.findByDeliveryGroupIds(deliveryGroupIds).stream()
                .collect(Collectors.groupingBy(OrderShipment::getDeliveryGroupId));
        Map<Long, Summary> result = new HashMap<>();
        for (Long groupId : deliveryGroupIds) {
            List<OrderProduct> groupItems = itemsByGroup.getOrDefault(groupId, List.of());
            String subOrderNumber = subOrderNumbers.get(groupId);
            Map<Long, List<ShipmentItem>> bySipment = new HashMap<>();
            int active = 0;
            int shipped = 0;
            for (int k = 0; k < groupItems.size(); k++) {
                OrderProduct item = groupItems.get(k);
                if (!item.isCancelled()) {
                    active++;
                    if (item.isShipped()) {
                        shipped++;
                    }
                }
                if (item.isShipped()) {
                    bySipment.computeIfAbsent(item.getShipmentId(), x -> new ArrayList<>())
                            .add(new ShipmentItem(k + 1, item.getId(), productOrderNumber(subOrderNumber, k + 1),
                                    item.getProductName(), item.getOptionName(), item.getQuantity()));
                }
            }
            List<ShipmentLine> lines = shipmentsByGroup.getOrDefault(groupId, List.of()).stream()
                    .map(s -> new ShipmentLine(s.getId(), s.getCarrier(), s.getCarrier().getLabel(), s.getTrackingNumber(),
                            s.statusCode(), s.statusLabel(), s.getLastLocation(), s.getShippedAt(), s.getDeliveredAt(),
                            bySipment.getOrDefault(s.getId(), List.of())))
                    .toList();
            result.put(groupId, new Summary(active, shipped, lines));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Summary summary(OrderDeliveryGroup group) {
        return summaries(List.of(group.getId()), Map.of(group.getId(), group.getSubOrderNumber()))
                .getOrDefault(group.getId(), Summary.EMPTY);
    }

    /** 상품주문번호 — 하위주문번호-N. */
    public static String productOrderNumber(String subOrderNumber, int itemNo) {
        return subOrderNumber == null ? null : subOrderNumber + "-" + itemNo;
    }

    /** 하위주문의 항목 — 상품주문번호 순서(order_product_id). */
    public List<OrderProduct> itemsInOrder(Long deliveryGroupId) {
        return items.findByDeliveryGroupIds(List.of(deliveryGroupId));
    }

    private static List<Integer> numbersOf(List<OrderProduct> all, Collection<Long> ids) {
        List<Integer> nos = new ArrayList<>();
        for (int k = 0; k < all.size(); k++) {
            if (ids.contains(all.get(k).getId())) {
                nos.add(k + 1);
            }
        }
        return nos;
    }

    private static List<Long> ids(List<OrderProduct> list) {
        return list.stream().map(OrderProduct::getId).toList();
    }
}
