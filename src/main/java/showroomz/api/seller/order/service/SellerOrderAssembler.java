package showroomz.api.seller.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.seller.order.dto.SellerOrderDetailResponse;
import showroomz.api.seller.order.dto.SellerOrderListItem;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.order.entity.DeliveryTrackingEvent;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderCancelRequestItem;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderFulfillmentHistory;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.service.ShipDuePolicy;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderProductStatus;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 목록 행·상세 모달 응답 조립(34 설계서 4-1 · 4-3). 라벨·톤은 enum 에서 그대로 읽는다 — FE 가 매핑하지 않는다.
 * 발송기한 경과·구매확정 예정 D-N 은 파생값이라 여기서 계산한다(설계서 0-5).
 */
@Component
@RequiredArgsConstructor
public class SellerOrderAssembler {

    private final ShipDuePolicy shipDuePolicy;
    private final showroomz.domain.order.service.ClaimFeePolicy feePolicy;

    /**
     * 하위주문의 반품·교환 오버레이(35 설계서 5-2).
     *
     * @param open           진행 중 건수 — 거절 보류 포함
     * @param blocksConfirm  보류 클레임(진행 중이고 거절되지 않은 것)이 있는가 — 있으면 구매확정 예정일을 약속하지 않는다
     */
    public record ClaimOverlay(int open, boolean blocksConfirm) {
        public static final ClaimOverlay NONE = new ClaimOverlay(0, false);
    }

    public SellerOrderListItem toListItem(OrderDeliveryGroup group, String orderNumber, LocalDateTime paidAt,
                                          String recipientName, String groupBuyTitle, List<OrderProduct> items,
                                          OrderCancelRequest pendingRequest, LocalDateTime now, int confirmDays) {
        return toListItem(group, orderNumber, paidAt, recipientName, groupBuyTitle, items, pendingRequest, now,
                confirmDays, ClaimOverlay.NONE);
    }

    public SellerOrderListItem toListItem(OrderDeliveryGroup group, String orderNumber, LocalDateTime paidAt,
                                          String recipientName, String groupBuyTitle, List<OrderProduct> items,
                                          OrderCancelRequest pendingRequest, LocalDateTime now, int confirmDays,
                                          ClaimOverlay claims) {
        FulfillmentStatus status = group.getFulfillmentStatus();
        Set<Long> requestedProductIds = requestedProductIds(pendingRequest);
        String firstName = items.isEmpty() ? null : items.get(0).getProductName();
        String productSummary = firstName == null ? null
                : items.size() == 1 ? firstName : firstName + " 외 " + (items.size() - 1) + "건";
        int totalQuantity = items.stream().mapToInt(OrderProduct::getQuantity).sum();
        return new SellerOrderListItem(
                group.getId(),
                orderNumber,
                group.getSubOrderNumber(),
                groupBuyTitle,
                recipientName,
                productSummary,
                totalQuantity,
                status,
                status.getLabel(),
                status.getTone(),
                overlays(group, pendingRequest != null, now, claims),
                paidAt,
                group.getShipDueAt(),
                group.getShipDueBusinessDays(),
                group.isShipDuePaused(),
                shipDuePolicy.remainingMinutes(group),
                group.getCarrier(),
                group.getCarrier() == null ? null : group.getCarrier().getLabel(),
                group.getTrackingNumber(),
                group.getShippedAt(),
                group.getLastTrackingAt(),
                group.getDeliveredAt(),
                group.getDeliveredSource() == null ? null : group.getDeliveredSource().getLabel(),
                confirmRemainingDays(group, now, confirmDays, claims),
                group.getConfirmedAt(),
                group.getProductTotal() + group.getDeliveryFee(),
                null, // 정산 — 정산 모듈 전이라 null. 0이 아니다(설계서 0-6)
                group.getCancelledAt(),
                group.getCancelType() == null ? null : group.getCancelType().labelOf(group.getCancelActorType(), false),
                cancelRequestSummary(pendingRequest, items, now),
                items.stream().map(item -> toItem(item, status, requestedProductIds)).toList(),
                (int) items.stream().filter(item -> !item.isCancelled()).count(),
                (int) items.stream().filter(item -> !item.isCancelled() && item.isShipped()).count(),
                List.of());
    }

