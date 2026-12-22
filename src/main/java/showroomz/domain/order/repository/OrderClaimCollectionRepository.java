package showroomz.domain.order.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.order.entity.OrderClaimCollection;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OrderClaimCollectionRepository extends JpaRepository<OrderClaimCollection, Long> {

    /** 멱등 — 같은 키의 재시도가 요청을 둘 만들지 않는다(주문 생성과 같은 규약). */
    Optional<OrderClaimCollection> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    /**
     * 같은 하위주문의 다른 반품에서 이미 최초 배송비를 뺐는가(1021 설계서 3-3 — 하위주문당 한 번). 취소로 끝난 요청 · 결제 전 초안은 세지 않는다.
     */
    @Query("SELECT COUNT(c) > 0 FROM OrderClaimCollection c "
            + "WHERE c.deliveryGroup.id = :deliveryGroupId AND c.returnDeduction > 0 "
            + "AND EXISTS (SELECT 1 FROM OrderClaim oc WHERE oc.collection = c "
            + "AND (oc.result IS NULL OR oc.result <> showroomz.domain.order.type.ClaimResult.CANCELLED))")
    boolean existsInitialFeeDeducted(@Param("deliveryGroupId") Long deliveryGroupId);

    /** 그 하위주문의 최초 결제 배송비를 이미 돌려줬는가. */
    @Query("SELECT COUNT(k) > 0 FROM OrderClaimCollection k WHERE k.deliveryGroup.id = :deliveryGroupId AND k.paidFeeRefund > 0")
    boolean existsPaidFeeRefunded(@Param("deliveryGroupId") Long deliveryGroupId);

    /** 공구 하위주문별로 돌려준 최초 결제 배송비 — [하위주문 id, 합]. 정산의 배송비 가산에서 뺀다. */
    @Query("SELECT k.deliveryGroup.id, SUM(k.paidFeeRefund) FROM OrderClaimCollection k "
            + "WHERE k.deliveryGroup.groupBuy.id = :groupBuyId AND k.paidFeeRefund > 0 GROUP BY k.deliveryGroup.id")
    List<Object[]> sumPaidFeeRefundByGroupBuy(@Param("groupBuyId") Long groupBuyId);

    /**
     * 공구의 「반품 시 차감한 배송비」(최초 배송비 + 반품 배송비) — [건수, 합](1021 설계서 6-1 · 요청 W). 판정이 끝났고 취소로 끝나지 않은
     * 요청만 · 차감액이 있는 것만.
     */
    @Query("SELECT COUNT(k), COALESCE(SUM(k.returnDeduction + k.returnFeeDeduction), 0) FROM OrderClaimCollection k "
            + "WHERE k.deliveryGroup.groupBuy.id = :groupBuyId AND k.finalizedAt IS NOT NULL "
            + "AND k.returnDeduction + k.returnFeeDeduction > 0 "
            + "AND EXISTS (SELECT c.id FROM OrderClaim c WHERE c.collection = k "
            + "    AND (c.result IS NULL OR c.result <> showroomz.domain.order.type.ClaimResult.CANCELLED))")
    List<Object[]> sumReturnDeductionByGroupBuy(@Param("groupBuyId") Long groupBuyId);

    /** 회수 송장 입력·정정·자동 취소가 같은 요청을 다툰다 — 요청 행을 잠가 줄을 세운다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT k FROM OrderClaimCollection k WHERE k.id = :id")
    Optional<OrderClaimCollection> findForUpdate(@Param("id") Long id);

    /** 회수 추적 대상 — 회수 중인 클레임이 있고 송장이 있는 요청. id 커서로 이어 읽는다. */
    @Query("SELECT k FROM OrderClaimCollection k WHERE k.carrier IS NOT NULL AND k.trackingNumber IS NOT NULL "
            + "AND k.id > :afterId AND EXISTS (SELECT c FROM OrderClaim c WHERE c.collection = k "
            + "    AND c.status = showroomz.domain.order.type.ClaimStatus.COLLECTING) ORDER BY k.id ASC")
    List<OrderClaimCollection> findCollectionTrackingTargets(@Param("afterId") Long afterId, Pageable pageable);

    /** 회수 추적 갱신 — 폴링 당시 송장이 그대로일 때만(그사이 정정됐으면 0행). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderClaimCollection k SET k.lastTrackingAt = :at, k.lastTrackingLabel = :label "
            + "WHERE k.id = :id AND k.carrier = :carrier AND k.trackingNumber = :trackingNumber")
    int touchTracking(@Param("id") Long id, @Param("carrier") showroomz.domain.order.type.DeliveryCarrier carrier,
                      @Param("trackingNumber") String trackingNumber, @Param("at") LocalDateTime at,
                      @Param("label") String label);

    /** 추적상 브랜드 도착 — 처음 감지한 시각만 적는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderClaimCollection k SET k.arrivedAt = :at "
            + "WHERE k.id = :id AND k.arrivedAt IS NULL AND k.carrier = :carrier AND k.trackingNumber = :trackingNumber")
    int markArrived(@Param("id") Long id, @Param("carrier") showroomz.domain.order.type.DeliveryCarrier carrier,
                    @Param("trackingNumber") String trackingNumber, @Param("at") LocalDateTime at);

    /** 그 소비자가 그 하위주문에 남긴 결제 대기 초안 — 내용을 고쳐 다시 요청하면 먼저 지운다(묶인 수량·재고를 푼다). */
    @Query("SELECT DISTINCT k.id FROM OrderClaimCollection k WHERE k.userId = :userId "
            + "AND k.deliveryGroup.id = :deliveryGroupId "
            + "AND EXISTS (SELECT c FROM OrderClaim c WHERE c.collection = k "
            + "    AND c.status = showroomz.domain.order.type.ClaimStatus.PAYMENT_PENDING)")
    List<Long> findDraftIds(@Param("userId") Long userId, @Param("deliveryGroupId") Long deliveryGroupId);

    /**
     * 결제 없이 남은 오래된 초안 — 삭제 배치의 대상. 결제창이 아직 열려 있을 수 있는 것(READY 결제가 있는 것)은 빼고,
     * 그 결제가 실패로 정리된 다음 회차에 지운다.
     */
    @Query("SELECT k.id FROM OrderClaimCollection k WHERE k.createdAt < :before "
            + "AND EXISTS (SELECT c FROM OrderClaim c WHERE c.collection = k "
            + "    AND c.status = showroomz.domain.order.type.ClaimStatus.PAYMENT_PENDING) "
            + "AND NOT EXISTS (SELECT p FROM OrderClaimPayment p WHERE p.collectionId = k.id "
            + "    AND p.status = showroomz.domain.order.type.ClaimPaymentStatus.READY) "
            + "ORDER BY k.id ASC")
    List<Long> findStaleDraftIds(@Param("before") LocalDateTime before, Pageable pageable);

    /** 회수 송장 등록 기한이 지났는데 아직 회수 대기인 요청 — 자동 취소 배치의 대상(전이 #14). */
    @Query("SELECT k.id FROM OrderClaimCollection k WHERE k.invoiceDueAt < :now "
            + "AND EXISTS (SELECT c FROM OrderClaim c WHERE c.collection = k "
            + "    AND c.status = showroomz.domain.order.type.ClaimStatus.REQUESTED) "
            + "ORDER BY k.invoiceDueAt ASC, k.id ASC")
    List<Long> findIdsWithExpiredInvoice(@Param("now") LocalDateTime now, Pageable pageable);

    /**
     * 공구의 반품 · 교환 배송비 — [비용 부담, 유형, 건수, 반품 배송비 차감 합, 착불 회수 운임 합](파트너 정산 설계서 1-1). 판정이 끝난 요청만(검수 전에 사라진
     * 요청 — 전부 요청 취소 — 은 뺀다). 정산 생성 조건이 「미종결 0」이라 판정 대기 행은 생길 수 없다.
     */
    @Query("SELECT k.feeBearer, k.type, COUNT(k), COALESCE(SUM(k.returnDeduction + k.returnFeeDeduction), 0), "
            // 착불 회수 운임 — ClaimFeePolicy.collectFreight 와 같은 식.
            + "COALESCE(SUM(CASE WHEN g.returnDeliveryFee IS NULL THEN g.baseDeliveryFee "
            + "    ELSE g.returnDeliveryFee + g.regionSurcharge END), 0) FROM OrderClaimCollection k JOIN k.deliveryGroup g "
            + "WHERE g.groupBuy.id = :groupBuyId AND k.finalizedAt IS NOT NULL "
            + "AND EXISTS (SELECT c.id FROM OrderClaim c WHERE c.collection = k "
            + "    AND (c.result IS NULL OR c.result <> showroomz.domain.order.type.ClaimResult.CANCELLED)) "
            + "GROUP BY k.feeBearer, k.type")
    List<Object[]> sumFeesByGroupBuy(@Param("groupBuyId") Long groupBuyId);
}
