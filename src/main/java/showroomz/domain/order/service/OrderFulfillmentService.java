package showroomz.domain.order.service;

import org.springframework.context.ApplicationEventPublisher;
import showroomz.domain.order.type.RefundTaskOrigin;
import showroomz.domain.order.type.OperatorRefundReason;
import showroomz.domain.order.event.RefundTaskEnqueuedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.order.entity.Order;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderFulfillmentHistory;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderFulfillmentHistoryRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.OrderProductStatus;
import showroomz.domain.order.type.RefundPaymentKind;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.TrackingAlert;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.TrackSnapshot;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 하위주문 이행의 도메인 서비스(34 설계서) — 결제 훅(5-1 · 5-2)과 배치(3-3 · 3-4)가 함께 쓴다.
 * 모든 전이는 리포지토리의 조건부 UPDATE 결과(0행/1행)로 분기하고, 이력은 전이와 같은 트랜잭션에서 append 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderFulfillmentService {

    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderProductRepository orderProductRepository;
    private final OrderFulfillmentHistoryRepository historyRepository;
    private final OrderRefundTaskRepository refundTaskRepository;
    private final OrderCancelRequestRepository cancelRequestRepository;
    private final ProductVariantRepository productVariantRepository;
    private final DeliveryTrackingEventRecorder trackingEventRecorder;
    private final OrderProperties orderProperties;
    private final ShipDuePolicy shipDuePolicy;
    private final ApplicationEventPublisher eventPublisher;
    private final OrderNotificationService orderNotifications;
    private final showroomz.domain.payment.repository.PaymentRepository paymentRepository;
    private final showroomz.global.config.properties.DeliveryTrackerProperties trackerProperties;
    private final OrderShipmentService shipmentService;
    private final DeliveryGroupProgress progress;
    private final showroomz.domain.order.repository.OrderShipmentRepository shipmentRepository;

    // ------------------------------------------------------------------ 이력

    /** 전이를 만든 쪽이 같은 트랜잭션에서 부른다 — 이력이 빠진 전이는 분쟁에서 없던 일이 된다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void appendHistory(Long deliveryGroupId, FulfillmentEventType eventType, FulfillmentActorType actorType,
                              Long actorId, String detail, LocalDateTime occurredAt) {
        historyRepository.save(OrderFulfillmentHistory.builder()
                .deliveryGroup(deliveryGroupRepository.getReferenceById(deliveryGroupId))
                .eventType(eventType)
                .actorType(actorType)
                .actorId(actorId)
                .detail(detail)
                .occurredAt(occurredAt)
                .build());
        // 알림함(1017 설계서 1-3 · 1-4) — 이력이 쌓이는 같은 지점이라 빠지는 전이가 없다. 알림은 커밋 뒤에 쓰인다.
        orderNotifications.onFulfillment(deliveryGroupId, eventType, actorType);
    }

    /** 송장 한 장의 사건(AH-15 15번) — 이력은 하위주문에 쌓고, 소비자 알림은 송장마다 한 번 · 그 송장의 상품 이름으로 보낸다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void appendShipmentHistory(Long deliveryGroupId, Long shipmentId, FulfillmentEventType eventType,
                                      FulfillmentActorType actorType, Long actorId, String detail, LocalDateTime occurredAt) {
        historyRepository.save(OrderFulfillmentHistory.builder()
                .deliveryGroup(deliveryGroupRepository.getReferenceById(deliveryGroupId))
                .eventType(eventType)
                .actorType(actorType)
                .actorId(actorId)
                .detail(detail)
                .occurredAt(occurredAt)
                .build());
        orderNotifications.onShipment(deliveryGroupId, shipmentId, eventType, actorType);
    }

    // ------------------------------------------------------------------ PAID 훅(설계서 5-1)

    /**
     * 하위주문의 탄생 — 주문 PAID 전이와 <b>같은 트랜잭션</b>에서 그룹을 NEW 로 올리고
     * 하위주문번호·발송기한을 확정한다. 발송기한은 스냅샷이다 — 이후 마켓 설정이 바뀌어도 불변(귀책 판정값).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void activateOnPaid(Long orderId, LocalDateTime paidAt) {
        // 값을 전부 계산한 뒤에 UPDATE 한다 — 조건부 UPDATE 가 영속성 컨텍스트를 비우므로, 그 뒤에는 아직 읽지 않은
        // 프록시(다른 브랜드 하위주문의 마켓)를 초기화할 수 없다. 여러 브랜드가 섞인 주문에서 결제 확정이 롤백된다.
        List<Activation> plan = new ArrayList<>();
        int seq = 0;
        for (OrderDeliveryGroup group : deliveryGroupRepository.findByOrderId(orderId)) {
            seq++;
            Order order = group.getOrder();
            plan.add(new Activation(group.getId(), "%s-%02d".formatted(order.getOrderNumber(), seq),
                    shipDueAtOnPaid(group, paidAt)));
        }
        for (Activation activation : plan) {
            if (deliveryGroupRepository.activate(activation.deliveryGroupId(), activation.subOrderNumber(),
                    activation.shipDueAt()) == 1) {
                appendHistory(activation.deliveryGroupId(), FulfillmentEventType.PAID, FulfillmentActorType.SYSTEM,
                        null, null, paidAt);
            }
        }
    }

    private record Activation(Long deliveryGroupId, String subOrderNumber, LocalDateTime shipDueAt) {
    }

    /**
     * 결제 시점의 발송기한(1009 기획 수정본 1-2) — 공구가 이미 종결됐으면 마감 + N영업일, 진행 중이면 null(종결 훅이 채운다).
     * 공구 없는 백필 행은 결제 시각을 기산점으로 쓴다.
     */
    private LocalDateTime shipDueAtOnPaid(OrderDeliveryGroup group, LocalDateTime paidAt) {
        GroupBuy groupBuy = group.getGroupBuy();
        int businessDays = group.getShipDueBusinessDays();
        if (groupBuy == null) {
            return shipDuePolicy.dueAt(paidAt, businessDays);
        }
        if (groupBuy.getStatus() != null && groupBuy.getStatus().isTerminal() && groupBuy.getEndedAt() != null) {
            return shipDuePolicy.dueAt(groupBuy.getEndedAt(), businessDays);
        }
        return null;
    }

    // ------------------------------------------------------------------ 소비자 전액 취소(설계서 5-2)

    /**
     * PG 취소가 확인된 뒤 주문 CANCELLED 전이와 같은 트랜잭션에서 — 그룹·항목에 취소의 사실을 남긴다.
     * 그 주문에 걸린 검토 중 취소 요청은 시스템이 닫는다(VOIDED) — 남겨 두면 취소된 그룹에 「검토 중」이 붙고,
     * 승인하면 0원 환불 큐가 선다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyConsumerCancel(Long orderId, LocalDateTime now) {
        cancelRequestRepository.voidPendingByOrder(orderId, now);
        List<Long> targetIds = deliveryGroupRepository.findByOrderId(orderId).stream()
                .filter(g -> FulfillmentStatus.WORKABLE.contains(g.getFulfillmentStatus()))
                .map(OrderDeliveryGroup::getId)
                .toList();
        if (targetIds.isEmpty()) {
            return;
        }
        deliveryGroupRepository.cancelByConsumer(orderId, now);
        orderProductRepository.fillCancelMetaByOrder(orderId, OrderCancelType.CONSUMER, now);
        for (Long groupId : targetIds) {
            appendHistory(groupId, FulfillmentEventType.CANCELLED_BY_CONSUMER, FulfillmentActorType.CONSUMER, null,
                    null, now);
        }
    }

    // ------------------------------------------------------------------ 항목 취소 + 재고 원복

    /**
     * 항목 단위 취소 확정 — 조건부 UPDATE 1행일 때만 재고를 되돌린다(1회 규칙 · {@code StockReleaser}와 같은 수법).
     * 진행 중 공구면 되돌아간 재고가 다시 팔린다. 호출 전 variantId 오름차순 정렬은 호출자가 한다(잠금 순서).
     *
     * @return 실제로 취소돼 환불 대상이 된 항목만
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<OrderProduct> cancelItemsWithRestock(List<OrderProduct> items, OrderCancelType cancelType,
                                                     LocalDateTime now) {
        return items.stream()
                .sorted(Comparator.comparing(OrderProduct::getVariantId))
                .filter(item -> {
                    if (orderProductRepository.cancelItem(item.getId(), cancelType, now) != 1) {
                        return false;
                    }
                    productVariantRepository.restoreStock(item.getVariantId(), item.getQuantity());
                    return true;
                })
                .toList();
    }

    /** 일부만 보낸 하위주문의 판매 취소 결과 — 취소된 항목 수와 환불액. */
    public record PartialCancel(int cancelledCount, int refundAmount) {
    }

    /**
     * 판매 취소는 아직 보내지 않은 항목만(AH-15 6번) — 이미 보낸 항목이 살아 있는 하위주문이면 남은 항목만 취소 · 환불하고 상태를 다시
     * 계산한다. 배송비는 돌려주지 않는다(하위주문의 모든 항목이 끝날 때 마지막 환불에 더한다 · 13번).
     *
     * @param marketId 브랜드면 그 마켓, 운영자면 null
     * @return 보낸 항목이 없으면 null — 부른 쪽이 하위주문 전체를 취소한다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PartialCancel cancelUnshipped(Long deliveryGroupId, Long marketId, FulfillmentActorType actor,
                                         showroomz.domain.order.type.SellerCancelReason reason, String message,
                                         LocalDateTime now) {
        if (deliveryGroupRepository.findForUpdate(deliveryGroupId).isEmpty()) {
            return null;
        }
        List<OrderProduct> paid = orderProductRepository.findByDeliveryGroupIds(List.of(deliveryGroupId)).stream()
                .filter(item -> item.getStatus() == OrderProductStatus.PAID).toList();
        if (paid.stream().noneMatch(OrderProduct::isShipped)) {
            return null;
        }
        List<OrderProduct> unshipped = paid.stream().filter(item -> !item.isShipped()).toList();
        if (unshipped.isEmpty() || deliveryGroupRepository.countShippable(deliveryGroupId, marketId) != 1) {
            return new PartialCancel(0, 0);
        }
        int amount = itemsAmount(cancelItemsWithRestock(unshipped, OrderCancelType.SELLER_DIRECT, now));
        deliveryGroupRepository.recordPartialSellerCancel(deliveryGroupId, actor, reason, message);
        enqueueRefund(deliveryGroupRepository.findById(deliveryGroupId).orElseThrow(),
                RefundTaskSource.SELLER_DIRECT_CANCEL, null, amount);
        progress.refresh(deliveryGroupId, now);
        return new PartialCancel(unshipped.size(), amount);
    }

    /**
     * 하위주문의 모든 항목이 취소 · 환불될 때 마지막 환불에 더할 배송비 — 낸 배송비와, 앞선 일부 취소에서 뺐던 최초 배송비(AH-23).
     * 뺐던 배송비는 여기서 0으로 돌린다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int lastRefundShippingFee(OrderDeliveryGroup group) {
        int fee = group.getDeliveryFee() + group.getShippingFeeDeductedAmount();
        if (group.getShippingFeeDeductedAmount() > 0) {
            deliveryGroupRepository.clearCancelShippingFeeDeducted(group.getId());
        }
        return fee;
    }

    /**
     * 송장 한 장의 환불(AH-15 13번) — 그 송장의 항목 금액만. 이 환불로 하위주문의 모든 항목이 끝나면 배송비를 더하고 하위주문을 취소로
     * 닫는다. 상품이 돌아오지 않았거나 상태를 모르므로 재고는 되돌리지 않는다.
     *
     * @return 환불액
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int refundShipment(showroomz.domain.order.entity.OrderShipment shipment, OrderCancelType cancelType,
                              RefundTaskSource source, String reason, LocalDateTime now) {
        Long groupId = shipment.getDeliveryGroupId();
        Long shipmentId = shipment.getId();
        shipmentRepository.saveAndFlush(shipment);
        int amount = 0;
        for (OrderProduct item : orderProductRepository.findByDeliveryGroupIds(List.of(groupId))) {
            if (shipmentId.equals(item.getShipmentId())
                    && orderProductRepository.cancelItem(item.getId(), cancelType, now) == 1) {
                amount += item.getPrice() * item.getQuantity();
            }
        }
        if (amount == 0) {
            return 0;
        }
        if (orderProductRepository.countActiveByGroup(groupId) == 0
                && deliveryGroupRepository.cancelByShipmentRefund(groupId, cancelType, reason, now) == 1) {
            amount += lastRefundShippingFee(deliveryGroupRepository.findById(groupId).orElseThrow());
        }
        enqueueRefund(deliveryGroupRepository.findById(groupId).orElseThrow(), source, shipmentId, amount);
        progress.refresh(groupId, now);
        return amount;
    }

    private static int itemsAmount(List<OrderProduct> items) {
        return items.stream().mapToInt(item -> item.getPrice() * item.getQuantity()).sum();
    }

    /**
     * 환불 큐 적재 — <b>PG 즉시 자동 환불</b>(1009 기획 수정본 2-2). 커밋 직후 {@code RefundExecutor}가 포트원 부분 취소로
     * 돌려준다. 브랜드는 여전히 환불을 실행하지 않는다(§34-8) — 큐를 쌓을 뿐 집행 주체는 시스템이다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OrderRefundTask enqueueRefund(OrderDeliveryGroup group, RefundTaskSource source, Long sourceId,
                                         int refundAmount) {
        return enqueue(OrderRefundTask.builder()
                .deliveryGroup(group)
                .order(group.getOrder())
                .source(source)
                .sourceId(sourceId)
                .refundAmount(refundAmount)
                .origin(RefundTaskOrigin.PG_AUTO)
                .paymentId(group.getOrder().getPaidPaymentId())
                .partialCancel(isPartial(group.getOrder().getPaidPaymentId(), refundAmount))
                .build());
    }

    /**
     * 운영자 사유 환불 편입(어드민 06a B5 · 06b B2) — 반려 이의 인용 · 구매확정 후 하자 · 위해성 리콜. <b>편입만</b> 한다 — 돈은
     * 어드민 환불 관리의 재확인 다이얼로그에서만 나간다(편입과 집행을 나눈다).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OrderRefundTask enqueueOperatorRefund(OrderDeliveryGroup group, Long sourceId, int refundAmount,
                                                 OperatorRefundReason reason, String detail, Long operatorId,
                                                 LocalDateTime now) {
        OrderRefundTask task = enqueue(OrderRefundTask.builder()
                .deliveryGroup(group)
                .order(group.getOrder())
                .source(RefundTaskSource.OPERATOR_REASON)
                .sourceId(sourceId)
                .refundAmount(refundAmount)
                .origin(RefundTaskOrigin.OPERATOR)
                .paymentId(group.getOrder().getPaidPaymentId())
                .partialCancel(isPartial(group.getOrder().getPaidPaymentId(), refundAmount))
                .reasonCode(reason)
                .reasonDetail(detail)
                .requestedBy(operatorId)
                .build());
        appendHistory(group.getId(), FulfillmentEventType.REFUND_ENQUEUED_BY_OPERATOR, FulfillmentActorType.ADMIN,
                operatorId, String.format("%s · %s · %,d원", task.refundNo(), reason.getLabel(), refundAmount), now);
        return task;
    }

    /**
     * 결제완료 소비자 취소(준비 시작 전 · 결제 전액 취소)의 <b>기록 행</b> — 큐를 거치지 않은 PG 환불을 어드민 환불 관리 완료 탭에
     * 보이려고 취소가 확인된 트랜잭션 안에서 하위주문마다 DONE 으로 적는다(39 설계서 0-4 · P3). 금액 = 하위주문 항목 합(공구가) +
     * 배송비. <b>합이 결제액과 다르면 적지 않는다</b> — 주문 단위 할인 등 나눌 규칙이 없는 금액이 끼어든 것이다(39 설계서 7-3 #2).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordConsumerCancelRefunds(Long orderId, String paymentId, Long paymentCancelId, int paymentAmount,
                                            LocalDateTime now) {
        List<OrderDeliveryGroup> groups = deliveryGroupRepository.findByOrderId(orderId);
        if (groups.isEmpty()) {
            return;
        }
        Map<Long, Integer> goods = new HashMap<>();
        for (OrderProduct item : orderProductRepository.findByDeliveryGroupIds(
                groups.stream().map(OrderDeliveryGroup::getId).toList())) {
            goods.merge(item.getDeliveryGroup().getId(), item.getPrice() * item.getQuantity(), Integer::sum);
        }
        Map<OrderDeliveryGroup, Integer> amounts = new java.util.LinkedHashMap<>();
        for (OrderDeliveryGroup group : groups) {
            amounts.put(group, goods.getOrDefault(group.getId(), 0)
                    + (group.getDeliveryFee() == null ? 0 : group.getDeliveryFee()));
        }
        int sum = amounts.values().stream().mapToInt(Integer::intValue).sum();
        if (sum != paymentAmount) {
            log.warn("결제완료 소비자 취소 기록 생략 — 하위주문 합이 결제액과 다르다 - orderId: {}, 합: {}, 결제액: {}", orderId,
                    sum, paymentAmount);
            return;
        }
        amounts.forEach((group, amount) -> refundTaskRepository.save(OrderRefundTask.recorded(group, group.getOrder(),
                RefundTaskSource.USER_CANCEL_BEFORE_PREPARE, null, amount, paymentId, RefundPaymentKind.ORIGINAL,
                paymentCancelId, now)));
    }

    /**
     * 원래 결제 — [결제액, PG 로 더 돌려줄 수 있는 금액(취소 가능 잔액 − 집행 대기 환불)]. {@link #enqueueRefundSplit}가 PG 취소분과
     * 계좌 송금분을 가르는 셈과 같다 — 판정 전 운임 미리보기(58 계획 5-4)가 쓴다. 결제가 없는 주문이면 null.
     */
    @Transactional(readOnly = true)
    public long[] paymentRefundable(OrderDeliveryGroup group) {
        String paymentId = group.getOrder().getPaidPaymentId();
        return paymentId == null ? null : paymentRepository.findById(paymentId)
                .map(payment -> new long[]{payment.getAmount() == null ? 0L : payment.getAmount(),
                        Math.max(0L, payment.cancellableAmount() - refundTaskRepository.sumOutstandingByPayment(paymentId))})
                .orElse(null);
    }

    /**
     * 환불 편입 — 원래 결제액을 넘는 부분은 운영자 계좌 송금 행으로 나눈다(1021 설계서 4-5 · 결정 노트 기-93 보완). 넘는 금액이 없으면
     * {@link #enqueueRefund}와 같다.
     *
     * @return PG 취소 행(없으면 null)과 송금 행(없으면 null)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SplitRefund enqueueRefundSplit(OrderDeliveryGroup group, RefundTaskSource source, Long sourceId,
                                          int refundAmount, String transferDetail) {
        String paymentId = group.getOrder().getPaidPaymentId();
        long available = paymentId == null ? refundAmount : paymentRepository.findById(paymentId)
                .map(payment -> Math.max(0L, payment.cancellableAmount() - refundTaskRepository.sumOutstandingByPayment(paymentId)))
                .orElse((long) refundAmount);
        int pgAmount = (int) Math.min(refundAmount, available);
        int excess = refundAmount - pgAmount;
        OrderRefundTask pg = pgAmount > 0 || excess == 0 ? enqueueRefund(group, source, sourceId, pgAmount) : null;
        OrderRefundTask transfer = excess > 0
                ? refundTaskRepository.save(OrderRefundTask.bankTransfer(group, source, sourceId, excess, transferDetail))
                : null;
        return new SplitRefund(pg, transfer);
    }

    public record SplitRefund(OrderRefundTask pg, OrderRefundTask transfer) {
    }

    private boolean isPartial(String paymentId, int refundAmount) {
        return paymentId != null && paymentRepository.findById(paymentId)
                .map(payment -> payment.getAmount() != null && refundAmount < payment.getAmount()).orElse(false);
    }

    private OrderRefundTask enqueue(OrderRefundTask task) {
        OrderRefundTask saved = refundTaskRepository.save(task);
        eventPublisher.publishEvent(new RefundTaskEnqueuedEvent(saved.getId(), saved.getOrigin()));
        return saved;
    }

    // ------------------------------------------------------------------ 구매확정(설계서 3-4)

    @Transactional(readOnly = true)
    public List<Long> findIdsToConfirm(LocalDateTime threshold, int limit) {
        return deliveryGroupRepository.findIdsToConfirm(threshold, PageRequest.of(0, limit));
    }

    /** DELIVERED + N일 → CONFIRMED. 미취소 항목을 함께 PURCHASE_CONFIRMED 로 올린다. */
    @Transactional
    public boolean confirmPurchase(Long deliveryGroupId, LocalDateTime now, LocalDateTime threshold) {
        if (deliveryGroupRepository.confirmPurchase(deliveryGroupId, now, threshold) != 1) {
            return false;
        }
        orderProductRepository.transitionByGroup(deliveryGroupId, EnumSet.of(OrderProductStatus.PAID),
                OrderProductStatus.PURCHASE_CONFIRMED);
        appendHistory(deliveryGroupId, FulfillmentEventType.PURCHASE_CONFIRMED, FulfillmentActorType.SYSTEM, null,
                null, now);
        return true;
    }

    @Transactional(readOnly = true)
    public List<Long> findIdsToConfirmUndelivered(LocalDateTime shippedBefore, int limit) {
        return deliveryGroupRepository.findIdsToConfirmUndelivered(shippedBefore, PageRequest.of(0, limit));
    }

    /**
     * 배송완료 미확인 자동 구매확정(대표 결정 2026-11-10) — 송장 등록 + N일(기본 28)이 지나도 배송완료가 확인되지 않은 배송중
     * 하위주문. 미취소 항목을 PURCHASE_CONFIRMED 로 올리는 것은 배송완료 + 7일 확정과 같다.
     */
    @Transactional
    public boolean confirmUndelivered(Long deliveryGroupId, LocalDateTime now, LocalDateTime shippedBefore) {
        if (deliveryGroupRepository.confirmUndelivered(deliveryGroupId, now, shippedBefore) != 1) {
            return false;
        }
        orderProductRepository.transitionByGroup(deliveryGroupId, EnumSet.of(OrderProductStatus.PAID),
                OrderProductStatus.PURCHASE_CONFIRMED);
        appendHistory(deliveryGroupId, FulfillmentEventType.PURCHASE_CONFIRMED, FulfillmentActorType.SYSTEM, null,
                "배송완료 미확인 · 송장 등록 + " + orderProperties.getPurchaseConfirmUndeliveredDays() + "일 자동 구매확정", now);
        return true;
    }

    /**
     * 단건 구매확정 시도(35 설계서 3-6) — 배치와 같은 조건부 UPDATE 를 그 자리에서 연다. 클레임이 구매확정 보류를 푸는
     * 순간(검수 거절 · 철회 · 자동 취소)에 부른다 — 기준 시각 + N일이 이미 지났고 다른 보류 클레임이 없으면 배치 회차를
     * 기다리지 않고 확정된다. 조건이 안 맞으면 아무 일도 없다.
     */
    @Transactional
    public boolean confirmIfDue(Long deliveryGroupId, LocalDateTime now) {
        return confirmPurchase(deliveryGroupId, now, now.minusDays(orderProperties.getPurchaseConfirmDays()));
    }

    // ------------------------------------------------------------------ 구매확정 타이머 정지 · 재개(1009 기획 수정본 4절)

    /** 반품·교환 접수 — 그 하위주문의 구매확정 타이머를 멈춘다. 이미 멈춰 있으면 먼저 멈춘 시각을 유지한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void pauseConfirmTimer(Long deliveryGroupId, LocalDateTime now) {
        deliveryGroupRepository.pauseConfirmTimer(deliveryGroupId, now);
    }

    /**
     * 진행 중 클레임이 없어졌으면 재개 — 정지한 시간만큼 기산점을 밀어 「남은 일수부터」 다시 센다(철회 · 자동 취소 · 반려 ·
     * 환불 완료). 재개 뒤 예정이 이미 지났으면 그 자리에서 확정한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void resumeConfirmTimerIfIdle(Long deliveryGroupId, LocalDateTime now) {
        OrderDeliveryGroup group = deliveryGroupRepository.findById(deliveryGroupId).orElse(null);
        if (group != null && group.getConfirmPausedAt() != null
                && !deliveryGroupRepository.existsTimerHoldingClaim(deliveryGroupId)) {
            LocalDateTime pausedAt = group.getConfirmPausedAt();
            LocalDateTime base = group.confirmBaseAt();
            if (base != null && now.isAfter(pausedAt)) {
                base = base.plus(java.time.Duration.between(pausedAt, now));
            }
            deliveryGroupRepository.resumeConfirmTimer(deliveryGroupId, pausedAt, base, null);
        }
        confirmIfDue(deliveryGroupId, now);
    }

    /**
     * 교환 재발송 도착 — 구매확정을 도착 시각부터 7일 새로 센다(35 설계서 3-4 · 「교환 완료일부터 7일 새로 시작」). 같은 하위주문에
     * 다른 클레임이 아직 진행 중이면 정지는 유지하되 정지 시계를 지금부터 다시 잰다(새 기산점에 지난 정지 시간을 더하지 않는다).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restartConfirmTimer(Long deliveryGroupId, LocalDateTime deliveredAt, LocalDateTime now) {
        deliveryGroupRepository.restartConfirmTimer(deliveryGroupId, deliveredAt);
        OrderDeliveryGroup group = deliveryGroupRepository.findById(deliveryGroupId).orElse(null);
        if (group == null || group.getConfirmPausedAt() == null) {
            return;
        }
        boolean stillHeld = deliveryGroupRepository.existsTimerHoldingClaim(deliveryGroupId);
        deliveryGroupRepository.resumeConfirmTimer(deliveryGroupId, group.getConfirmPausedAt(), group.confirmBaseAt(),
                stillHeld ? now : null);
    }

    // ------------------------------------------------------------------ 배송 추적(설계서 3-3)

    @Transactional(readOnly = true)
    public List<OrderDeliveryGroup> findTrackingTargets(int limit) {
        return findTrackingTargets(0L, limit);
    }

    /** 소비자 선택 개방 알림을 찾는 창(일) — 배치가 이만큼 멈춰 있었으면 그 사이 개방분은 알림 없이 지나간다. */
    static final int STALL_CHOICE_NOTICE_WINDOW_DAYS = 3;

    /**
     * 추적 정지 소비자 선택이 열린 하위주문에 소비자 알림(통합 요청 C5) — 감시 배치 회차마다 부른다. 선택 기한은 배송완료 미확인 자동
     * 구매확정 시각(송장 등록 + N일)이다 — 그때까지 고르지 않으면 확정된다.
     *
     * @return 알림을 보낸(또는 이미 보낸) 하위주문 수
     */
    @Transactional
    public int notifyStallChoicesOpened(LocalDateTime now) {
        List<OrderDeliveryGroup> opened = deliveryGroupRepository.findStallChoicesOpened(
                now.minusDays(STALL_CHOICE_NOTICE_WINDOW_DAYS), now, PageRequest.of(0, 500));
        for (OrderDeliveryGroup group : opened) {
            LocalDateTime due = group.getShippedAt() == null ? null
                    : group.getShippedAt().plusDays(orderProperties.getPurchaseConfirmUndeliveredDays());
            orderNotifications.onStallChoiceOpened(group, null, group.getStallChoiceOpenAt(), due);
        }
        List<showroomz.domain.order.entity.OrderShipment> shipments = shipmentRepository.findStallChoicesOpened(
                now.minusDays(STALL_CHOICE_NOTICE_WINDOW_DAYS), now, PageRequest.of(0, 500));
        for (showroomz.domain.order.entity.OrderShipment shipment : shipments) {
            OrderDeliveryGroup group = deliveryGroupRepository.findById(shipment.getDeliveryGroupId()).orElseThrow();
            LocalDateTime due = group.getShippedAt() == null ? null
                    : group.getShippedAt().plusDays(orderProperties.getPurchaseConfirmUndeliveredDays());
            orderNotifications.onStallChoiceOpened(group, shipment.getId(), shipment.getStallChoiceOpenAt(), due);
        }
        return opened.size() + shipments.size();
    }

    /** {@code afterId} 초과분을 id 오름차순으로 — 감시 배치가 마지막 id 를 넘기며 대상 전량을 돈다. */
    @Transactional(readOnly = true)
    public List<OrderDeliveryGroup> findTrackingTargets(long afterId, int limit) {
        return deliveryGroupRepository.findTrackingTargets(
                EnumSet.of(FulfillmentStatus.SHIPPING, FulfillmentStatus.RETURNING), afterId, PageRequest.of(0, limit));
    }

    /**
     * 추적 1건 반영 — 포트 호출은 트랜잭션 밖(호출자)이고 여기는 판정·전이만 한다.
     * {@code target}은 폴링 시점의 스냅샷이다 — 전이의 진위는 조건부 UPDATE 가 다시 가린다.
     */
    @Transactional
    public void applyTracking(OrderDeliveryGroup target, Optional<TrackSnapshot> result, LocalDateTime now,
                              int pickupAlertHours, int stallAlertDays) {
        applyTracking(target, result, now, pickupAlertHours, stallAlertDays, true);
    }

    /** @param judgeAlerts false 면 배송 이상(집화 확인 필요 · 추적 정지)을 새로 판정하지 않는다 — 추적 연동 장애 중(1017 설계서 6-3) */
    @Transactional
    public void applyTracking(OrderDeliveryGroup target, Optional<TrackSnapshot> result, LocalDateTime now,
                              int pickupAlertHours, int stallAlertDays, boolean judgeAlerts) {
        Long id = target.getId();
        if (target.getFulfillmentStatus() == FulfillmentStatus.SHIPPING && shipmentRepository.countByDeliveryGroupId(id) > 1) {
            // 송장이 여러 장이면 송장마다 판단한다(AH-15 7번).
            shipmentRepository.findByDeliveryGroupId(id).stream()
                    .filter(s -> s.isInvoice(target.getCarrier(), target.getTrackingNumber())).findFirst()
                    .ifPresent(s -> applyShipmentTracking(s, result, now, pickupAlertHours, stallAlertDays, judgeAlerts));
            return;
        }
        applyGroupTracking(target, result, now, pickupAlertHours, stallAlertDays, judgeAlerts);
        mirrorSingleShipment(id);
    }

    /** 송장이 한 장인 하위주문 — 판정한 값을 송장 행에도 남긴다(화면의 송장 상태). */
    private void mirrorSingleShipment(Long deliveryGroupId) {
        List<showroomz.domain.order.entity.OrderShipment> list = shipmentRepository.findByDeliveryGroupId(deliveryGroupId);
        OrderDeliveryGroup group = list.size() != 1 ? null : deliveryGroupRepository.findById(deliveryGroupId).orElse(null);
        if (group != null) {
            list.get(0).mirror(group.getTrackingAlert(), group.getReturnDetectedAt(), group.getReturnCompletedAt());
            shipmentRepository.save(list.get(0));
        }
    }

    /** 송장이 한 장(또는 이관 전)인 하위주문의 추적 반영. */
    private void applyGroupTracking(OrderDeliveryGroup target, Optional<TrackSnapshot> result, LocalDateTime now,
                                    int pickupAlertHours, int stallAlertDays, boolean judgeAlerts) {
        Long id = target.getId();
        // 폴링 당시의 송장 — 전이 WHERE 에 넣어 그사이 송장이 수정됐으면 0행이 된다(N11).
        DeliveryCarrier carrier = target.getCarrier();
        String trackingNumber = target.getTrackingNumber();
        if (result.isEmpty() || result.get().lastEventAt() == null) {
            // 이벤트 없음 — 집화 스캔 전에는 데이터가 없는 게 정상. 24시간이 지나야 1단 경고다(§34-6).
            if (judgeAlerts && target.getFulfillmentStatus() == FulfillmentStatus.SHIPPING
                    && target.getLastTrackingAt() == null
                    && target.getShippedAt() != null
                    && !target.getShippedAt().plusHours(pickupAlertHours).isAfter(now)
                    && deliveryGroupRepository.setTrackingAlert(id, carrier, trackingNumber,
                    TrackingAlert.PICKUP_UNCONFIRMED) == 1) {
                appendHistory(id, FulfillmentEventType.PICKUP_UNCONFIRMED, FulfillmentActorType.TRACKER, null, null, now);
            }
            return;
        }

        TrackSnapshot snapshot = result.get();
        if (deliveryGroupRepository.touchTracking(id, carrier, trackingNumber, snapshot.lastEventAt()) != 1) {
            return; // 송장이 바뀌었거나 추적 대상 상태를 벗어났다 — 이 결과는 지금 송장의 것이 아니다.
        }
        // 소비자 앱 배송 조회가 읽는 이력 — 화면은 택배 API 를 부르지 않는다(앱 클레임 설계서 1-6).
        trackingEventRecorder.record(carrier, trackingNumber, snapshot.events());
        shipmentService.touchRepresentative(id, carrier, trackingNumber, snapshot.lastEventAt(), lastLocation(snapshot));

        if (snapshot.returnCompleted() && target.getFulfillmentStatus() == FulfillmentStatus.RETURNING) {
            if (deliveryGroupRepository.markReturnCompleted(id, carrier, trackingNumber, now) == 1) {
                // 반송은 환불로 종결 — 이 주문으로 재발송하지 않는다. 금액은 예정액(왕복 배송비 차감은 약관 근거 대기).
                enqueueRefund(target, RefundTaskSource.RETURN_COMPLETED, null, activeItemsAmount(id) + target.getDeliveryFee());
                appendHistory(id, FulfillmentEventType.RETURN_COMPLETED, FulfillmentActorType.TRACKER, null, null, now);
            }
            return;
        }
        if (snapshot.returnDetected() && target.getFulfillmentStatus() == FulfillmentStatus.SHIPPING) {
            if (deliveryGroupRepository.markReturning(id, carrier, trackingNumber, now) == 1) {
                appendHistory(id, FulfillmentEventType.RETURN_DETECTED, FulfillmentActorType.TRACKER, null, null, now);
            }
            return;
        }
        if (snapshot.deliveredAt() != null && target.getFulfillmentStatus() == FulfillmentStatus.SHIPPING) {
            shipmentService.markRepresentativeDelivered(id, carrier, trackingNumber, snapshot.deliveredAt());
            if (deliveryGroupRepository.markDeliveredByTracker(id, carrier, trackingNumber, snapshot.deliveredAt()) == 1) {
                Long shipmentId = shipmentService.idOf(id, carrier, trackingNumber);
                if (shipmentId == null) {
                    appendHistory(id, FulfillmentEventType.DELIVERED, FulfillmentActorType.TRACKER, null, "자동 확인", now);
                } else {
                    appendShipmentHistory(id, shipmentId, FulfillmentEventType.DELIVERED, FulfillmentActorType.TRACKER, null,
                            "자동 확인", now);
                }
            }
            return;
        }

        // 2단 — 집화 후 N일 갱신 없음. 1단과 달리 이벤트가 있던 송장이다.
        if (target.getFulfillmentStatus() == FulfillmentStatus.SHIPPING
                && !snapshot.lastEventAt().plusDays(stallAlertDays).isAfter(now)) {
            // 판정을 멈춘 동안에도 기존 배지는 그대로 둔다(아래 「재개 — 해제」로 내려가지 않는다).
            if (judgeAlerts
                    && deliveryGroupRepository.setTrackingAlert(id, carrier, trackingNumber, TrackingAlert.STALLED) == 1) {
                appendHistory(id, FulfillmentEventType.TRACKING_STALLED, FulfillmentActorType.TRACKER, null, null, now);
                // 소비자 선택은 판정 + N일에 열린다(1021 기-15 【잠정】) — 그 전에 추적이 다시 움직이면 해제와 함께 닫힌다.
                deliveryGroupRepository.openStallChoice(id, now.plusDays(trackerProperties.getConsumerChoiceDays()));
            }
            return;
        }
        // 이벤트 재개 — 배지 해제(해제 이력은 두지 않는다 — 소음).
        deliveryGroupRepository.clearTrackingAlert(id, carrier, trackingNumber);
    }

    // ------------------------------------------------------------------ 송장마다 추적(AH-15 · 요청서 7 · 13번)

    /** 송장마다 추적할 송장 — 일부만 보낸 하위주문의 송장 · 송장이 여러 장인 하위주문의 송장 전부. */
    @Transactional(readOnly = true)
    public List<showroomz.domain.order.entity.OrderShipment> findShipmentTrackingTargets(long afterId, int limit) {
        return shipmentRepository.findShipmentTrackingTargets(afterId, PageRequest.of(0, limit));
    }

    /**
     * 송장 1장 반영 — 위치 · 배송 이상 · 반송 · 도착을 그 송장에 남긴다. 도착하면 하위주문 상태를 다시 계산하고(모두 도착해야 배송완료),
     * 반송이 끝나면 그 송장의 항목만 환불한다. 조회가 멈추면 소비자 선택도 송장마다 연다.
     */
    @Transactional
    public void applyShipmentTracking(showroomz.domain.order.entity.OrderShipment target, Optional<TrackSnapshot> result,
                                      LocalDateTime now, int pickupAlertHours, int stallAlertDays, boolean judgeAlerts) {
        var shipment = shipmentRepository.findForUpdate(target.getId()).orElse(null);
        if (shipment == null || shipment.isDelivered() || shipment.getReturnCompletedAt() != null
                || !shipment.isInvoice(target.getCarrier(), target.getTrackingNumber())) {
            return;
        }
        Long groupId = shipment.getDeliveryGroupId();
        Long shipmentId = shipment.getId();
        String invoice = shipment.getCarrier().getLabel() + " " + shipment.getTrackingNumber();
        if (result.isEmpty() || result.get().lastEventAt() == null) {
            if (judgeAlerts && shipment.getLastTrackingAt() == null && shipment.getTrackingAlert() == null
                    && !shipment.getShippedAt().plusHours(pickupAlertHours).isAfter(now)) {
                shipment.markAlert(TrackingAlert.PICKUP_UNCONFIRMED);
                appendShipmentHistory(groupId, shipmentId, FulfillmentEventType.PICKUP_UNCONFIRMED,
                        FulfillmentActorType.TRACKER, null, invoice, now);
            }
            return;
        }
        TrackSnapshot snapshot = result.get();
        trackingEventRecorder.record(shipment.getCarrier(), shipment.getTrackingNumber(), snapshot.events());
        shipment.touch(snapshot.lastEventAt(), lastLocation(snapshot));
        if (snapshot.returnCompleted() && shipment.getReturnDetectedAt() != null) {
            shipment.markReturnCompleted(now);
            int amount = refundShipment(shipment, OrderCancelType.RETURNED_TO_SENDER, RefundTaskSource.RETURN_COMPLETED,
                    "배송 반송", now);
            appendShipmentHistory(groupId, shipmentId, FulfillmentEventType.RETURN_COMPLETED, FulfillmentActorType.TRACKER,
                    null, invoice + String.format(" · 환불 %,d원", amount), now);
            return;
        }
        if (snapshot.returnDetected()) {
            if (shipment.getReturnDetectedAt() == null) {
                shipment.markReturnDetected(now);
                appendShipmentHistory(groupId, shipmentId, FulfillmentEventType.RETURN_DETECTED,
                        FulfillmentActorType.TRACKER, null, invoice, now);
            }
            return;
        }
        if (snapshot.deliveredAt() != null) {
            shipment.markDelivered(snapshot.deliveredAt());
            shipmentRepository.saveAndFlush(shipment);
            appendShipmentHistory(groupId, shipmentId, FulfillmentEventType.DELIVERED, FulfillmentActorType.TRACKER, null,
                    "자동 확인 · " + invoice, now);
            progress.refresh(groupId, null);
            return;
        }
        if (!snapshot.lastEventAt().plusDays(stallAlertDays).isAfter(now)) {
            if (judgeAlerts && shipment.markStalled(now.plusDays(trackerProperties.getConsumerChoiceDays()))) {
                appendShipmentHistory(groupId, shipmentId, FulfillmentEventType.TRACKING_STALLED,
                        FulfillmentActorType.TRACKER, null, invoice, now);
            }
            return;
        }
        shipment.resumeTracking();
    }

    private static String lastLocation(TrackSnapshot snapshot) {
        List<showroomz.global.delivery.tracker.DeliveryTrackerPort.TrackEvent> events = snapshot.events();
        return events.isEmpty() ? null : events.get(events.size() - 1).location();
    }

    private int activeItemsAmount(Long deliveryGroupId) {
        return orderProductRepository.findByDeliveryGroupIds(List.of(deliveryGroupId)).stream()
                .filter(item -> item.getStatus() != OrderProductStatus.CANCELLED)
                .mapToInt(item -> item.getPrice() * item.getQuantity())
                .sum();
    }
}