    public SellerOrderDetailResponse toDetail(OrderDeliveryGroup group, String groupBuyTitle, String paymentMethod,
                                              List<OrderProduct> items, OrderCancelRequest pendingRequest,
                                              List<OrderFulfillmentHistory> history, LocalDateTime now,
                                              int confirmDays) {
        return toDetail(group, groupBuyTitle, paymentMethod, items, pendingRequest, history, now, confirmDays,
                ClaimOverlay.NONE);
    }

    public SellerOrderDetailResponse toDetail(OrderDeliveryGroup group, String groupBuyTitle, String paymentMethod,
                                              List<OrderProduct> items, OrderCancelRequest pendingRequest,
                                              List<OrderFulfillmentHistory> history, LocalDateTime now,
                                              int confirmDays, ClaimOverlay claims) {
        return toDetail(group, groupBuyTitle, paymentMethod, items, pendingRequest, history, now, confirmDays, claims,
                null);
    }

    /** @param lastTrackingEvent 지금 송장의 마지막 스캔 — 우 레일 「배송중 · 대전 허브 출발」. 없으면 null */
    public SellerOrderDetailResponse toDetail(OrderDeliveryGroup group, String groupBuyTitle, String paymentMethod,
                                              List<OrderProduct> items, OrderCancelRequest pendingRequest,
                                              List<OrderFulfillmentHistory> history, LocalDateTime now,
                                              int confirmDays, ClaimOverlay claims,
                                              DeliveryTrackingEvent lastTrackingEvent) {
        FulfillmentStatus status = group.getFulfillmentStatus();
        Set<Long> requestedProductIds = requestedProductIds(pendingRequest);
        var order = group.getOrder();
        boolean pendingCancel = pendingRequest != null;
        int cancelledAmount = items.stream()
                .filter(item -> item.getStatus() == OrderProductStatus.CANCELLED)
                .mapToInt(item -> item.getPrice() * item.getQuantity())
                .sum();
        return new SellerOrderDetailResponse(
                group.getId(),
                order.getOrderNumber(),
                group.getSubOrderNumber(),
                order.getPaidAt(),
                group.getGroupBuyId(),
                groupBuyTitle,
                paymentMethod,
                status,
                status.getLabel(),
                status.getTone(),
                overlays(group, pendingCancel, now, claims),
                new SellerOrderDetailResponse.Recipient(order.getRecipientName(), order.getRecipientPhone(),
                        order.getZipCode(), order.getAddress(), order.getDetailAddress(), order.getDeliveryMemo()),
                items.stream().map(item -> toItem(item, status, requestedProductIds)).toList(),
                new SellerOrderDetailResponse.Amounts(
                        group.getProductTotal(),
                        group.getDeliveryFee(),
                        group.getProductTotal() + group.getDeliveryFee(),
                        pendingRequest == null ? null : pendingRequest.totalRefundAmount(),
                        cancelledAmount),
                timeline(group, now, confirmDays, claims, lastTrackingEvent),
                cancelRequestBlock(group, pendingRequest, items),
                actions(group, pendingCancel),
                history.stream().map(h -> new SellerOrderDetailResponse.HistoryItem(
                        h.getEventType().name(), h.getEventType().labelOf(h.getActorType(), false), h.getActorType().name(),
                        h.getActorType().getLabel(), h.getDetail(), h.getOccurredAt())).toList(),
                SellerOrderDetailResponse.StallChoice.of(
                        showroomz.domain.order.service.OrderStallChoiceService.view(group, now),
                        status == FulfillmentStatus.SHIPPING),
                (int) items.stream().filter(item -> !item.isCancelled()).count(),
                (int) items.stream().filter(item -> !item.isCancelled() && item.isShipped()).count(),
                List.of(),
                List.of());
    }

    // ------------------------------------------------------------------ 내부

    private SellerOrderListItem.Overlays overlays(OrderDeliveryGroup group, boolean pendingCancel, LocalDateTime now,
                                                  ClaimOverlay claims) {
        // 발송기한 경과와 배송 이상은 별 축 — 한 행에 둘 다 뜰 수 있다(§34-6). 발송된 건은 경과를 따지지 않는다(판정 = 송장 등록 시각).
        // 취소 요청을 검토하는 동안은 기한이 멈춘다.
        boolean shipOverdue = FulfillmentStatus.WORKABLE.contains(group.getFulfillmentStatus())
                && !group.isShipDuePaused()
                && group.getShipDueAt() != null && group.getShipDueAt().isBefore(now);
        return new SellerOrderListItem.Overlays(
                pendingCancel,
                group.getTrackingAlert(),
                group.getTrackingAlert() == null ? null : group.getTrackingAlert().getLabel(),
                shipOverdue,
                claims.open());
    }

