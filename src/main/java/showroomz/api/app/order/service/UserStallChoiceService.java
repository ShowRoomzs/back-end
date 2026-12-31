package showroomz.api.app.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.order.dto.UserOrderDto;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.domain.order.service.OrderShipmentService;
import showroomz.domain.order.service.OrderStallChoiceService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 소비자 추적 정지 선택(C10-2 1d · 1021 결정 노트 기-15 【잠정】) — 배송 조회에서 들어온다. 선택은 한 번이고, 처리는 브랜드가 한다.
 */
@Service
@RequiredArgsConstructor
public class UserStallChoiceService {

    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderShipmentRepository shipmentRepository;
    private final OrderStallChoiceService stallChoiceService;

    @Transactional(readOnly = true)
    public UserOrderDto.StallChoiceResponse get(Long userId, Long deliveryGroupId, Long shipmentId) {
        OrderDeliveryGroup group = deliveryGroupRepository.findById(deliveryGroupId)
                .filter(found -> found.getOrder().getUser().getId().equals(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();
        return respond(group, shipmentId, now);
    }

    @Transactional
    public UserOrderDto.StallChoiceResponse choose(Long userId, Long deliveryGroupId,
                                                   UserOrderDto.StallChoiceRequest request) {
        LocalDateTime now = LocalDateTime.now();
        OrderDeliveryGroup group = stallChoiceService.choose(userId, deliveryGroupId, request.getShipmentId(),
                request.getChoice(), now);
        return respond(group, request.getShipmentId(), now);
    }

    /** 송장이 여러 장(또는 일부만 발송)이면 그 송장의 선택 — 송장을 안 주면 선택이 걸린 송장을 고른다(68 계획 · AH-15). */
    private UserOrderDto.StallChoiceResponse respond(OrderDeliveryGroup group, Long shipmentId, LocalDateTime now) {
        List<OrderShipment> shipments = shipmentRepository.findByDeliveryGroupId(group.getId());
        if (OrderShipmentService.tracksPerShipment(group, shipments)) {
            OrderShipment shipment = shipments.stream()
                    .filter(s -> shipmentId == null ? OrderStallChoiceService.view(s, now) != null : s.getId().equals(shipmentId))
                    .findFirst().orElse(null);
            return UserOrderDto.StallChoiceResponse.of(group.getId(), shipment == null ? null : shipment.getId(),
                    shipment == null ? null : OrderStallChoiceService.view(shipment, now));
        }
        return UserOrderDto.StallChoiceResponse.of(group.getId(), shipments.isEmpty() ? null : shipments.get(0).getId(),
                OrderStallChoiceService.view(group, now));
    }
}
