package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.transaction.dto.AdminOrderDto;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.service.OrderCancelRequestService;
import showroomz.domain.order.service.OrderClaimService;
import showroomz.domain.order.service.OrderFulfillmentService;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.OrderProductStatus;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.SellerCancelReason;
import showroomz.global.delivery.tracker.DeliveryTrackerPort;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.ValidationResult;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 어드민 주문 조치(06a B3~B6 · 1009 기획 수정본 8-1). 운영자는 이해당사자의 일을 대신하지 않는다 — 대행은 조건(발송 기한 경과 ·
 * 자동 알림 3회 무응답)이 찼을 때만, 돈은 편입만 하고 집행은 환불 관리의 재확인에서만 나간다.
 */
@Service
@RequiredArgsConstructor
public class AdminOrderCommandService {

    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderProductRepository orderProductRepository;
    private final OrderCancelRequestRepository cancelRequestRepository;
    private final OrderFulfillmentService fulfillmentService;
    private final OrderClaimService claimService;
    private final OrderCancelRequestService cancelRequestService;
    private final AdminOrderQueryService queryService;
    private final ActOnBehalfPolicy actOnBehalfPolicy;
    private final OperatorRefundLimit refundLimit;
    private final DeliveryTrackerPort tracker;
    private final showroomz.domain.order.service.OrderShipmentService shipmentService;
    private final showroomz.domain.order.repository.OrderShipmentRepository shipmentRepository;

