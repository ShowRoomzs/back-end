package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderCancelRequestItem;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.type.CancelRejectReason;
import showroomz.domain.order.type.CancelRequestReason;
import showroomz.domain.order.type.CancelRequestStatus;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.OrderProductStatus;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 취소 요청(34 설계서 1-5 · 1009 기획 수정본 3절) — 소비자가 만들고, 브랜드가 승인 · 거부한다. <b>자동 승인은 없다</b>(대표 결정
 * 2026-11-10) — 응답 기한(요청 + 2영업일)이 지나면 어드민 예외 관리 처리 지연에 올라오고, 운영자가 브랜드에 확인한 뒤 승인한다.
 * 브랜드 승인과 운영자 승인은 같은 길이다 — 요청 항목 취소 · 재고 원복 · 환불 큐(PG 즉시 자동).
 *
 * <p>요청이 걸린 하위주문은 <b>전체</b>가 발송 보류된다(결정 13) — 준비 시작 · 송장 등록 · 직권 취소의 조건부 UPDATE 가
 * 「검토 중 요청 없음」을 WHERE 에 넣고 있다. 발송을 못 하는 동안 발송기한도 멈춘다 — 거부 · 철회 · 일부 승인으로 발송이 다시 열리면 남은
 * 영업 시간부터 이어서 센다(1220 수정계획 3-1).
 */
@Service
@RequiredArgsConstructor
public class OrderCancelRequestService {

    private static final int DETAIL_MAX_LENGTH = 300;
    private static final int OPERATOR_NOTE_MAX_LENGTH = 500;

    private final OrderCancelRequestRepository cancelRequestRepository;
    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderProductRepository orderProductRepository;
    private final OrderFulfillmentService fulfillmentService;
    private final BusinessDayCalculator businessDayCalculator;
    private final ShipDuePolicy shipDuePolicy;
    private final OrderProperties orderProperties;
    private final ClaimFeePolicy feePolicy;
    private final ClaimFeeContextReader feeContextReader;
    private final DeliveryGroupProgress progress;

    // ------------------------------------------------------------------ 소비자 요청

