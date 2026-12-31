package showroomz.domain.order.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.type.DeliveryCarrier;

import java.util.Collection;
import java.util.List;

public interface OrderShipmentRepository extends JpaRepository<OrderShipment, Long> {

    @Query("SELECT s FROM OrderShipment s WHERE s.deliveryGroupId IN :groupIds ORDER BY s.shippedAt ASC, s.id ASC")
    List<OrderShipment> findByDeliveryGroupIds(@Param("groupIds") Collection<Long> groupIds);

    @Query("SELECT s FROM OrderShipment s WHERE s.deliveryGroupId = :groupId ORDER BY s.shippedAt ASC, s.id ASC")
    List<OrderShipment> findByDeliveryGroupId(@Param("groupId") Long groupId);

    /** 다른 하위주문이 쓰는 같은 송장(중복 검사 · 요청서 9번) — 취소 · 반송으로 끝난 주문은 빼지 않는다(송장은 사실이다). */
    @Query("SELECT s FROM OrderShipment s WHERE s.carrier = :carrier AND s.trackingNumber = :trackingNumber "
            + "AND s.deliveryGroupId <> :selfGroupId")
    List<OrderShipment> findOthersByInvoice(@Param("carrier") DeliveryCarrier carrier,
                                            @Param("trackingNumber") String trackingNumber,
                                            @Param("selfGroupId") Long selfGroupId);

    /** 송장번호로 찾기 — 어드민 검색은 어느 송장으로 찾아도 그 주문이 나온다(요청서 11번). */
    @Query("SELECT DISTINCT s.deliveryGroupId FROM OrderShipment s WHERE s.trackingNumber = :trackingNumber")
    List<Long> findGroupIdsByTrackingNumber(@Param("trackingNumber") String trackingNumber);

    /**
     * 송장마다 추적할 송장(요청서 7번) — 일부만 보낸 하위주문의 송장 · 송장이 여러 장인 하위주문의 송장 전부. 배송중이고 송장이 한 장이면
     * 하위주문 추적 배치가 본다. 도착 · 반송 완료 · 항목이 모두 취소된 송장은 더 보지 않는다.
     */
    @Query("SELECT s FROM OrderShipment s, OrderDeliveryGroup g WHERE g.id = s.deliveryGroupId AND s.id > :afterId "
            + "AND s.deliveredAt IS NULL AND s.returnCompletedAt IS NULL "
            + "AND (g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING "
            + "    OR (g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "        AND (SELECT COUNT(s2) FROM OrderShipment s2 WHERE s2.deliveryGroupId = s.deliveryGroupId) > 1)) "
            + "AND EXISTS (SELECT p FROM OrderProduct p WHERE p.shipmentId = s.id "
            + "    AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID) "
            + "ORDER BY s.id ASC")
    List<OrderShipment> findShipmentTrackingTargets(@Param("afterId") long afterId, Pageable pageable);

    long countByDeliveryGroupId(Long deliveryGroupId);

    /** 소비자 선택이 열린 송장(요청서 15번) — 조회 멈춤 · 미선택 · 개방 시각이 (since, now]. */
    @Query("SELECT s FROM OrderShipment s WHERE s.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED "
            + "AND s.deliveredAt IS NULL AND s.stallChoice IS NULL "
            + "AND s.stallChoiceOpenAt > :since AND s.stallChoiceOpenAt <= :now "
            + "AND EXISTS (SELECT p FROM OrderProduct p WHERE p.shipmentId = s.id "
            + "    AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID) "
            + "AND EXISTS (SELECT g FROM OrderDeliveryGroup g WHERE g.id = s.deliveryGroupId AND g.trackingAlert IS NULL) "
            + "ORDER BY s.id ASC")
    List<OrderShipment> findStallChoicesOpened(@Param("since") java.time.LocalDateTime since,
                                               @Param("now") java.time.LocalDateTime now, Pageable pageable);

    /** 소비자가 골랐는데 아직 처리되지 않은 송장(AH-18 ②) — 송장이 여러 장이거나 일부만 보낸 하위주문. */
    @Query("SELECT s FROM OrderShipment s WHERE s.stallChoiceAt IS NOT NULL "
            + "AND s.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED "
            + "AND s.deliveredAt IS NULL AND s.returnCompletedAt IS NULL "
            + "AND EXISTS (SELECT p FROM OrderProduct p WHERE p.shipmentId = s.id "
            + "    AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID) "
            + "AND EXISTS (SELECT g FROM OrderDeliveryGroup g WHERE g.id = s.deliveryGroupId AND g.trackingAlert IS NULL "
            + "    AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "        showroomz.domain.order.type.FulfillmentStatus.SHIPPING)) "
            + "ORDER BY s.stallChoiceAt ASC, s.id ASC")
    List<OrderShipment> findStallChoicesUnhandled(Pageable limit);

    /** 송장 행 잠금 — 소비자 선택 · 환불 처리 · 추적이 같은 송장을 다툴 때. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM OrderShipment s WHERE s.id = :id")
    java.util.Optional<OrderShipment> findForUpdate(@Param("id") Long id);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM OrderShipment s WHERE s.id = :id "
            + "AND NOT EXISTS (SELECT p FROM OrderProduct p WHERE p.shipmentId = s.id)")
    int deleteIfEmpty(@Param("id") Long id);
}