    private SellerOrderListItem.Item toItem(OrderProduct item, FulfillmentStatus groupStatus,
                                            Set<Long> requestedProductIds) {
        boolean cancelled = item.getStatus() == OrderProductStatus.CANCELLED;
        String label = cancelled ? "취소"
                : item.getStatus() == OrderProductStatus.RETURNED ? "반품"
                : item.getStatus() == OrderProductStatus.PURCHASE_CONFIRMED ? "구매확정"
                : groupStatus.getLabel();
        return new SellerOrderListItem.Item(
                item.getId(), item.getProductName(), item.getOptionName(), item.getQuantity(), item.getPrice(),
                item.getPrice() * item.getQuantity(), label, cancelled, requestedProductIds.contains(item.getId()));
    }

    private SellerOrderListItem.CancelRequestSummary cancelRequestSummary(OrderCancelRequest request,
                                                                          List<OrderProduct> items,
                                                                          LocalDateTime now) {
        if (request == null) {
            return null;
        }
        long requested = request.getItems().size();
        long remaining = items.stream()
                .filter(item -> item.getStatus() != OrderProductStatus.CANCELLED)
                .filter(item -> !requestedProductIds(request).contains(item.getId()))
                .count();
        String summary = "%d건 중 %d건 요청 · 남은 %d건 발송 대기".formatted(items.size(), requested, remaining);
        return new SellerOrderListItem.CancelRequestSummary(
                request.getId(),
                request.getReasonCode().getLabel(),
                request.getReasonDetail(),
                request.getRequestedAt(),
                Math.max(0, Duration.between(request.getRequestedAt(), now).toHours()),
                request.getRespondDueAt(),
                summary);
    }

    private SellerOrderDetailResponse.CancelRequestBlock cancelRequestBlock(OrderDeliveryGroup group,
                                                                            OrderCancelRequest request,
                                                                            List<OrderProduct> items) {
        if (request == null) {
            return null;
        }
        Set<Long> requestedIds = requestedProductIds(request);
        long remaining = items.stream()
                .filter(item -> item.getStatus() != OrderProductStatus.CANCELLED)
                .filter(item -> !requestedIds.contains(item.getId()))
                .count();
        Long hoursSincePrepare = group.getPrepareStartedAt() == null ? null
                : Math.max(0, Duration.between(group.getPrepareStartedAt(), request.getRequestedAt()).toHours());
        String requesterName = displayName(group.getOrder().getUser());
        String recipientName = group.getOrder().getRecipientName();
        GroupBuyStatus groupBuyStatus = group.getGroupBuy() == null ? null : group.getGroupBuy().getStatus();
        return new SellerOrderDetailResponse.CancelRequestBlock(
                request.getId(),
                requesterName,
                requesterName != null && recipientName != null && requesterName.trim().equals(recipientName.trim()),
                groupBuyStatus,
                groupBuyStatus == null ? null : groupBuyStatus.getLabel(),
                request.getReasonCode().getLabel(),
                request.getReasonDetail(),
                request.getRequestedAt(),
                request.getRespondDueAt(),
                request.getStatusAtRequest().getLabel(),
                hoursSincePrepare,
                request.getItems().stream().map(this::toRequestItem).toList(),
                request.totalRefundAmount(),
                remaining,
                deducted(group, items, requestedIds),
                expectedRefund(group, request, items, requestedIds));
    }

    /** 일부 취소 배송비 미리보기(AH-23) — 승인 때 계산({@code OrderCancelRequestService.approveInternal})과 같은 규칙. */
    private int deducted(OrderDeliveryGroup group, List<OrderProduct> items, Set<Long> requestedIds) {
        long kept = keptAfter(items, requestedIds);
        return feePolicy.partialCancelDeduction(group, kept, group.isShippingFeeDeductedByCancel());
    }

    private int expectedRefund(OrderDeliveryGroup group, OrderCancelRequest request, List<OrderProduct> items,
                               Set<Long> requestedIds) {
        int total = request.totalRefundAmount();
        if (keptAfter(items, requestedIds) <= 0) {
            return total + (group.getDeliveryFee() == null ? 0 : group.getDeliveryFee()) + group.getShippingFeeDeductedAmount();
        }
        return Math.max(0, total - deducted(group, items, requestedIds));
    }

