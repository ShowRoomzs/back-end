package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.global.config.properties.OrderProperties;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 주문 관리 「처리할 일」(68 계획 3-9 · AH-18 ② · AH-21) — 브랜드가 기한을 넘겨 운영자가 대신 할 수 있게 된 하위주문 세 가지. 목록 · 왼쪽 메뉴
 * 숫자 · 홈 할 일이 모두 이 리더 하나를 쓴다. 곧 운영자 일이 될 것(응답 기한이 남은 취소 요청 · 자동 알림이 3회가 안 된 주문 · 브랜드가 처리
 * 중인 재발송 · 환불)은 넣지 않는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderTodoReader {

    public enum Kind {
        /** 발송 기한이 지나고 자동 알림 3회에 답이 없다 → 송장 대행 · 운영자 취소. */
        SHIP_OVERDUE("발송 기한 지남"),
        /** 취소 요청 + 2영업일이 지났다 → 취소 요청 승인. */
        CANCEL_REQUEST_OVERDUE("취소 요청 미응답"),
        /** 소비자가 재발송 · 환불을 고르고 3영업일이 지났다 → 운영자 환불. */
        STALL_CHOICE_OVERDUE("환불 기한 지남");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /**
     * @param cancelRequestId 취소 요청 미응답만
     * @param shipment        송장이 여러 장인 하위주문에서 소비자가 고른 그 송장 — 그 밖은 null
     */
    public record Row(Kind kind, OrderDeliveryGroup group, LocalDateTime dueAt, Long cancelRequestId,
                      OrderShipment shipment) {
    }

    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderCancelRequestRepository cancelRequestRepository;
    private final OrderShipmentRepository shipmentRepository;
    private final ActOnBehalfPolicy actOnBehalfPolicy;
    private final AdminDuePolicy duePolicy;
    private final OrderProperties orderProperties;

    /** 기한이 가까운 순 — 많이 지난 것이 먼저다. */
    public List<Row> read(LocalDateTime now) {
        Pageable cap = PageRequest.of(0, Math.max(1, orderProperties.getException().getFetchLimit()));
        List<Row> rows = new ArrayList<>();
        deliveryGroupRepository.findShipOverdueForAdmin(now, cap).stream()
                .filter(group -> actOnBehalfPolicy.canActOnBehalf(group, now))
                .forEach(group -> rows.add(new Row(Kind.SHIP_OVERDUE, group, group.getShipDueAt(), null, null)));
        for (OrderCancelRequest request : cancelRequestRepository.findOverdueForAdmin(now, cap)) {
            rows.add(new Row(Kind.CANCEL_REQUEST_OVERDUE, request.getDeliveryGroup(), request.getRespondDueAt(),
                    request.getId(), null));
        }
        rows.addAll(stallChoiceOverdue(now, cap));
        rows.sort(Comparator.comparing(Row::dueAt).thenComparing(row -> row.group().getId()));
        return rows;
    }

    /** 「배송 이상」에서 빠지는 하위주문 — 처리할 일로 넘어갔다. */
    public Set<Long> movedFromDeliveryIssue(LocalDateTime now) {
        Pageable cap = PageRequest.of(0, Math.max(1, orderProperties.getException().getFetchLimit()));
        return stallChoiceOverdue(now, cap).stream().map(row -> row.group().getId()).collect(Collectors.toSet());
    }

    private List<Row> stallChoiceOverdue(LocalDateTime now, Pageable cap) {
        List<Row> rows = new ArrayList<>();
        for (OrderDeliveryGroup group : deliveryGroupRepository.findStallChoicesUnhandled(cap)) {
            addIfOverdue(rows, group, group.getStallChoiceAt(), null, now);
        }
        List<OrderShipment> shipments = shipmentRepository.findStallChoicesUnhandled(cap);
        if (!shipments.isEmpty()) {
            Map<Long, OrderDeliveryGroup> groups = deliveryGroupRepository.findAllById(
                            shipments.stream().map(OrderShipment::getDeliveryGroupId).distinct().toList()).stream()
                    .collect(Collectors.toMap(OrderDeliveryGroup::getId, Function.identity()));
            shipments.forEach(shipment -> addIfOverdue(rows, groups.get(shipment.getDeliveryGroupId()),
                    shipment.getStallChoiceAt(), shipment, now));
        }
        return rows;
    }

    private void addIfOverdue(List<Row> rows, OrderDeliveryGroup group, LocalDateTime chosenAt, OrderShipment shipment,
                              LocalDateTime now) {
        LocalDateTime dueAt = duePolicy.refundDueAt(chosenAt);
        if (AdminDuePolicy.isOverdue(dueAt, now)) {
            rows.add(new Row(Kind.STALL_CHOICE_OVERDUE, group, dueAt, null, shipment));
        }
    }
}
