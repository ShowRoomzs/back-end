package showroomz.domain.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.order.entity.OrderClaimCharge;

import java.util.Collection;
import java.util.List;

public interface OrderClaimChargeRepository extends JpaRepository<OrderClaimCharge, Long> {

    @Query("SELECT h FROM OrderClaimCharge h WHERE h.collection.id = :collectionId ORDER BY h.id ASC")
    List<OrderClaimCharge> findByCollectionId(@Param("collectionId") Long collectionId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM OrderClaimCharge h WHERE h.collection.id = :collectionId")
    int deleteByCollectionId(@Param("collectionId") Long collectionId);

    @Query("SELECT h FROM OrderClaimCharge h WHERE h.collection.id IN :collectionIds ORDER BY h.id ASC")
    List<OrderClaimCharge> findByCollectionIds(@Param("collectionIds") Collection<Long> collectionIds);

    /**
     * 공구 하위주문 클레임의 재발송비 — [건수, 합](44 어드민 설계서 2-2). 소비자가 낸 돈(결제 · 환불액 차감 · 교환 결제분 충당)만 —
     * 브랜드 부담(WAIVED) · 소멸 · 결제 취소 · 결제 대기는 뺀다. 브랜드 수취액에 가산된다(§41-4 ⑦).
     */
    @Query("SELECT COUNT(h), COALESCE(SUM(h.amount), 0) FROM OrderClaimCharge h JOIN h.collection c "
            + "WHERE c.deliveryGroup.groupBuy.id = :groupBuyId AND h.status IN :statuses")
    List<Object[]> sumByGroupBuy(@Param("groupBuyId") Long groupBuyId,
                                 @Param("statuses") Collection<showroomz.domain.order.type.ClaimChargeStatus> statuses);

    /**
     * {@link #sumByGroupBuy}의 건수를 청구 종류별로 — [종류, 건수](07b 「재발송비 · 교환 N · 반려 N · 번복 N」 · 58 계획 5-16).
     * 정산 행은 합계 건수만 들어 조회 때 센다.
     */
    @Query("SELECT h.type, COUNT(h) FROM OrderClaimCharge h JOIN h.collection c "
            + "WHERE c.deliveryGroup.groupBuy.id = :groupBuyId AND h.status IN :statuses GROUP BY h.type")
    List<Object[]> countByGroupBuyAndType(@Param("groupBuyId") Long groupBuyId,
                                          @Param("statuses") Collection<showroomz.domain.order.type.ClaimChargeStatus> statuses);

    /**
     * 미결제 고지 후보(12-03_1 수정요청 C) — 결제 기한이 지났는데 아직 결제 대기인 반려 · 사유 번복 재발송비의 회수 묶음. 고지할 건이
     * 실제로 남았는지(보류 중 · 회차 · 간격)는 서비스가 클레임을 읽어 가린다. 이의 처리로 멈춘 박스는 뺀다.
     */
    @Query("SELECT DISTINCT h.collection.id FROM OrderClaimCharge h "
            + "WHERE h.status = showroomz.domain.order.type.ClaimChargeStatus.PENDING AND h.type IN :types "
            + "AND h.dueAt IS NOT NULL AND h.dueAt < :now AND h.collection.disputePausedAt IS NULL ORDER BY h.collection.id ASC")
    List<Long> findOverdueCollectionIds(@Param("types") Collection<showroomz.domain.order.type.ClaimChargeType> types,
                                        @Param("now") java.time.LocalDateTime now,
                                        org.springframework.data.domain.Pageable pageable);

    /** 소비자 탈퇴 차단(1021 기-31) — 아직 내지 않은 재발송비 · 사유 번복 결제. */
    @org.springframework.data.jpa.repository.Query("SELECT COUNT(c) FROM OrderClaimCharge c WHERE c.collection.userId = :userId "
            + "AND c.status = showroomz.domain.order.type.ClaimChargeStatus.PENDING")
    long countPendingByUser(@org.springframework.data.repository.query.Param("userId") Long userId);
}