    /**
     * 취소 요청 — 하위주문이 신규 · 상품준비중이고 요청 항목이 전부 그 하위주문의 결제된 항목이어야 한다. 항목 전량이다(수량 쪼개기
     * 없음). 준비 시작 전 단순 취소는 주문 전체 취소 API 가 따로 있다 — 여기는 그 길이 막힌 경우(준비 시작 · 일부 항목)의 길이다.
     */
    @Transactional
    public OrderCancelRequest request(Long userId, Long orderId, Long deliveryGroupId, List<Long> orderProductIds,
                                      CancelRequestReason reasonCode, String reasonDetail, LocalDateTime now) {
        if (orderProductIds == null || orderProductIds.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "취소할 상품을 선택해 주세요.");
        }
        if (reasonCode == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "취소 사유를 선택해 주세요.");
        }
        String detail = reasonDetail == null || reasonDetail.isBlank() ? null : reasonDetail.trim();
        if (reasonCode == CancelRequestReason.ETC && detail == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "취소 사유를 입력해 주세요.");
        }
        if (detail != null && detail.length() > DETAIL_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "취소 사유는 " + DETAIL_MAX_LENGTH + "자 이내로 입력해 주세요.");
        }
        // 하위주문을 잠근 뒤 본다 — 준비 시작 · 송장 등록과 같은 행을 다툰다.
        OrderDeliveryGroup group = deliveryGroupRepository.findForUpdate(deliveryGroupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        if (!group.getOrder().getId().equals(orderId) || !group.getOrder().isOwnedBy(userId)) {
            throw new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND);
        }
        if (!FulfillmentStatus.WORKABLE.contains(group.getFulfillmentStatus())) {
            throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "이미 발송됐거나 취소된 주문입니다.");
        }
        if (cancelRequestRepository.existsPendingByGroup(deliveryGroupId)) {
            throw new BusinessException(ErrorCode.CANCEL_REQUEST_PENDING_EXISTS);
        }
        Set<Long> ids = new HashSet<>(orderProductIds);
        Map<Long, OrderProduct> products = orderProductRepository.findAllByIdForUpdate(ids).stream()
                .collect(Collectors.toMap(OrderProduct::getId, Function.identity()));
        for (Long id : ids) {
            OrderProduct product = products.get(id);
            if (product == null || product.getDeliveryGroup() == null
                    || !product.getDeliveryGroup().getId().equals(deliveryGroupId)) {
                throw new BusinessException(ErrorCode.ORDER_PRODUCT_NOT_FOUND);
            }
            if (product.getStatus() != OrderProductStatus.PAID) {
                throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "취소할 수 없는 상품이 있습니다.");
            }
            if (product.isShipped()) {
                // 일부만 보낸 하위주문(68 계획 · AH-15 6번) — 보낸 상품은 받은 뒤 반품한다.
                throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "이미 배송중인 상품은 취소할 수 없어요.");
            }
        }
        OrderCancelRequest request = OrderCancelRequest.builder()
                .deliveryGroup(group)
                .order(group.getOrder())
                .requestedBy(userId)
                .reasonCode(reasonCode)
                .reasonDetail(detail)
                .statusAtRequest(group.getFulfillmentStatus())
                .requestedAt(now)
                .respondDueAt(businessDayCalculator.dueAt(now, orderProperties.getCancelRequestRespondBusinessDays()))
                .build();
        for (Long id : orderProductIds.stream().distinct().toList()) {
            OrderProduct product = products.get(id);
            request.addItem(OrderCancelRequestItem.builder()
                    .cancelRequest(request)
                    .orderProduct(product)
                    .quantity(product.getQuantity())
                    .refundAmount(product.getPrice() * product.getQuantity())
                    .build());
        }
        cancelRequestRepository.save(request);
        group.pauseShipDue(now);
        fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.CANCEL_REQUESTED,
                FulfillmentActorType.CONSUMER, userId, reasonCode.getLabel() + " · " + ids.size() + "건", now);
        return request;
    }

    // ------------------------------------------------------------------ 승인 · 거부 · 운영자 승인

    /**
     * 브랜드 승인 — 요청 항목만 취소 · 남은 항목 발송 · 환불은 PG 즉시 자동(환불 큐).
     *
     * @return 승인한 요청의 하위주문 id
     */
    @Transactional
    public Long approve(Long cancelRequestId, Long sellerId, LocalDateTime now) {
        return approveInternal(cancelRequestId, FulfillmentActorType.SELLER, sellerId, null, now);
    }

    /**
     * 운영자 승인(대표 결정 2026-11-10) — 자동 승인이 없어졌다. 응답 기한이 지난 검토 중 요청만, 운영자가 브랜드에 확인한 뒤 취소한다.
     * 브랜드 확인 내용은 필수다. 취소 · 재고 원복 · 환불 경로는 브랜드 승인과 같다.
     *
     * @return 승인한 요청의 하위주문 id
     */
    @Transactional
    public Long approveByOperator(Long cancelRequestId, Long adminId, String brandConfirmNote, LocalDateTime now) {
        String note = brandConfirmNote == null || brandConfirmNote.isBlank() ? null : brandConfirmNote.trim();
        if (note == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "브랜드 확인 내용을 입력해 주세요.");
        }
        if (note.length() > OPERATOR_NOTE_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "브랜드 확인 내용은 " + OPERATOR_NOTE_MAX_LENGTH + "자 이내로 입력해 주세요.");
        }
        OrderCancelRequest request = cancelRequestRepository.findById(cancelRequestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        if (request.getStatus() != CancelRequestStatus.PENDING) {
            throw new BusinessException(ErrorCode.CANCEL_REQUEST_ALREADY_DECIDED);
        }
        if (!isRespondOverdue(request, now)) {
            throw new BusinessException(ErrorCode.CANCEL_REQUEST_NOT_OVERDUE);
        }
        return approveInternal(cancelRequestId, FulfillmentActorType.ADMIN, adminId, note, now);
    }

    /** 운영자 승인 조건 — 검토 중이고 응답 기한이 지났다. 어드민 상세 · 예외 관리가 같은 식을 쓴다. */
    public static boolean isRespondOverdue(OrderCancelRequest request, LocalDateTime now) {
        return request.getStatus() == CancelRequestStatus.PENDING && request.getRespondDueAt() != null
                && request.getRespondDueAt().isBefore(now);
    }

    private Long approveInternal(Long cancelRequestId, FulfillmentActorType actorType, Long actorId, String note,
                                 LocalDateTime now) {
        OrderCancelRequest request = cancelRequestRepository.findWithGroup(cancelRequestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        OrderDeliveryGroup group = request.getDeliveryGroup();
        Long groupId = group.getId();
        List<OrderProduct> targets = request.getItems().stream().map(OrderCancelRequestItem::getOrderProduct).toList();
        boolean operator = actorType == FulfillmentActorType.ADMIN;
        if (cancelRequestRepository.approve(cancelRequestId, actorId, operator, note, now) != 1) {
            throw decisionFailure(cancelRequestId);
        }
        List<OrderProduct> cancelled = fulfillmentService.cancelItemsWithRestock(targets,
                OrderCancelType.REQUEST_APPROVED, now);
        int refundAmount = cancelled.stream().mapToInt(item -> item.getPrice() * item.getQuantity()).sum();
        int deductedShippingFee = 0;
        // 전 항목 승인일 때만 취소 탭 — 남은 항목이 없으면 그룹도 내리고 배송비까지 전액이다(§34-8).
        if (orderProductRepository.countActiveByGroup(groupId) == 0
                && deliveryGroupRepository.cancelByRequestApproval(groupId, now) == 1) {
            // 앞선 일부 취소에서 뺀 배송비도 돌려준다(AH-23)
            refundAmount += fulfillmentService.lastRefundShippingFee(group);
        } else {
            // 일부 취소의 최초 배송비 차감(68 계획 · AH-23) — 승인하는 순간 다시 계산한다 · 하위주문당 한 번.
            deductedShippingFee = Math.min(refundAmount, feePolicy.partialCancelDeduction(group,
                    feeContextReader.keptAmount(group), feeContextReader.alreadyDeducted(group)));
            if (deductedShippingFee > 0
                    && deliveryGroupRepository.markCancelShippingFeeDeducted(groupId, deductedShippingFee) == 1) {
                refundAmount -= deductedShippingFee;
            } else {
                deductedShippingFee = 0;
            }
        }
        // 남은 항목을 이미 다 보냈으면 배송중 · 배송완료로 넘어간다(AH-15 3 · 5번).
        progress.refresh(groupId, now);
        OrderDeliveryGroup reloaded = resumeShipDue(groupId, now);
        fulfillmentService.enqueueRefund(reloaded, RefundTaskSource.CANCEL_REQUEST_APPROVED, cancelRequestId,
                refundAmount);
        fulfillmentService.appendHistory(groupId, FulfillmentEventType.CANCEL_REQUEST_APPROVED, actorType, actorId,
                (operator ? "운영자 승인 · 응답 기한 경과 · 브랜드 확인: " + note + " · " : "") + "요청 " + cancelled.size()
                        + "건 취소 · 환불 " + String.format("%,d", refundAmount) + "원(PG 자동)"
                        + (deductedShippingFee > 0 ? " · 배송비 " + String.format("%,d", deductedShippingFee) + "원 차감" : ""),
                now);
        return groupId;
    }

    /** 거부 — 사유(드롭다운) 필수 · 기타면 상세 필수 · 소비자에게 그대로 전달 · 환불 없음 · 전 항목 배송 진행. */
    @Transactional
    public Long reject(Long cancelRequestId, Long sellerId, CancelRejectReason reasonCode, String detail,
                       LocalDateTime now) {
        String trimmed = detail == null || detail.isBlank() ? null : detail.trim();
        if (reasonCode == null || (reasonCode == CancelRejectReason.ETC && trimmed == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "거부 사유를 입력해 주세요.");
        }
        OrderCancelRequest request = cancelRequestRepository.findWithGroup(cancelRequestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        Long groupId = request.getDeliveryGroup().getId();
        if (cancelRequestRepository.reject(cancelRequestId, sellerId, reasonCode, trimmed, now) != 1) {
            throw decisionFailure(cancelRequestId);
        }
        resumeShipDue(groupId, now);
        fulfillmentService.appendHistory(groupId, FulfillmentEventType.CANCEL_REQUEST_REJECTED,
                FulfillmentActorType.SELLER, sellerId,
                reasonCode.getLabel() + (trimmed == null ? "" : " · " + trimmed), now);
        return groupId;
    }

    /**
     * 소비자 철회(46 수정계획 7-1) — 브랜드 확인 전(PENDING)에만. 요청 단위로 거두고, PENDING 이 빠지므로 송장 잠금이 풀린다.
     * 남의 주문 · 다른 주문의 요청은 있는지도 알리지 않는다(404). 다시 요청하는 것은 막지 않는다.
     *
     * @return 철회한 요청(갱신 전 적재본 — 상태는 호출자가 쓰지 않는다)
     */
    @Transactional
    public OrderCancelRequest withdraw(Long userId, Long orderId, Long cancelRequestId, LocalDateTime now) {
        OrderCancelRequest request = cancelRequestRepository.findWithGroup(cancelRequestId)
                .filter(found -> found.getOrder().getId().equals(orderId) && found.getOrder().isOwnedBy(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        Long groupId = request.getDeliveryGroup().getId();
        int itemCount = request.getItems().size();
        if (cancelRequestRepository.withdraw(cancelRequestId, userId, now) != 1) {
            throw new BusinessException(ErrorCode.CANCEL_REQUEST_ALREADY_DECIDED);
        }
        resumeShipDue(groupId, now);
        fulfillmentService.appendHistory(groupId, FulfillmentEventType.CANCEL_REQUEST_WITHDRAWN,
                FulfillmentActorType.CONSUMER, userId, "요청 " + itemCount + "건 철회 · 발송 재개", now);
        return request;
    }

    /** 발송기한 재개 — 전 항목이 취소돼 발송할 것이 없으면 멈춤 표시만 지운다. */
    private OrderDeliveryGroup resumeShipDue(Long groupId, LocalDateTime now) {
        OrderDeliveryGroup group = deliveryGroupRepository.findForUpdate(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        if (group.isShipDuePaused()) {
            group.resumeShipDue(FulfillmentStatus.WORKABLE.contains(group.getFulfillmentStatus())
                    ? shipDuePolicy.resumedDueAt(group, now) : group.getShipDueAt());
        }
        return group;
    }

    /** 승인·거부 0행 — 요청이 이미 결정됐으면 409 ALREADY_DECIDED, 아직 PENDING 이면 그룹이 작업 큐를 벗어난 것이다. */
    private BusinessException decisionFailure(Long cancelRequestId) {
        boolean stillPending = cancelRequestRepository.findStatus(cancelRequestId)
                .map(status -> status == CancelRequestStatus.PENDING)
                .orElse(false);
        return new BusinessException(stillPending ? ErrorCode.ORDER_STATE_CHANGED
                : ErrorCode.CANCEL_REQUEST_ALREADY_DECIDED);
    }
}