    /** B3 배송완료일 정정 — 소비자 수령일 이의. 「직권 배송완료」는 없다. 구매확정 기산점도 같은 만큼 옮긴다. */
    @Transactional
    public AdminOrderDto.DetailResponse correctDeliveredAt(Long adminId, Long deliveryGroupId,
                                                           AdminOrderDto.CorrectDeliveredAtRequest request) {
        LocalDateTime now = LocalDateTime.now();
        OrderDeliveryGroup group = loadGroup(deliveryGroupId);
        List<showroomz.domain.order.entity.OrderShipment> shipments = shipmentRepository.findByDeliveryGroupId(deliveryGroupId);
        Long orderId = group.getOrder().getId();
        // 송장이 여러 장이면 송장마다 고친다(68 계획 · AH-15 8번) — 하위주문의 배송완료 시각은 마지막 도착이다.
        showroomz.domain.order.entity.OrderShipment shipment = shipments.stream()
                .filter(s -> request.shipmentId() == null ? shipments.size() == 1 : s.getId().equals(request.shipmentId()))
                .findFirst().orElse(null);
        if ((shipment == null && !shipments.isEmpty())
                || (shipments.size() > 1 && !shipment.isDelivered())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "도착한 송장을 골라 주세요.");
        }
        boolean delivered = group.getFulfillmentStatus() == FulfillmentStatus.DELIVERED && group.getDeliveredAt() != null;
        boolean partlyArrived = shipment != null && shipment.isDelivered()
                && (group.getFulfillmentStatus() == FulfillmentStatus.PREPARING
                || group.getFulfillmentStatus() == FulfillmentStatus.SHIPPING);
        if (!delivered && !partlyArrived) {
            throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "배송완료 상태에서만 수정할 수 있습니다.");
        }
        boolean single = delivered && shipments.size() <= 1; // 송장이 한 장이면 하위주문의 칸이 기준이다
        LocalDateTime shippedAt = shipment != null && !single ? shipment.getShippedAt() : group.getShippedAt();
        if (request.deliveredAt().isAfter(now) || (shippedAt != null && request.deliveredAt().isBefore(shippedAt))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "수령일은 발송 이후 · 지금 이전이어야 합니다.");
        }
        LocalDateTime before = shipment != null && !single && shipment.isDelivered() ? shipment.getDeliveredAt() : group.getDeliveredAt();
        LocalDateTime groupBefore = group.getDeliveredAt();
        LocalDateTime restart = group.getConfirmRestartAt();
        LocalDateTime groupAfter = request.deliveredAt();
        if (shipment != null) {
            shipment.correctDeliveredAt(request.deliveredAt(), adminId, now);
            shipmentRepository.saveAndFlush(shipment);
            groupAfter = shipments.stream().map(showroomz.domain.order.entity.OrderShipment::getDeliveredAt)
                    .filter(java.util.Objects::nonNull).max(LocalDateTime::compareTo).orElse(groupAfter);
        }
        if (delivered) {
            if (deliveryGroupRepository.correctDeliveredAt(deliveryGroupId, groupAfter, adminId) != 1) {
                throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED);
            }
            if (restart != null) {
                deliveryGroupRepository.setConfirmRestartAt(deliveryGroupId,
                        restart.plus(Duration.between(groupBefore, groupAfter)));
            }
        }
        fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.DELIVERED_AT_CORRECTED,
                FulfillmentActorType.ADMIN, adminId, KstDates.toKstDate(before) + " → " + KstDates.toKstDate(request.deliveredAt())
                        + (shipments.size() > 1 ? " · " + shipment.getCarrier().getLabel() + " " + shipment.getTrackingNumber() : "")
                        + " · " + request.reason(), now);
        return queryService.getOrder(orderId, adminId);
    }

    /** B4 운영자 대행 송장 등록 — 상품준비중 ∧ 대행 조건(발송 기한 경과 · 자동 알림 무응답). 브랜드 등록과 같은 전이다. */
    @Transactional
    public AdminOrderDto.DetailResponse registerShipment(Long adminId, Long deliveryGroupId,
                                                         AdminOrderDto.ShipmentRequest request) {
        LocalDateTime now = LocalDateTime.now();
        OrderDeliveryGroup group = loadGroup(deliveryGroupId);
        if (!actOnBehalfPolicy.canActOnBehalf(group, now)) {
            throw new BusinessException(ErrorCode.ORDER_ACT_ON_BEHALF_NOT_ALLOWED);
        }
        String trackingNumber = request.trackingNumber().replaceAll("[^0-9]", "");
        if (!request.carrier().isSelectable() || trackingNumber.isEmpty()
                || tracker.validateInvoice(request.carrier(), trackingNumber) == ValidationResult.INVALID) {
            throw new BusinessException(ErrorCode.INVOICE_FORMAT_INVALID);
        }
        boolean duplicate = deliveryGroupRepository.findActiveByInvoice(request.carrier(), trackingNumber,
                FulfillmentStatus.INVOICE_ACTIVE).stream().anyMatch(other -> !other.getId().equals(deliveryGroupId))
                || shipmentService.findOtherGroupUsing(request.carrier(), trackingNumber, deliveryGroupId) != null;
        if (duplicate) {
            throw new BusinessException(ErrorCode.INVOICE_DUPLICATE);
        }
        Long orderId = group.getOrder().getId();
        var registration = shipmentService.register(deliveryGroupId, null, request.itemNos(), request.carrier(),
                trackingNumber, now,
                () -> deliveryGroupRepository.registerInvoiceByAdmin(deliveryGroupId, request.carrier(), trackingNumber, now));
        if (!registration.succeeded()) {
            if (!"STATE_CHANGED".equals(registration.code())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, registration.message());
            }
            throw new BusinessException(cancelRequestRepository.existsPendingByGroup(deliveryGroupId)
                    ? ErrorCode.CANCEL_REQUEST_PENDING_EXISTS : ErrorCode.ORDER_STATE_CHANGED);
        }
        fulfillmentService.appendShipmentHistory(deliveryGroupId, registration.shipmentId(), FulfillmentEventType.INVOICE_REGISTERED,
                FulfillmentActorType.ADMIN, adminId, "운영자 대행 · " + request.carrier().getLabel() + " " + trackingNumber
                        + (request.itemNos() == null || request.itemNos().isEmpty() ? "" : " · 상품 " + registration.itemNos())
                        + (request.note() == null || request.note().isBlank() ? "" : " · " + request.note()), now);
        return queryService.getOrder(orderId, adminId);
    }

    /**
     * B4 · B5 대행 직권 취소(미발송분) — 대행 조건을 채웠거나 위해성 사유(상품 하자)일 때. 브랜드 직권 취소와 같은 전이 · 재고 원복 ·
     * PG 즉시 자동 환불(배송비 포함 전액).
     */
    @Transactional
    public AdminOrderDto.DetailResponse cancel(Long adminId, Long deliveryGroupId, AdminOrderDto.CancelCommand request) {
        LocalDateTime now = LocalDateTime.now();
        OrderDeliveryGroup group = loadGroup(deliveryGroupId);
        if (request.reasonCode() != SellerCancelReason.DEFECT && !actOnBehalfPolicy.canActOnBehalf(group, now)) {
            throw new BusinessException(ErrorCode.ORDER_ACT_ON_BEHALF_NOT_ALLOWED);
        }
        Long orderId = group.getOrder().getId();
        // 이미 보낸 상품이 있으면 남은 상품만 취소한다(68 계획 · AH-15 6번).
        var partial = fulfillmentService.cancelUnshipped(deliveryGroupId, null, FulfillmentActorType.ADMIN,
                request.reasonCode(), request.consumerMessage(), now);
        if (partial != null) {
            if (partial.cancelledCount() == 0) {
                throw new BusinessException(cancelRequestRepository.existsPendingByGroup(deliveryGroupId)
                        ? ErrorCode.CANCEL_REQUEST_PENDING_EXISTS : ErrorCode.ORDER_STATE_CHANGED);
            }
            fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.CANCELLED_BY_SELLER,
                    FulfillmentActorType.ADMIN, adminId, "운영자 대행 · 남은 상품 " + partial.cancelledCount() + "건 · "
                            + request.reasonCode().getLabel() + " · " + request.consumerMessage(), now);
            return queryService.getOrder(orderId, adminId);
        }
        List<OrderProduct> paidItems = orderProductRepository.findByDeliveryGroupIds(List.of(deliveryGroupId)).stream()
                .filter(item -> item.getStatus() == OrderProductStatus.PAID).toList();
        if (deliveryGroupRepository.cancelByAdmin(deliveryGroupId, request.reasonCode(), request.consumerMessage(), now)
                != 1) {
            throw new BusinessException(cancelRequestRepository.existsPendingByGroup(deliveryGroupId)
                    ? ErrorCode.CANCEL_REQUEST_PENDING_EXISTS : ErrorCode.ORDER_STATE_CHANGED);
        }
        List<OrderProduct> cancelled = fulfillmentService.cancelItemsWithRestock(paidItems,
                OrderCancelType.SELLER_DIRECT, now);
        OrderDeliveryGroup reloaded = loadGroup(deliveryGroupId);
        int refundAmount = cancelled.stream().mapToInt(item -> item.getPrice() * item.getQuantity()).sum()
                + fulfillmentService.lastRefundShippingFee(reloaded);
        fulfillmentService.enqueueRefund(reloaded, RefundTaskSource.SELLER_DIRECT_CANCEL, null, refundAmount);
        fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.CANCELLED_BY_SELLER,
                FulfillmentActorType.ADMIN, adminId, "운영자 대행 · " + request.reasonCode().getLabel() + " · "
                        + request.consumerMessage(), now);
        return queryService.getOrder(orderId, adminId);
    }

    /**
     * 취소 요청 운영자 승인(대표 결정 2026-11-10) — 자동 승인 대신. 브랜드 응답 마감(요청 + 2영업일)이 지난 검토 중 요청을, 운영자가
     * 브랜드에 확인한 뒤 승인한다. 요청 항목 취소 · 재고 원복 · PG 즉시 자동 환불은 브랜드 승인과 같다.
     */
    @Transactional
    public AdminOrderDto.DetailResponse approveCancelRequest(Long adminId, Long cancelRequestId,
                                                             AdminOrderDto.CancelRequestApproveCommand request) {
        LocalDateTime now = LocalDateTime.now();
        Long groupId = cancelRequestService.approveByOperator(cancelRequestId, adminId, request.brandConfirmNote(), now);
        return queryService.getOrder(loadGroup(groupId).getOrder().getId(), adminId);
    }

    /**
     * B5 운영자 사유 환불 편입 — 위해성 리콜(발송분) · 구매확정 후 하자 등. <b>편입만</b> 한다 — 돈은 환불 관리(06c)의 재확인
     * 다이얼로그에서만 나간다. 결제의 취소 가능 잔액(아직 나가지 않은 환불 포함)을 넘지 못한다.
     */
    @Transactional
    public AdminOrderDto.DetailResponse enqueueRefund(Long adminId, Long deliveryGroupId,
                                                      AdminOrderDto.OperatorRefundRequest request) {
        if (request.reason().isClaimBound()) {
            // 클레임을 닫는 사유는 서버가 금액을 계산하는 06b 경로로만 — 운영자 입력 금액으로 받지 않는다(41 보고 1번).
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "반려 이의 인용 · 검수 무응답 환불은 반품·교환 상세에서 편입합니다.");
        }
        String carrierCheck = request.carrierCheckResult() == null ? null : request.carrierCheckResult().trim();
        if (request.reason() == showroomz.domain.order.type.OperatorRefundReason.NOT_RECEIVED
                && (carrierCheck == null || carrierCheck.isEmpty())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "상품 미수령 환불은 택배사 조회 결과를 적어 주세요.");
        }
        String detail = carrierCheck == null || carrierCheck.isEmpty() ? request.detail()
                : request.detail() + " · 택배사 조회: " + carrierCheck;
        LocalDateTime now = LocalDateTime.now();
        OrderDeliveryGroup group = deliveryGroupRepository.findForUpdate(deliveryGroupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        FulfillmentStatus status = group.getFulfillmentStatus();
        if (status == FulfillmentStatus.PENDING || status == FulfillmentStatus.NEW
                || status == FulfillmentStatus.PREPARING || status == FulfillmentStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "발송 전 주문은 운영자 취소로 환불합니다.");
        }
        if (status == FulfillmentStatus.RETURNING) {
            // 반송은 완료 감지 때 PG 자동 환불로 끝난다 — 운영자 편입이 끼면 같은 돈이 두 길로 나간다.
            throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "반송 중인 주문은 반송 완료 시 자동 환불됩니다.");
        }
        checkRefundable(group, request.amount());
        Long orderId = group.getOrder().getId();
        fulfillmentService.enqueueOperatorRefund(group, null, request.amount(), request.reason(),
                detail, adminId, now);
        return queryService.getOrder(orderId, adminId);
    }

    /** B6 구매확정 후 하자 · 반품 대신 열기 — 이후는 일반 반품과 같다(회수 송장은 소비자 · 검수는 브랜드). */
    @Transactional
    public AdminOrderDto.DefectClaimResponse openDefectClaim(Long adminId, Long deliveryGroupId,
                                                             AdminOrderDto.DefectClaimRequest request) {
        OrderClaimService.RequestResult result = claimService.openDefectClaimByOperator(adminId, deliveryGroupId,
                request.items().stream()
                        .map(item -> new OrderClaimService.Item(item.orderProductId(), item.quantity())).toList(),
                request.reasonCode(), request.detail(), request.evidenceImageUrls(), request.defectNoticedOn(),
                LocalDateTime.now());
        return new AdminOrderDto.DefectClaimResponse(result.collectionId(), result.claimIds());
    }

    /** 운영자 사유 환불의 상한 — 결제의 취소 가능 잔액 − 아직 나가지 않은 환불. 상세의 버튼과 같은 식이다. */
    void checkRefundable(OrderDeliveryGroup group, int amount) {
        Integer available = refundLimit.available(group.getOrder());
        if (available == null) {
            return; // 결제 밖 주문 — 운영자가 수동 기록한다.
        }
        if (amount > available) {
            throw new BusinessException(ErrorCode.REFUND_AMOUNT_EXCEEDED,
                    "환불액이 취소 가능 잔액(" + String.format("%,d", available) + "원)보다 큽니다.");
        }
    }

    private OrderDeliveryGroup loadGroup(Long deliveryGroupId) {
        return deliveryGroupRepository.findById(deliveryGroupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
    }
}