    private static long keptAfter(List<OrderProduct> items, Set<Long> requestedIds) {
        return items.stream()
                .filter(item -> item.getStatus() != OrderProductStatus.CANCELLED && !requestedIds.contains(item.getId()))
                .mapToLong(item -> (long) item.getPrice() * item.getQuantity()).sum();
    }

    private SellerOrderDetailResponse.CancelRequestBlock.RequestItem toRequestItem(OrderCancelRequestItem item) {
        OrderProduct product = item.getOrderProduct();
        return new SellerOrderDetailResponse.CancelRequestBlock.RequestItem(
                product.getId(), product.getProductName(), product.getOptionName(), item.getQuantity(),
                item.getRefundAmount());
    }

    /** 소비자 표시명 — 실명, 없으면 닉네임(어드민 문의 화면과 같은 규칙). */
    private static String displayName(Users user) {
        if (user == null) {
            return null;
        }
        return user.getName() != null && !user.getName().isBlank() ? user.getName() : user.getNickname();
    }

    private SellerOrderDetailResponse.Timeline timeline(OrderDeliveryGroup group, LocalDateTime now, int confirmDays,
                                                        ClaimOverlay claims, DeliveryTrackingEvent lastTrackingEvent) {
        return new SellerOrderDetailResponse.Timeline(
                group.getShipDueAt(),
                group.getShipDueBusinessDays(),
                group.isShipDuePaused(),
                shipDuePolicy.remainingMinutes(group),
                group.getPrepareStartedAt(),
                group.getShippedAt(),
                group.getCarrier(),
                group.getCarrier() == null ? null : group.getCarrier().getLabel(),
                group.getTrackingNumber(),
                group.getLastTrackingAt(),
                lastTrackingEvent == null ? null : lastTrackingEvent.getLocation(),
                lastTrackingEvent == null ? null : lastTrackingEvent.getDescription(),
                group.getReturnDetectedAt(),
                group.getDeliveredAt(),
                group.getDeliveredSource() == null ? null : group.getDeliveredSource().getLabel(),
                // 보류 클레임이 구매확정을 세운다 — 보류 중인 날짜를 약속하지 않는다(35 설계서 5-1).
                group.confirmBaseAt() == null || claims.blocksConfirm() ? null
                        : group.confirmBaseAt().plusDays(confirmDays),
                group.getConfirmedAt(),
                group.getCancelledAt(),
                group.getCancelType() == null ? null : group.getCancelType().labelOf(group.getCancelActorType(), false),
                group.getCancelReasonCode() == null ? null : group.getCancelReasonCode().getLabel(),
                group.getCancelReasonDetail());
    }

    /**
     * 버튼 노출 규칙의 정본(§34-3). 배송완료 처리·요청 액션은 아예 없다 — 돈의 시점을 바꾸는 전이는
     * 브랜드 API 표면에 없다(설계서 0-3).
     */
    private SellerOrderDetailResponse.Actions actions(OrderDeliveryGroup group, boolean pendingCancel) {
        FulfillmentStatus status = group.getFulfillmentStatus();
        boolean workable = FulfillmentStatus.WORKABLE.contains(status);
        return new SellerOrderDetailResponse.Actions(
                status == FulfillmentStatus.NEW && !pendingCancel,
                status == FulfillmentStatus.PREPARING && !pendingCancel,
                status == FulfillmentStatus.SHIPPING,
                workable && !pendingCancel,
                // 승인·거부는 작업 큐 상태에서만 — 발송 뒤 취소는 반품 경로다(서버 가드와 같은 판정).
                workable && pendingCancel);
    }

    private Integer confirmRemainingDays(OrderDeliveryGroup group, LocalDateTime now, int confirmDays,
                                         ClaimOverlay claims) {
        if (group.getFulfillmentStatus() != FulfillmentStatus.DELIVERED || group.getDeliveredAt() == null
                || claims.blocksConfirm()) {
            return null;
        }
        long hours = Duration.between(now, group.confirmBaseAt().plusDays(confirmDays)).toHours();
        return (int) Math.max(0, (hours + 23) / 24);
    }

    private Set<Long> requestedProductIds(OrderCancelRequest request) {
        if (request == null) {
            return Set.of();
        }
        return request.getItems().stream()
                .map(item -> item.getOrderProduct().getId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }
}
