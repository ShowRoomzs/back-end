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
    public record Registration(Outcome outcome, String code, String message, List<Integer> itemNos, Long shipmentId) {
        public Registration(Outcome outcome, String code, String message, List<Integer> itemNos) {
            this(outcome, code, message, itemNos, null);
        }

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
        return new Registration(last ? Outcome.ALL_SHIPPED : Outcome.PARTIAL, null, null, nos, shipment.getId());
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

    /** 송장이 한 장인 하위주문의 도착을 송장 행에 남긴다. */
    @Transactional
    public void markRepresentativeDelivered(Long deliveryGroupId, DeliveryCarrier carrier, String trackingNumber,
                                            LocalDateTime deliveredAt) {
        shipments.findByDeliveryGroupId(deliveryGroupId).stream()
                .filter(s -> s.isInvoice(carrier, trackingNumber)).forEach(s -> {
                    s.markDelivered(deliveredAt);
                    shipments.saveAndFlush(s);
                });
    }

    /** 송장번호로 송장 id — 이관 전 주문이면 null. */
    public Long idOf(Long deliveryGroupId, DeliveryCarrier carrier, String trackingNumber) {
        return shipments.findByDeliveryGroupId(deliveryGroupId).stream()
                .filter(s -> s.isInvoice(carrier, trackingNumber)).map(OrderShipment::getId).findFirst().orElse(null);
    }

    /** 배송 이상이 있는, 아직 가고 있는 송장(요청서 7번) — 하위주문 id 별. */
    @Transactional(readOnly = true)
    public Map<Long, List<OrderShipment>> liveIssues(Collection<OrderDeliveryGroup> targets) {
        if (targets.isEmpty()) {
            return Map.of();
        }
        List<Long> groupIds = targets.stream().map(OrderDeliveryGroup::getId).toList();
        java.util.Set<Long> alive = items.findByDeliveryGroupIds(groupIds).stream()
                .filter(p -> p.getStatus() == showroomz.domain.order.type.OrderProductStatus.PAID)
                .map(OrderProduct::getShipmentId).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        return shipments.findByDeliveryGroupIds(groupIds).stream()
                .filter(s -> alive.contains(s.getId()) && !s.isDelivered() && s.getReturnCompletedAt() == null
                        && (s.getTrackingAlert() != null || s.getReturnDetectedAt() != null))
                .collect(java.util.stream.Collectors.groupingBy(OrderShipment::getDeliveryGroupId));
    }

    /** 송장마다 판단하는 하위주문의 송장 — 앱 주문 화면이 상품마다 상태를 정할 때 한 번에 읽는다. 송장이 한 장이면 하위주문이 기준이라 뺀다. */
    @Transactional(readOnly = true)
    public List<OrderShipment> shipmentsOf(Collection<OrderProduct> products) {
        Map<Long, OrderDeliveryGroup> groupsById = new HashMap<>();
        products.stream().filter(p -> p.getShipmentId() != null && p.getDeliveryGroup() != null)
                .forEach(p -> groupsById.put(p.getDeliveryGroup().getId(), p.getDeliveryGroup()));
        if (groupsById.isEmpty()) {
            return List.of();
        }
        return shipments.findByDeliveryGroupIds(groupsById.keySet()).stream()
                .collect(Collectors.groupingBy(OrderShipment::getDeliveryGroupId)).entrySet().stream()
                .filter(entry -> tracksPerShipment(groupsById.get(entry.getKey()), entry.getValue()))
                .flatMap(entry -> entry.getValue().stream()).toList();
    }

    /**
     * 송장마다 추적 · 판단하는 하위주문인가 — 송장이 여러 장이거나 일부만 보냈다. 송장이 한 장이고 모두 보냈으면 하위주문의 칸이 기준이다.
     */
    public static boolean tracksPerShipment(OrderDeliveryGroup group, List<OrderShipment> list) {
        return list.size() > 1 || (list.size() == 1
                && group.getFulfillmentStatus() == showroomz.domain.order.type.FulfillmentStatus.PREPARING);
    }

    /**
     * 항목별 도착 시각(요청서 14번) — 그 항목의 송장이 도착한 시각. 도착 전이면 넣지 않는다. 송장 행이 없는 옛 주문과 송장 없이 배송완료된
     * 주문은 하위주문의 배송완료 시각이다.
     */
    @Transactional(readOnly = true)
    public Map<Long, LocalDateTime> arrivedAt(OrderDeliveryGroup group, Collection<OrderProduct> products) {
        Map<Long, LocalDateTime> byShipment = new HashMap<>();
        List<OrderShipment> list = shipments.findByDeliveryGroupId(group.getId());
        (tracksPerShipment(group, list) ? list : List.<OrderShipment>of()).stream().filter(OrderShipment::isDelivered)
                .forEach(s -> byShipment.put(s.getId(), s.getDeliveredAt()));
        Map<Long, LocalDateTime> result = new HashMap<>();
        for (OrderProduct product : products) {
            LocalDateTime at = product.getShipmentId() == null ? null : byShipment.get(product.getShipmentId());
            if (at == null) {
                at = group.getDeliveredAt();
            }
            if (at != null) {
                result.put(product.getId(), at);
            }
        }
        return result;
    }

    /** 다른 하위주문이 쓰고 있는 같은 송장(요청서 9번) — 끝나지 않은 하위주문의 도착하지 않은 송장. 없으면 null. */
    @Transactional(readOnly = true)
    public OrderDeliveryGroup findOtherGroupUsing(DeliveryCarrier carrier, String trackingNumber, Long selfGroupId) {
        return shipments.findOthersByInvoice(carrier, trackingNumber, selfGroupId == null ? -1L : selfGroupId).stream()
                .filter(s -> !s.isDelivered() && s.getReturnCompletedAt() == null)
                .map(s -> groups.findById(s.getDeliveryGroupId()).orElse(null))
                .filter(g -> g != null && (g.getFulfillmentStatus() == showroomz.domain.order.type.FulfillmentStatus.PREPARING
                        || g.getFulfillmentStatus() == showroomz.domain.order.type.FulfillmentStatus.SHIPPING))
                .findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ 송장 지우기(요청서 8번)

    /**
     * 고른 항목의 송장을 지워 상품준비중으로 되돌린다 — 집화 기록이 없고, 다른 항목이 송장에 남을 때만. 발송 기한은 원래대로다.
     *
     * @return 이력에 남길 말
     */
    @Transactional
    public String unship(OrderDeliveryGroup group, Long shipmentId, Collection<Integer> itemNos) {
        List<OrderShipment> list = shipments.findByDeliveryGroupId(group.getId());
        OrderShipment source = resolve(list, shipmentId)
                .orElseThrow(() -> new IllegalArgumentException("SHIPMENT_NOT_FOUND"));
        if (source.isDelivered() || source.getPickedUpAt() != null || source.getReturnDetectedAt() != null
                || (list.size() == 1 && group.getPickedUpAt() != null)) {
            throw new IllegalStateException("SHIPMENT_PICKED_UP");
        }
        List<OrderProduct> all = itemsInOrder(group.getId());
        List<OrderProduct> shipped = all.stream().filter(i -> !i.isCancelled() && i.isShipped()).toList();
        List<OrderProduct> removing = new ArrayList<>();
        for (Integer no : itemNos == null ? Set.<Integer>of() : Set.copyOf(itemNos)) {
            if (no < 1 || no > all.size() || !Objects.equals(all.get(no - 1).getShipmentId(), source.getId())
                    || all.get(no - 1).isCancelled()) {
                throw new IllegalArgumentException("ITEM_NOT_IN_SHIPMENT");
            }
            removing.add(all.get(no - 1));
        }
        if (removing.isEmpty()) {
            throw new IllegalArgumentException("ITEM_NOT_IN_SHIPMENT");
        }
        if (removing.size() == shipped.size()) {
            throw new IllegalStateException("NO_ITEM_LEFT");
        }
        Long marketId = group.getMarketId();
        Long groupId = group.getId();
        String invoice = source.getCarrier().getLabel() + " " + source.getTrackingNumber();
        if (items.clearShipment(ids(removing), source.getId()) != removing.size()) {
            throw new IllegalStateException("SHIPMENT_PICKED_UP");
        }
        shipments.deleteIfEmpty(source.getId());
        groups.backToPreparing(groupId, marketId);
        return invoice + " 삭제 · 상품 " + numbersOf(all, ids(removing)) + " 상품준비중으로";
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
                               LocalDateTime deliveredAt, List<ShipmentItem> items,
                               OrderStallChoiceService.View stall) {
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
        LocalDateTime now = LocalDateTime.now();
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
                    .map(s -> {
                        // 보낸 항목이 모두 취소 · 환불된 송장 — 추적을 멈췄다.
                        boolean closed = !s.isDelivered() && groupItems.stream()
                                .filter(i -> s.getId().equals(i.getShipmentId())).allMatch(OrderProduct::isCancelled);
                        return new ShipmentLine(s.getId(), s.getCarrier(), s.getCarrier().getLabel(), s.getTrackingNumber(),
                                closed ? "CLOSED" : s.statusCode(), closed ? "환불" : s.statusLabel(), s.getLastLocation(),
                                s.getShippedAt(), s.getDeliveredAt(), bySipment.getOrDefault(s.getId(), List.of()),
                                closed ? null : OrderStallChoiceService.view(s, now));
                    })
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
