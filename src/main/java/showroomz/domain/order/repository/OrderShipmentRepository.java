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
     * 따로 추적할 송장 — 아직 도착하지 않았고, 하위주문의 대표 송장(하위주문의 송장 칸)이 아닌 것. 대표 송장은 하위주문 추적 배치가 본다.
     */
    @Query("SELECT s FROM OrderShipment s, OrderDeliveryGroup g WHERE g.id = s.deliveryGroupId AND s.id > :afterId "
            + "AND s.deliveredAt IS NULL AND s.returnDetectedAt IS NULL "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "    showroomz.domain.order.type.FulfillmentStatus.SHIPPING) "
            // 대표 송장 = 배송중 하위주문의 가장 늦게 등록한 송장(하위주문 추적 배치가 본다). 상품준비중(일부 발송)이면 전부 따로 본다.
            + "AND (g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING "
            + "    OR s.id < (SELECT MAX(s2.id) FROM OrderShipment s2 WHERE s2.deliveryGroupId = s.deliveryGroupId)) "
            + "ORDER BY s.id ASC")
    List<OrderShipment> findSecondaryTrackingTargets(@Param("afterId") long afterId, Pageable pageable);

    @Query("SELECT COUNT(s) FROM OrderShipment s WHERE s.deliveryGroupId = :groupId AND s.deliveredAt IS NULL")
    long countUndelivered(@Param("groupId") Long groupId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM OrderShipment s WHERE s.id = :id "
            + "AND NOT EXISTS (SELECT p FROM OrderProduct p WHERE p.shipmentId = s.id)")
    int deleteIfEmpty(@Param("id") Long id);
}
