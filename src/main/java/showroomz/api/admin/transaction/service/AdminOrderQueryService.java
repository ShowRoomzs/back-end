package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberMasker;
import showroomz.api.admin.common.AdminPrivacySessions;
import showroomz.api.admin.transaction.dto.AdminOrderDto;
import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.order.entity.DeliveryTrackingEvent;
import showroomz.domain.order.entity.Order;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.service.OrderCancelRequestService;
import showroomz.domain.order.entity.OrderCancelRequestItem;
import showroomz.domain.order.entity.OrderClaimCharge;
import showroomz.domain.order.entity.OrderClaimPayment;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderFulfillmentHistory;
import showroomz.domain.order.entity.OrderPrivacyAccessLog;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.order.repository.AdminOrderSearchCondition;
import showroomz.domain.order.repository.DeliveryTrackingEventRepository;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderClaimChargeRepository;
import showroomz.domain.order.repository.OrderClaimPaymentRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderFulfillmentHistoryRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.repository.OrderRepository;
import showroomz.domain.order.service.port.OrderSettlementReader;
import showroomz.domain.order.type.AdminOrderTab;
import showroomz.domain.order.type.ClaimChargeType;
import showroomz.domain.order.type.ClaimPaymentStatus;
import showroomz.domain.order.type.ClaimResult;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.RefundTaskStatus;
import showroomz.domain.order.type.TrackingAlert;
import showroomz.domain.payment.entity.Payment;
import showroomz.domain.payment.repository.PaymentRepository;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 어드민 주문 조회(06a · 1009 기획 수정본 8-1) — 전 브랜드 · 전 공구 주문의 조회 입구. 운영자 조치는 상세의 {@code actions}로만
 * 시작한다. 금액 · 상태 · 기한은 파트너센터와 같은 원천(하위주문 · 취소 요청 · 환불 큐)을 읽는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderQueryService {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM.dd");

    private final OrderRepository orderRepository;
    private final showroomz.domain.order.service.OrderShipmentService shipmentService;
    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderProductRepository orderProductRepository;
    private final OrderCancelRequestRepository cancelRequestRepository;
    private final OrderRefundTaskRepository refundTaskRepository;
    private final OrderFulfillmentHistoryRepository historyRepository;
    private final PaymentRepository paymentRepository;
    private final OrderClaimRepository claimRepository;
    private final OrderClaimChargeRepository chargeRepository;
    private final OrderClaimPaymentRepository claimPaymentRepository;
    private final OneToOneInquiryRepository inquiryRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final DeliveryTrackingEventRepository trackingEventRepository;
    private final OrderProperties orderProperties;
    private final ActOnBehalfPolicy actOnBehalfPolicy;
    private final OperatorRefundLimit refundLimit;
    private final OrderSettlementReader settlementReader;
    private final AdminOrderTodoReader todoReader;
    private final AdminOrderPrivacyService privacyService;
    private final showroomz.domain.order.repository.OrderPrivacyAccessLogRepository privacyLogRepository;
    private final showroomz.api.admin.common.AdminOperatorResolver operators;

    public PageResponse<AdminOrderDto.ListItem> getOrders(AdminOrderDto.SearchParams params, LocalDate from,
                                                          LocalDate to, PagingRequest paging) {
        int size = paging.getSize();
        if (size < 1 || size > orderProperties.getListPageSizeMax()) {
            throw new BusinessException(ErrorCode.ORDER_PAGE_SIZE_INVALID);
        }
        Pageable pageable = PageRequest.of(Math.max(paging.getPage() - 1, 0), size);
        AdminOrderSearchCondition condition = condition(params, from, to);
        Page<Long> ids = deliveryGroupRepository.searchOrderIdsForAdmin(condition, pageable);
        LocalDateTime now = LocalDateTime.now();
        List<Long> orderIds = ids.getContent();
        Map<Long, List<OrderDeliveryGroup>> groupsByOrder = orderIds.isEmpty() ? Map.of()
                : orderIds.stream().collect(Collectors.toMap(id -> id, deliveryGroupRepository::findByOrderId));
        List<OrderDeliveryGroup> pageGroups = groupsByOrder.values().stream().flatMap(List::stream).toList();
        Set<Long> pendingGroupIds = pendingCancelGroupIds(pageGroups);
        // 행 확장(46 수정계획 4-1) — 페이지의 하위주문 전체로 항목 · 공구를 한 번씩 읽는다.
        Map<Long, List<OrderProduct>> itemsByGroup = itemsByGroup(pageGroups);
        Map<Long, GroupBuy> groupBuys = groupBuys(pageGroups);
        // 반품 · 교환 요약(56 C2) — 페이지 주문들의 클레임을 IN 한 번으로 읽어 하위주문별로 나눈다.
        Map<Long, List<OrderClaim>> claimsByGroup = orderIds.isEmpty() ? Map.of()
                : claimRepository.findByOrderIdsWithCollection(orderIds).stream()
                .collect(Collectors.groupingBy(claim -> claim.getDeliveryGroup().getId()));
        Map<Long, Order> orders = orderRepository.findAllById(orderIds).stream()
                .collect(Collectors.toMap(Order::getId, order -> order));
        // 송장마다의 배송 이상(68 계획 · AH-15 7번) — 송장이 여러 장이면 하위주문 칸은 비어 있다.
        Map<Long, List<OrderShipment>> shipmentIssues = shipmentService.liveIssues(pageGroups);
        RowExtras extras = rowExtras(pageGroups);
        List<AdminOrderDto.ListItem> rows = orderIds.stream().map(id -> {
            Order order = orders.get(id);
            List<OrderDeliveryGroup> entities = groupsByOrder.getOrDefault(id, List.of());
            List<AdminOrderDto.GroupSummary> groups = entities.stream()
                    .map(group -> summary(group, itemsByGroup.getOrDefault(group.getId(), List.of()),
                            groupBuyOf(groupBuys, group), pendingGroupIds.contains(group.getId()),
                            claimSummary(claimsByGroup.getOrDefault(group.getId(), List.of())),
                            shipmentIssue(group, shipmentIssues), extras, now))
                    .toList();
            int attention = (int) entities.stream()
                    .filter(group -> needsAttention(group, pendingGroupIds.contains(group.getId()), now)
                            || shipmentIssue(group, shipmentIssues) != null).count();
            return new AdminOrderDto.ListItem(order.getId(), order.getOrderNumber(), order.getPaidAt(),
                    order.getRecipientName(), order.getTotalAmount(), groups, attention);
        }).toList();
        return PageResponse.of(new PageImpl<>(rows, pageable, ids.getTotalElements()));
    }

    /**
     * 탭 건수 — 브랜드 · 기간 · 검색은 같고 탭만 바꿔 센다(상태 셀렉트는 무시). 상태 셀렉트 · 이상 유형 셀렉트 건수(46 수정계획
     * 4-3)도 같은 조건에서 센다 — 각 값은 그 값을 골랐을 때의 목록 건수와 같다.
     */
    public AdminOrderDto.SummaryResponse getSummary(AdminOrderDto.SearchParams params, LocalDate from, LocalDate to) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (AdminOrderTab tab : AdminOrderTab.values()) {
            counts.put(tab.name(), deliveryGroupRepository.countOrdersForAdmin(condition(params.forTab(tab), from, to)));
        }
        Map<FulfillmentStatus, Long> byStatus = deliveryGroupRepository.countOrdersByStatusForAdmin(
                condition(params.forTab(AdminOrderTab.ALL), from, to));
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (FulfillmentStatus status : FulfillmentStatus.values()) {
            if (status != FulfillmentStatus.PENDING) { // 결제 전 — 목록에 오지 않는다.
                statusCounts.put(status.name(), byStatus.getOrDefault(status, 0L));
            }
        }
        AdminOrderDto.SearchParams issueTab = params.forTab(AdminOrderTab.DELIVERY_ISSUE);
        Map<TrackingAlert, Long> byAlert = deliveryGroupRepository.countOrdersByTrackingAlertForAdmin(
                condition(issueTab, from, to));
        Map<String, Long> issueCounts = new LinkedHashMap<>();
        for (TrackingAlert alert : TrackingAlert.values()) {
            issueCounts.put(alert.name(), byAlert.getOrDefault(alert, 0L));
        }
        // 「반송 중」은 배지가 아니라 상태다 — 목록은 tab=DELIVERY_ISSUE&status=RETURNING 으로 거른다.
        issueCounts.put(FulfillmentStatus.RETURNING.name(), deliveryGroupRepository.countOrdersForAdmin(
                condition(issueTab.withStatus(FulfillmentStatus.RETURNING), from, to)));
        return new AdminOrderDto.SummaryResponse(counts, statusCounts, issueCounts,
                todoReader.read(LocalDateTime.now()).size());
    }

    /** @param operatorId 받는 사람 정보를 연 운영자인지 본다(68 계획 · AH-21 ④) */
    public AdminOrderDto.DetailResponse getOrder(Long orderId, Long operatorId) {
        Order order = orderRepository.findById(orderId)
                .filter(found -> found.getPaidAt() != null)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();
        List<OrderDeliveryGroup> groups = deliveryGroupRepository.findByOrderId(orderId);
        Map<Long, List<OrderProduct>> itemsByGroup = itemsByGroup(groups);
        Map<Long, OrderCancelRequest> pending = groups.isEmpty() ? Map.of()
                : cancelRequestRepository.findPendingByDeliveryGroupIds(
                        groups.stream().map(OrderDeliveryGroup::getId).toList()).stream()
                .collect(Collectors.toMap(request -> request.getDeliveryGroup().getId(), request -> request,
                        (a, b) -> a));
        Map<Long, List<OrderClaim>> activeClaims = groups.isEmpty() ? Map.of()
                : claimRepository.findOpenByDeliveryGroupIds(groups.stream().map(OrderDeliveryGroup::getId).toList())
                .stream().collect(Collectors.groupingBy(claim -> claim.getDeliveryGroup().getId()));
        Map<Long, GroupBuy> groupBuys = groupBuys(groups);
        Users user = order.getUser();
        Payment paid = order.getPaidPaymentId() == null ? null
                : paymentRepository.findById(order.getPaidPaymentId()).orElse(null);
        // 운영자 사유 환불 상한(46 수정계획 1절) — 결제 단위라 주문당 한 번. 결제가 없으면 null(상한 없음).
        Integer refundable = paid == null ? null : refundLimit.available(paid);
        AdminOrderDto.Payment payment = paid == null ? null : new AdminOrderDto.Payment(
                paid.getPaymentId(), paid.getStatus().name(), paid.methodLabel(), paid.getAmount(),
                paid.getCancelledAmount(), paid.getPaidAt(), refundable);
        List<AdminOrderDto.Inquiry> inquiries = inquiryRepository.findByOrderIdOrderByIdDesc(orderId).stream()
                .map(inquiry -> new AdminOrderDto.Inquiry(inquiry.getId(),
                        showroomz.domain.inquiry.support.OneToOneInquiryNumber.of(inquiry, inquiryRepository),
                        inquiry.getType() == null ? null : inquiry.getType().getDescription(), inquiry.getCreatedAt(),
                        inquiry.isAnswered(), inquiry.isAnswered() ? null : inquiry.getContent()))
                .toList();
        List<OrderPrivacyAccessLog> privacyLogs = privacyLogRepository.findByOrderIdOrderByAccessedAtAscIdAsc(orderId);
        return new AdminOrderDto.DetailResponse(
                order.getId(), order.getOrderNumber(), order.getStatus().name(), order.getPaidAt(),
                new AdminOrderDto.Consumer(user == null ? null : user.getId(),
                        user == null ? null : AdminMemberMasker.writerName(user.getName(), user.getNickname())),
                recipient(order, privacyService.view(orderId, operatorId)),
                payment,
                inquiries.size(),
                inquiries,
                additionalPayments(orderId),
                groups.stream().map(group -> detail(group, itemsByGroup.getOrDefault(group.getId(), List.of()),
                        groupBuyOf(groupBuys, group), pending.get(group.getId()),
                        activeClaims.getOrDefault(group.getId(), List.of()), refundable, privacyLogs, now)).toList());
    }

    private static AdminOrderDto.Recipient recipient(Order order, AdminPrivacySessions.View view) {
        boolean open = view.unmasked();
        boolean hasMemo = order.getDeliveryMemo() != null && !order.getDeliveryMemo().isBlank();
        return new AdminOrderDto.Recipient(order.getRecipientName(),
                open ? AdminMemberMasker.formatPhone(order.getRecipientPhone()) : AdminMemberMasker.maskPhone(order.getRecipientPhone()),
                open ? order.getZipCode() : null,
                open ? order.getAddress() : AdminMemberMasker.maskAddressToDistrict(order.getAddress()),
                open ? order.getDetailAddress() : null, open && hasMemo ? order.getDeliveryMemo() : null, hasMemo,
                new AdminOrderDto.Privacy(view.allowed(), view.unmasked(), view.operatorName(), view.unmaskedAt(),
                        view.expiresAt(), view.remainingSeconds()));
    }

    // ------------------------------------------------------------------ 조립

    /**
     * 하위주문의 반품 · 교환 요약(56 C2) — 접수된 클레임(결제 대기 · 요청 취소 제외) 중 가장 최근에 신청한 것. 한 주문에 여러 클레임이 있으면
     * 신청 시각이 늦은 것(같으면 클레임 id 가 큰 것)이 상태 칸을 차지하고, 건수는 {@code count}로 따로 준다. 없으면 null.
     */
    static AdminOrderDto.ClaimSummary claimSummary(List<OrderClaim> claims) {
        List<OrderClaim> received = claims.stream()
                .filter(claim -> claim.getStatus() != ClaimStatus.PAYMENT_PENDING)
                .filter(claim -> claim.getResult() != ClaimResult.CANCELLED)
                .toList();
        OrderClaim latest = received.stream()
                .max(Comparator.comparing(OrderClaim::getRequestedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(OrderClaim::getId))
                .orElse(null);
        if (latest == null) {
            return null;
        }
        return new AdminOrderDto.ClaimSummary(latest.getId(), latest.claimNumber(), latest.getType(),
                latest.getStatus(), latest.getResult(), claimLabel(latest), latest.getRequestedAt(), received.size());
    }

    /** 상태 칸 문구 — 종결은 결과로, 진행 중은 유형 + 「진행중」. 교환을 환불로 닫은 경우(검수 무응답 운영자 환불 등)는 「환불완료」. */
    private static String claimLabel(OrderClaim claim) {
        String type = claim.getType().getLabel();
        if (claim.getStatus() != ClaimStatus.COMPLETED || claim.getResult() == null) {
            return type + " 진행 중";
        }
        return switch (claim.getResult()) {
            case REFUNDED -> claim.getType() == ClaimType.RETURN ? "반품완료" : "환불완료";
            case EXCHANGED -> "교환완료";
            case REJECTED -> type + " 반려";
            case CANCELLED -> type + " 취소";
        };
    }

    private AdminOrderDto.GroupSummary summary(OrderDeliveryGroup group, List<OrderProduct> items, GroupBuy groupBuy,
                                               boolean cancelRequested, AdminOrderDto.ClaimSummary claim,
                                               OrderShipment shipment, RowExtras extras, LocalDateTime now) {
        FulfillmentStatus status = group.getFulfillmentStatus();
        // 이상이 난 송장이 따로 있으면 배지 · 송장번호 · 경과가 그 송장의 것이다.
        Issue issue = shipment != null ? issue(shipment, now) : issue(group, now);
        TrackingAlert alert = shipment != null ? shipment.getTrackingAlert() : group.getTrackingAlert();
        showroomz.domain.order.type.DeliveryCarrier carrier = shipment != null ? shipment.getCarrier() : group.getCarrier();
        return new AdminOrderDto.GroupSummary(group.getId(), group.getSubOrderNumber(), group.getMarketName(), status,
                status.getAdminLabel(), status.getAdminTone(), alert,
                alert == null ? null : alert.getLabel(), group.getShipDueAt(),
                ActOnBehalfPolicy.isShipOverdue(group, now), cancelRequested,
                itemSummary(items), items.stream().mapToInt(OrderProduct::getQuantity).sum(),
                group.getProductTotal() + group.getDeliveryFee(), carrier,
                carrier == null ? null : carrier.getLabel(),
                shipment != null ? shipment.getTrackingNumber() : group.getTrackingNumber(),
                groupBuy == null ? null : groupBuy.getContract().getTitle(),
                issue == null ? null : issue.since(), issue == null ? null : issue.label(), claim,
                AdminOrderDto.StallChoice.of(shipment != null
                        ? showroomz.domain.order.service.OrderStallChoiceService.view(shipment, now)
                        : showroomz.domain.order.service.OrderStallChoiceService.view(group, now)),
                group.getLastTrackingAt(), extras.trackingLabel(group.getCarrier(), group.getTrackingNumber()),
                group.getDeliveredAt(), purchaseConfirm(group, now), cancelOf(group, items),
                refundResult(extras.refunds().getOrDefault(group.getId(), List.of())),
                extras.shipments(group.getId()).itemCount(), extras.shipments(group.getId()).shippedItemCount(),
                shipmentRows(extras, group.getId()));
    }

    /** 목록 줄에 더하는 값(68 계획 · AH-21 ③) — 페이지의 하위주문 전체로 한 번씩만 읽는다. */
    private record RowExtras(Map<Long, showroomz.domain.order.service.OrderShipmentService.Summary> summaries,
                             Map<String, DeliveryTrackingEvent> lastEvents, Map<Long, List<OrderRefundTask>> refunds) {

        showroomz.domain.order.service.OrderShipmentService.Summary shipments(Long groupId) {
            return summaries.getOrDefault(groupId, showroomz.domain.order.service.OrderShipmentService.Summary.EMPTY);
        }

        DeliveryTrackingEvent lastEvent(DeliveryCarrier carrier, String trackingNumber) {
            return carrier == null || trackingNumber == null ? null : lastEvents.get(eventKey(carrier, trackingNumber));
        }

        String trackingLabel(DeliveryCarrier carrier, String trackingNumber) {
            DeliveryTrackingEvent event = lastEvent(carrier, trackingNumber);
            return event == null ? null : event.getDescription();
        }
    }

    private static String eventKey(DeliveryCarrier carrier, String trackingNumber) {
        return carrier.name() + "|" + trackingNumber;
    }

    private RowExtras rowExtras(List<OrderDeliveryGroup> groups) {
        if (groups.isEmpty()) {
            return new RowExtras(Map.of(), Map.of(), Map.of());
        }
        List<Long> ids = groups.stream().map(OrderDeliveryGroup::getId).toList();
        var summaries = shipmentService.summaries(ids, groups.stream()
                .collect(Collectors.toMap(OrderDeliveryGroup::getId, OrderDeliveryGroup::getSubOrderNumber)));
        Set<String> numbers = java.util.stream.Stream.concat(
                        groups.stream().map(OrderDeliveryGroup::getTrackingNumber),
                        summaries.values().stream().flatMap(s -> s.shipments().stream()).map(s -> s.trackingNumber()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, DeliveryTrackingEvent> events = numbers.isEmpty() ? Map.of()
                : trackingEventRepository.findLatestByTrackingNumbers(numbers).stream()
                .collect(Collectors.toMap(e -> eventKey(e.getCarrier(), e.getTrackingNumber()), Function.identity(), (a, b) -> a));
        return new RowExtras(summaries, events, refundTaskRepository.findByDeliveryGroupIds(ids).stream()
                .collect(Collectors.groupingBy(task -> task.getDeliveryGroup().getId())));
    }

    /** 송장이 2장 이상일 때만 — 한 장이면 하위주문 칸의 값과 같다. */
    private static List<AdminOrderDto.ShipmentRow> shipmentRows(RowExtras extras, Long groupId) {
        var lines = extras.shipments(groupId).shipments();
        if (lines.size() < 2) {
            return List.of();
        }
        return lines.stream().map(line -> {
            DeliveryTrackingEvent event = extras.lastEvent(line.carrier(), line.trackingNumber());
            return new AdminOrderDto.ShipmentRow(line.shipmentId(), line.carrierLabel(), line.trackingNumber(),
                    line.statusLabel(), line.items().stream().map(item -> item.productName()).toList(),
                    event == null ? null : event.getOccurredAt(), event == null ? null : event.getDescription());
        }).toList();
    }

    /** 가장 최근 환불 — 거절한 것은 돈이 나가지 않아 결과로 치지 않는다. */
    private static AdminOrderDto.RefundResult refundResult(List<OrderRefundTask> tasks) {
        return tasks.stream().filter(task -> task.getStatus() != RefundTaskStatus.VOID)
                .max(Comparator.comparing(OrderRefundTask::getId))
                .map(task -> new AdminOrderDto.RefundResult(task.refundNo(), task.getStatus(), switch (task.getStatus()) {
                    case PENDING -> "환불 대기";
                    case EXECUTING -> "환불 처리 중";
                    case DONE -> "환불 완료";
                    case FAILED -> "환불 실패";
                    case VOID -> "환불 거절";
                }, task.getRefundAmount(), task.getExecutedAt())).orElse(null);
    }

    /** 전부 취소면 하위주문의 값, 일부 상품만 취소됐으면 가장 늦게 취소된 상품의 값. 취소가 없으면 null. */
    private static AdminOrderDto.Cancel cancelOf(OrderDeliveryGroup group, List<OrderProduct> items) {
        if (group.getCancelledAt() != null) {
            return new AdminOrderDto.Cancel(group.getCancelledAt(),
                    group.getCancelType() == null ? null : group.getCancelType().labelOf(group.getCancelActorType(), true),
                    group.getCancelReasonCode() == null ? null : group.getCancelReasonCode().getLabel(),
                    group.getCancelReasonDetail());
        }
        return items.stream().filter(item -> item.getCancelledAt() != null && item.getCancelType() != null)
                .max(Comparator.comparing(OrderProduct::getCancelledAt))
                .map(item -> new AdminOrderDto.Cancel(item.getCancelledAt(), item.getCancelType()
                        .labelOf(group.getCancelActorType(), true), null, null))
                .orElse(null);
    }

    /** 하위주문 칸이 비어 있을 때만 — 송장 중 먼저 보낸 이상 건. */
    private static OrderShipment shipmentIssue(OrderDeliveryGroup group, Map<Long, List<OrderShipment>> issues) {
        if (group.getTrackingAlert() != null || (group.getFulfillmentStatus() != FulfillmentStatus.PREPARING
                && group.getFulfillmentStatus() != FulfillmentStatus.SHIPPING)) {
            return null;
        }
        return issues.getOrDefault(group.getId(), List.of()).stream().findFirst().orElse(null);
    }

    static Issue issue(OrderShipment shipment, LocalDateTime now) {
        if (shipment.getReturnDetectedAt() != null) {
            return new Issue(shipment.getReturnDetectedAt(),
                    "감지 " + KstDates.toKst(shipment.getReturnDetectedAt()).format(MONTH_DAY));
        }
        if (shipment.getTrackingAlert() == TrackingAlert.PICKUP_UNCONFIRMED) {
            return new Issue(shipment.getShippedAt(),
                    "등록 후 " + Duration.between(shipment.getShippedAt(), now).toHours() + "시간");
        }
        LocalDateTime base = shipment.getLastTrackingAt() != null ? shipment.getLastTrackingAt() : shipment.getShippedAt();
        return new Issue(base, ChronoUnit.DAYS.between(base, now) + "일 무갱신");
    }

    private AdminOrderDto.GroupDetail detail(OrderDeliveryGroup group, List<OrderProduct> items, GroupBuy groupBuy,
                                             OrderCancelRequest pendingRequest, List<OrderClaim> activeClaims,
                                             Integer refundable, List<OrderPrivacyAccessLog> privacyLogs,
                                             LocalDateTime now) {
        FulfillmentStatus status = group.getFulfillmentStatus();
        List<OrderRefundTask> refunds = refundTaskRepository.findByDeliveryGroupIdOrderByIdAsc(group.getId());
        // 파트너용 공용 조회는 최신순이다 — 송장 출처는 이 순서로 맨 앞 것을, 06a ⑤ 이력은 뒤집어(오래된순 · 37 설계서 2-5) 쓴다.
        List<OrderFulfillmentHistory> latestFirst = historyRepository.findByDeliveryGroupId(group.getId());
        FulfillmentActorType invoiceActor = group.getTrackingNumber() == null ? null : latestFirst.stream()
                .filter(h -> h.getEventType() == FulfillmentEventType.INVOICE_REGISTERED
                        || h.getEventType() == FulfillmentEventType.INVOICE_UPDATED)
                .map(OrderFulfillmentHistory::getActorType).findFirst().orElse(null);
        String lastTrackingLabel = group.getCarrier() == null || group.getTrackingNumber() == null ? null
                : trackingEventRepository.findFirstByCarrierAndTrackingNumberOrderBySeqDesc(group.getCarrier(),
                group.getTrackingNumber()).map(DeliveryTrackingEvent::getDescription).orElse(null);
        var shipping = shipmentService.summary(group);
        return new AdminOrderDto.GroupDetail(
                group.getId(), group.getSubOrderNumber(), group.getMarketId(), group.getMarketName(),
                group.getGroupBuyNumber(),
                groupBuy == null ? null : groupBuy.getId(),
                groupBuy == null ? null : groupBuy.getContract().getTitle(),
                groupBuy == null ? null : groupBuy.getCreator().getId(),
                groupBuy == null ? null : groupBuy.getCreator().getShowroomName(),
                status, status.getAdminLabel(), status.getAdminTone(),
                new AdminOrderDto.Shipping(group.getShipDueAt(), group.getShipDueBusinessDays(), group.isShipDuePaused(),
                        ActOnBehalfPolicy.isShipOverdue(group, now), group.getOverdueNoticeCount(),
                        group.getLastOverdueNoticeAt(), group.getPrepareStartedAt(),
                        group.getShippedAt(), group.getCarrier(),
                        group.getCarrier() == null ? null : group.getCarrier().getLabel(), group.getTrackingNumber(),
                        invoiceActor == null ? null : invoiceActor.name(), invoiceSourceLabel(invoiceActor),
                        group.getTrackingAlert(),
                        group.getTrackingAlert() == null ? null : group.getTrackingAlert().getLabel(),
                        group.getLastTrackingAt(), lastTrackingLabel, group.getReturnDetectedAt(),
                        group.getReturnCompletedAt(), group.getDeliveredAt(),
                        group.getDeliveredSource() == null ? null : group.getDeliveredSource().getLabel(),
                        groupBuy == null ? null : groupBuy.getEndedAt(),
                        (int) latestFirst.stream()
                                .filter(h -> h.getEventType() == FulfillmentEventType.DELIVERED_AT_CORRECTED).count()),
                purchaseConfirm(group, now),
                group.getCancelledAt() == null ? null : new AdminOrderDto.Cancel(group.getCancelledAt(),
                        group.getCancelType() == null ? null : group.getCancelType().labelOf(group.getCancelActorType(), true),
                        group.getCancelReasonCode() == null ? null : group.getCancelReasonCode().getLabel(),
                        group.getCancelReasonDetail()),
                pendingRequest == null ? null : new AdminOrderDto.CancelRequest(pendingRequest.getId(),
                        pendingRequest.getReasonCode().getLabel(), pendingRequest.getReasonDetail(),
                        pendingRequest.getRequestedAt(), pendingRequest.getRespondDueAt(),
                        OrderCancelRequestService.isRespondOverdue(pendingRequest, now),
                        pendingRequest.getItems().stream().map(OrderCancelRequestItem::getOrderProduct)
                                .map(OrderProduct::getId).toList()),
                items.stream().sorted(Comparator.comparing(OrderProduct::getId)).map(item -> new AdminOrderDto.Item(
                        item.getId(), item.getProductName(), item.getOptionName(), item.getQuantity(),
                        item.getReturnedQuantity(), item.getPrice(), item.getStatus().name(),
                        item.getCancelType() == null ? null
                                : item.getCancelType().labelOf(group.getCancelActorType(), true))).toList(),
                refunds.stream().map(task -> new AdminOrderDto.Refund(task.getId(), task.refundNo(), task.getSource(), task.getOrigin(),
                        task.getOrigin().getLabel(), task.getRefundAmount(), task.getStatus(), task.getLastError(),
                        task.getExecutedAt(), task.getCreatedAt())).toList(),
                activeClaims.stream().map(claim -> new AdminOrderDto.ActiveClaim(claim.getId(), claim.claimNumber(),
                        claim.getType(), claim.getStatus(), claim.getStatus().getLabel(),
                        claim.getOrderProduct() == null ? null : claim.getOrderProduct().getId())).toList(),
                history(latestFirst.reversed(), privacyLogs),
                settlementReader.readByDeliveryGroup(group.getId()).map(AdminOrderQueryService::settlement).orElse(null),
                actions(group, pendingRequest, refundable, now),
                AdminOrderDto.StallChoice.of(showroomz.domain.order.service.OrderStallChoiceService.view(group, now)),
                shipping.itemCount(), shipping.shippedItemCount(), shipping.shipments(),
                Objects.requireNonNullElse(group.getDeliveryFee(), 0));
    }

    /**
     * 처리 이력(오래된 순) + 받는 사람 정보를 연 기록(AH-21 ④). 열람 기록은 이행 이력에 넣지 않는다 — 이행 이력은 브랜드 화면도 읽는다.
     */
    private List<AdminOrderDto.History> history(List<OrderFulfillmentHistory> rows, List<OrderPrivacyAccessLog> privacyLogs) {
        Set<Long> operatorIds = java.util.stream.Stream.concat(
                        rows.stream().filter(h -> h.getActorType() == FulfillmentActorType.ADMIN).map(OrderFulfillmentHistory::getActorId),
                        privacyLogs.stream().map(OrderPrivacyAccessLog::getOperatorId))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = operatorIds.isEmpty() ? Map.of() : operators.namesOf(operatorIds);
        return java.util.stream.Stream.concat(
                        rows.stream().map(h -> new AdminOrderDto.History(h.getEventType().name(),
                                h.getEventType().labelOf(h.getActorType(), true),
                                h.getActorType().name(),
                                h.getActorType() == FulfillmentActorType.ADMIN && h.getActorId() != null ? names.get(h.getActorId()) : null,
                                h.getDetail(), h.getOccurredAt())),
                        privacyLogs.stream().map(log -> new AdminOrderDto.History("RECIPIENT_UNMASKED", "받는 사람 정보 열람",
                                FulfillmentActorType.ADMIN.name(), names.get(log.getOperatorId()), log.getReason().getLabel(),
                                log.getAccessedAt())))
                .sorted(Comparator.comparing(AdminOrderDto.History::occurredAt)).toList();
    }

    /** 구매확정 예정 · 확정 — 목록과 상세가 같은 값을 쓴다. 배송완료도 발송도 아니면 null. */
    private AdminOrderDto.PurchaseConfirm purchaseConfirm(OrderDeliveryGroup group, LocalDateTime now) {
        FulfillmentStatus status = group.getFulfillmentStatus();
        int confirmDays = orderProperties.getPurchaseConfirmDays();
        boolean paused = group.getConfirmPausedAt() != null;
        if (group.confirmBaseAt() != null) {
            return new AdminOrderDto.PurchaseConfirm(paused, group.confirmRemainingDays(confirmDays, now),
                    paused || group.getConfirmedAt() != null ? null : group.confirmBaseAt().plusDays(confirmDays),
                    group.getConfirmedAt(), "DELIVERED");
        }
        if (group.getShippedAt() != null
                && (status == FulfillmentStatus.SHIPPING || status == FulfillmentStatus.CONFIRMED)) {
            // 배송완료 미확인 — 송장 등록 + N일 자동 확정(2026-11-10). 추적 정지 소비자 선택이 있으면 확정하지 않는다.
            LocalDateTime due = group.getShippedAt().plusDays(orderProperties.getPurchaseConfirmUndeliveredDays());
            boolean waiting = group.getConfirmedAt() == null && group.getStallChoice() == null;
            return new AdminOrderDto.PurchaseConfirm(false,
                    waiting ? Math.max(0, (long) Math.ceil(java.time.Duration.between(now, due).toMinutes() / (24.0 * 60))) : null,
                    waiting ? due : null, group.getConfirmedAt(), "SHIPPED");
        }
        return null;
    }

    private static AdminOrderDto.Settlement settlement(OrderSettlementReader.GroupSettlement s) {
        return new AdminOrderDto.Settlement(s.settlementId(), s.settlementNumber(), s.status(), s.statusLabel(),
                s.confirmedAt(), s.settledAmount(), s.rewardAmount(),
                s.clawbacks().stream().map(c -> new AdminOrderDto.SettlementClawback(c.clawbackNumber(), c.side(),
                        c.status(), c.statusLabel(), c.amount())).toList());
    }

    /**
     * ① 추가 결제(46 수정계획 4-7) — 이 주문 클레임 요청(박스)의 재발송비 청구 중 PG 결제가 붙은 것. 06c M1 「추가 결제」와 같은
     * 원천이다. 링크는 그 요청의 첫 클레임으로 단다.
     */
    private List<AdminOrderDto.AdditionalPayment> additionalPayments(Long orderId) {
        Map<Long, OrderClaim> firstClaims = claimRepository.findByOrderIdsWithCollection(List.of(orderId)).stream()
                .collect(Collectors.toMap(claim -> claim.getCollection().getId(), Function.identity(), (a, b) -> a,
                        LinkedHashMap::new));
        if (firstClaims.isEmpty()) {
            return List.of();
        }
        List<AdminOrderDto.AdditionalPayment> rows = new ArrayList<>();
        for (OrderClaimCharge charge : chargeRepository.findByCollectionIds(firstClaims.keySet())) {
            OrderClaimPayment paid = charge.getPaidPaymentId() == null ? null
                    : claimPaymentRepository.findById(charge.getPaidPaymentId()).orElse(null);
            OrderClaim claim = firstClaims.get(charge.getCollection().getId());
            if (paid == null || claim == null) {
                continue;
            }
            rows.add(new AdminOrderDto.AdditionalPayment(claim.getDeliveryGroup().getId(), charge.getCollection().getId(),
                    claim.getId(), claim.claimNumber(), charge.getId(), charge.getType(),
                    charge.getType() == ClaimChargeType.REJECT_RESHIP ? "반려 재발송비" : "교환 재발송비",
                    Objects.requireNonNullElse(charge.getAmount(), 0), charge.getStatus(), charge.getStatus().getLabel(),
                    paid.getPaymentId(), paid.getPgTxId(), paid.methodLabel(), paid.getPaidAt(),
                    paid.getStatus() == ClaimPaymentStatus.PAID ? Objects.requireNonNullElse(paid.getAmount(), 0) : 0));
        }
        return rows;
    }

    /** 행 확장 「글로우 크림 50ml」 · 「데일리 선크림 외 1종」 — 첫 항목 기준. 1종이면 옵션까지 붙인다. */
    static String itemSummary(List<OrderProduct> items) {
        if (items.isEmpty()) {
            return null;
        }
        List<OrderProduct> sorted = items.stream().sorted(Comparator.comparing(OrderProduct::getId)).toList();
        OrderProduct first = sorted.get(0);
        if (sorted.size() > 1) {
            return first.getProductName() + " 외 " + (sorted.size() - 1) + "종";
        }
        return first.getOptionName() == null || first.getOptionName().isBlank() ? first.getProductName()
                : first.getProductName() + " " + first.getOptionName();
    }

    /**
     * 공구별 발송 현황(68 계획 · AH-19) — 발송 기한이 남았고 보내지 않은 주문이 있는 공구만, 기한 가까운 순.
     */
    @Transactional(readOnly = true)
    public List<AdminOrderDto.GroupBuyShippingProgress> groupBuyShipping() {
        LocalDateTime now = LocalDateTime.now();
        return deliveryGroupRepository.groupBuyShippingProgress().stream()
                .map(row -> new AdminOrderDto.GroupBuyShippingProgress((Long) row[0], (String) row[1], (String) row[2],
                        (LocalDateTime) row[3], ((Number) row[4]).longValue(), ((Number) row[5]).longValue()))
                .filter(row -> row.shipDueAt() != null && row.shipDueAt().isAfter(now))
                .sorted(java.util.Comparator.comparing(AdminOrderDto.GroupBuyShippingProgress::shipDueAt)
                        .thenComparing(AdminOrderDto.GroupBuyShippingProgress::groupBuyId))
                .toList();
    }

    /** 배송 이상 경과(46 수정계획 4-2) — 기준 시각과 문구. 추적 정지는 마지막 추적이 없으면 발송 시각부터 센다({@link StalledPolicy}와 같다). */
    static Issue issue(OrderDeliveryGroup group, LocalDateTime now) {
        TrackingAlert alert = group.getTrackingAlert();
        if (alert == TrackingAlert.PICKUP_UNCONFIRMED && group.getShippedAt() != null) {
            return new Issue(group.getShippedAt(),
                    "등록 후 " + Duration.between(group.getShippedAt(), now).toHours() + "시간");
        }
        if (alert == TrackingAlert.STALLED) {
            LocalDateTime base = group.getLastTrackingAt() != null ? group.getLastTrackingAt() : group.getShippedAt();
            if (base != null) {
                return new Issue(base, ChronoUnit.DAYS.between(base, now) + "일 무갱신");
            }
        }
        if (group.getFulfillmentStatus() == FulfillmentStatus.RETURNING && group.getReturnCompletedAt() == null
                && group.getReturnDetectedAt() != null) {
            return new Issue(group.getReturnDetectedAt(), "감지 " + KstDates.toKst(group.getReturnDetectedAt()).format(MONTH_DAY));
        }
        return null;
    }

    record Issue(LocalDateTime since, String label) {
    }

    private static String invoiceSourceLabel(FulfillmentActorType actor) {
        if (actor == null) {
            return null;
        }
        return switch (actor) {
            case SELLER -> "브랜드 등록";
            case ADMIN -> "운영자 대행";
            default -> actor.getLabel();
        };
    }

    /**
     * 운영자가 볼 것이 있는 하위주문 — 배송 이상 탭(배지 ∨ 반송 완료 전 반송중)과 같은 식 + 발송 기한 경과 + 검토 중 취소 요청.
     * 반송 완료는 PG 자동 환불로 넘어간 건이라 세지 않는다(탭에서 빠진 건이 주의 건수에 남지 않게).
     */
    private static boolean needsAttention(OrderDeliveryGroup group, boolean cancelRequested, LocalDateTime now) {
        boolean returning = group.getFulfillmentStatus() == FulfillmentStatus.RETURNING && group.getReturnCompletedAt() == null;
        return group.getTrackingAlert() != null || returning || cancelRequested || ActOnBehalfPolicy.isShipOverdue(group, now);
    }

    /** @param refundable 운영자 사유 환불 상한({@link OperatorRefundLimit}) — null 이면 결제가 없는 주문(상한 없음) */
    AdminOrderDto.Actions actions(OrderDeliveryGroup group, OrderCancelRequest pendingRequest, Integer refundable,
                                  LocalDateTime now) {
        boolean cancelRequested = pendingRequest != null;
        FulfillmentStatus status = group.getFulfillmentStatus();
        boolean actOnBehalf = actOnBehalfPolicy.canActOnBehalf(group, now);
        boolean deliveredWithin3Months = group.getDeliveredAt() != null
                && !group.getDeliveredAt().plusMonths(3).isBefore(now);
        return new AdminOrderDto.Actions(
                status == FulfillmentStatus.DELIVERED,
                status == FulfillmentStatus.PREPARING && actOnBehalf && !cancelRequested,
                FulfillmentStatus.WORKABLE.contains(status) && !cancelRequested,
                // 반송중은 제외 — 반송 완료 감지가 PG 자동 환불로 닫는다(B2 레일 조치 없음).
                // 남은 잔액이 없으면 숨긴다 — 편입 API 의 409 와 같은 식(46 수정계획 1절).
                (status == FulfillmentStatus.SHIPPING || status == FulfillmentStatus.DELIVERED
                        || status == FulfillmentStatus.CONFIRMED) && (refundable == null || refundable > 0),
                status == FulfillmentStatus.CONFIRMED && deliveredWithin3Months, // 구매확정만(AH-22)
                cancelRequested && FulfillmentStatus.WORKABLE.contains(status)
                        && OrderCancelRequestService.isRespondOverdue(pendingRequest, now));
    }

    private Map<Long, List<OrderProduct>> itemsByGroup(List<OrderDeliveryGroup> groups) {
        if (groups.isEmpty()) {
            return Map.of();
        }
        return orderProductRepository.findByDeliveryGroupIds(groups.stream().map(OrderDeliveryGroup::getId).toList())
                .stream().collect(Collectors.groupingBy(item -> item.getDeliveryGroup().getId()));
    }

    /** 공구명 · 인플루언서 — 하위주문의 공구 id로 한 번에(계약 · 인플루언서 함께). */
    private Map<Long, GroupBuy> groupBuys(List<OrderDeliveryGroup> groups) {
        Set<Long> ids = groups.stream().map(OrderDeliveryGroup::getGroupBuyId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return groupBuyRepository.findAllWithContractAndCreator(ids).stream()
                .collect(Collectors.toMap(GroupBuy::getId, Function.identity()));
    }

    /** 공구 밖 하위주문은 공구 id 가 null 이다 — {@code Map.of().get(null)}은 예외라 먼저 거른다. */
    private static GroupBuy groupBuyOf(Map<Long, GroupBuy> groupBuys, OrderDeliveryGroup group) {
        return group.getGroupBuyId() == null ? null : groupBuys.get(group.getGroupBuyId());
    }

    private Set<Long> pendingCancelGroupIds(List<OrderDeliveryGroup> groups) {
        if (groups.isEmpty()) {
            return Set.of();
        }
        return cancelRequestRepository.findPendingByDeliveryGroupIds(groups.stream().map(OrderDeliveryGroup::getId)
                .toList()).stream().map(request -> request.getDeliveryGroup().getId()).collect(Collectors.toSet());
    }

    private AdminOrderSearchCondition condition(AdminOrderDto.SearchParams params, LocalDate from, LocalDate to) {
        AdminKeywordQuery oneBox = AdminKeywordQuery.of(params.q());
        // 처리할 일로 넘어간 건은 배송 이상 탭에 다시 보이지 않는다(AH-18 ②).
        Set<Long> moved = oneBox == null && params.tab() == AdminOrderTab.DELIVERY_ISSUE
                ? todoReader.movedFromDeliveryIssue(LocalDateTime.now()) : Set.of();
        return new AdminOrderSearchCondition(params.tab() == null ? AdminOrderTab.ALL : params.tab(), params.status(),
                params.marketId(), params.groupBuyId(), params.creatorId(), params.userId(), params.paymentMethod(),
                params.trackingAlert(), params.searchType(), params.keyword(), params.sort(),
                from == null ? null : KstDates.startOfDay(from), to == null ? null : KstDates.endOfDay(to),
                params.cancelRequested(), params.shipOverdue(), params.cancelType(), oneBox, moved);
    }
}
