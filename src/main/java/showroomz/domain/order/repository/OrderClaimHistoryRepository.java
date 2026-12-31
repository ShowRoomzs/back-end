package showroomz.domain.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.order.entity.OrderClaimHistory;

import java.util.List;

/** append-only — UPDATE·DELETE 메서드를 두지 않는다(35 설계서 1-9). */
public interface OrderClaimHistoryRepository extends JpaRepository<OrderClaimHistory, Long> {

    /**
     * 탈퇴 브랜드 운영자 판정(68 계획 · AH-8) — 판정이 브랜드 검수 경로로 적은 이력을 운영자 이름으로 바꾼다. 같은 박스 · 같은 시각 · 브랜드 행만
     * (판정 한 번에 같은 {@code now}를 넘긴다 · 일부 반려로 나뉜 건도 같은 박스다).
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderClaimHistory h SET h.actorType = showroomz.domain.order.type.FulfillmentActorType.ADMIN, h.actorId = :adminId "
            + "WHERE h.occurredAt = :now AND h.actorType = showroomz.domain.order.type.FulfillmentActorType.SELLER "
            + "AND h.claim.id IN (SELECT c.id FROM OrderClaim c WHERE c.collection.id = :collectionId)")
    int reattributeToAdmin(@Param("collectionId") Long collectionId, @Param("now") java.time.LocalDateTime now,
                           @Param("adminId") Long adminId);

    @Query("SELECT h FROM OrderClaimHistory h WHERE h.claim.id = :claimId ORDER BY h.occurredAt DESC, h.id DESC")
    List<OrderClaimHistory> findByClaimId(@Param("claimId") Long claimId);
}
