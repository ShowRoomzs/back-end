package showroomz.domain.groupbuy.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.type.GroupBuyStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface GroupBuyRepository extends JpaRepository<GroupBuy, Long>, GroupBuyRepositoryCustom {

    /** 스레드 자동 안내의 대상 이름 — {@code [공구 id, 계약 제목, 공구번호]}. */
    @Query("SELECT g.id, c.title, g.groupBuyNumber FROM GroupBuy g JOIN g.contract c WHERE g.id IN :ids")
    List<Object[]> findContractTitlesByIds(@Param("ids") Collection<Long> ids);

    /** 상세 — 계약·상대·브랜드를 함께 올린다. 계약 조건은 복사하지 않고 조회 시 조인한다(설계서 0-3). */
    @Query("SELECT g FROM GroupBuy g "
            + "JOIN FETCH g.contract c "
            + "JOIN FETCH g.market m "
            + "JOIN FETCH g.creator cr "
            + "WHERE g.id = :groupBuyId")
    Optional<GroupBuy> findDetailById(@Param("groupBuyId") Long groupBuyId);

    /**
     * 게이트 판정·실행 API의 행 잠금(설계서 3-2). 브랜드 확인과 운영자 승인이 동시에 들어오면 둘 다
     * 「상대가 아직」으로 읽고 아무도 전이하지 않을 수 있다 — 게이트 두 개를 잇는 판정은 조건부 UPDATE
     * 한 줄로 표현할 수 없어 행을 잠근다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GroupBuy g WHERE g.id = :groupBuyId")
    Optional<GroupBuy> findForUpdate(@Param("groupBuyId") Long groupBuyId);

    Optional<GroupBuy> findByContractId(Long contractId);

    /** 어드민 주문 조회 — 하위주문의 공구명 · 인플루언서를 한 번에(46 수정계획 4-1 · 4-8). */
    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract c JOIN FETCH g.creator cr WHERE g.id IN :ids")
    List<GroupBuy> findAllWithContractAndCreator(@Param("ids") Collection<Long> ids);

    // ── 스튜디오(31 설계) — 모든 조회가 creator_id를 조건에 넣는다(0-4) ────────────────

    /** 스튜디오 상세 — 내 공구만. 계약·브랜드·인플루언서를 함께 올린다. */
    @Query("SELECT g FROM GroupBuy g "
            + "JOIN FETCH g.contract c "
            + "JOIN FETCH g.market m "
            + "JOIN FETCH g.creator cr "
            + "WHERE g.id = :groupBuyId AND cr.id = :creatorId")
    Optional<GroupBuy> findDetailByIdAndCreatorId(@Param("groupBuyId") Long groupBuyId,
                                                  @Param("creatorId") Long creatorId);

    /** 스튜디오 실행 API의 행 잠금 — 내 공구만. 게시물 쓰기의 잠금 순서는 이 행 → {@code group_buy_post}다(31 설계 2-7). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GroupBuy g WHERE g.id = :groupBuyId AND g.creator.id = :creatorId")
    Optional<GroupBuy> findForUpdateByIdAndCreatorId(@Param("groupBuyId") Long groupBuyId,
                                                     @Param("creatorId") Long creatorId);

    @Query("SELECT g.status, COUNT(g) FROM GroupBuy g WHERE g.creator.id = :creatorId GROUP BY g.status")
    List<Object[]> countByStatusForCreator(@Param("creatorId") Long creatorId);

    /**
     * 모든 전이는 조건부 UPDATE(설계서 3-4). 0행이면 다른 요청이 먼저 상태를 바꿨다 —
     * 스케줄러의 종료와 연장 수락, 오픈과 중단 승인 같은 경합에서 하나만 통과한다.
     *
     * <p>status 컬럼만 건드리고 version은 올리지 않는다 — 전이에 딸린 나머지 필드는 같은 트랜잭션에서
     * 엔티티 변경 감지로 쓰이고, 그때 낙관적 락이 정상 동작해야 한다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE GroupBuy g SET g.status = :to WHERE g.id = :groupBuyId AND g.status IN :from")
    int transition(@Param("groupBuyId") Long groupBuyId,
                   @Param("from") Collection<GroupBuyStatus> from,
                   @Param("to") GroupBuyStatus to);

    /**
     * 기간 종료 전이 — 상태에 더해 <b>종료 시각이 지났는지를 UPDATE 조건으로 다시 본다</b>(31 설계 5-1).
     * 스케줄러가 대상을 고른 뒤 인플루언서가 연장을 수락했으면 {@code end_at}이 미래로 옮겨 0행이 된다 —
     * 23:54:59 수락과 23:55:00 종료가 겹쳐도 하나만 통과한다.
     *
     * <p>{@code now}는 <b>초 단위로 자른 시각</b>이고 비교는 {@code <}다 — 종료 23:59:59면 그 초(…59.999)까지 판매하고
     * 00:00:00에 끝난다(수정요청 K-2 · K-4). {@link showroomz.domain.groupbuy.entity.GroupBuy#isOngoing}과 같은 규칙.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE GroupBuy g SET g.status = :to "
            + "WHERE g.id = :groupBuyId AND g.status IN :from AND g.endAt < :now")
    int transitionIfDue(@Param("groupBuyId") Long groupBuyId,
                        @Param("from") Collection<GroupBuyStatus> from,
                        @Param("to") GroupBuyStatus to,
                        @Param("now") LocalDateTime now);

    /**
     * 연장 수락의 종료일 변경(30 설계 3-4 · 31 설계 5-1). {@code end_at > now}가 수락 기한 = 현재 종료 시각을
     * 서버에서 보장하고, {@code end_at = beforeEndAt}이 요청 시점 이후 종료일이 바뀌지 않았음을 보장한다.
     * 0행이면 호출자가 예외로 트랜잭션 전체(요청 행의 ACCEPTED 포함)를 되돌린다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE GroupBuy g SET g.endAt = :afterEndAt "
            + "WHERE g.id = :groupBuyId AND g.creator.id = :creatorId "
            + "AND g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS "
            + "AND g.endAt = :beforeEndAt AND g.endAt > :now")
    int extendEndAt(@Param("groupBuyId") Long groupBuyId,
                    @Param("creatorId") Long creatorId,
                    @Param("beforeEndAt") LocalDateTime beforeEndAt,
                    @Param("afterEndAt") LocalDateTime afterEndAt,
                    @Param("now") LocalDateTime now);

    /** 파트너 목록(설계서 4-2). 검색은 공구명(계약) · 인플루언서 표시명 · 공구번호. */
    @Query(value = "SELECT g FROM GroupBuy g "
            + "JOIN FETCH g.contract c "
            + "JOIN FETCH g.creator cr "
            + "WHERE g.market.id = :marketId AND g.status IN :statuses "
            + "AND (:pattern IS NULL OR c.title LIKE :pattern OR cr.showroomName LIKE :pattern "
            + "     OR g.groupBuyNumber LIKE :pattern)",
            countQuery = "SELECT COUNT(g) FROM GroupBuy g "
                    + "JOIN g.contract c "
                    + "JOIN g.creator cr "
                    + "WHERE g.market.id = :marketId AND g.status IN :statuses "
                    + "AND (:pattern IS NULL OR c.title LIKE :pattern OR cr.showroomName LIKE :pattern "
                    + "     OR g.groupBuyNumber LIKE :pattern)")
    Page<GroupBuy> searchForSeller(@Param("marketId") Long marketId,
                                   @Param("statuses") Collection<GroupBuyStatus> statuses,
                                   @Param("pattern") String pattern,
                                   Pageable pageable);

    /** 파트너 목록과 <b>같은 조건·같은 정렬</b>의 id 전체 — 상세의 이웃(이전·다음)을 목록과 어긋나지 않게 고른다. */
    @Query("SELECT g.id FROM GroupBuy g "
            + "JOIN g.contract c "
            + "JOIN g.creator cr "
            + "WHERE g.market.id = :marketId AND g.status IN :statuses "
            + "AND (:pattern IS NULL OR c.title LIKE :pattern OR cr.showroomName LIKE :pattern "
            + "     OR g.groupBuyNumber LIKE :pattern)")
    List<Long> findOrderedIdsForSeller(@Param("marketId") Long marketId,
                                       @Param("statuses") Collection<GroupBuyStatus> statuses,
                                       @Param("pattern") String pattern,
                                       Sort sort);

    /** 당사자 · 계약까지 한 번에 — 어드민 「처리할 일」(68 계획 · AG-27). */
    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market JOIN FETCH g.creator WHERE g.id IN :ids")
    List<GroupBuy> findAllWithPartiesByIdIn(@Param("ids") Collection<Long> ids);

    /** 어드민 탭 카운트 — 가시성 필터가 없다(32 설계 2-1). GNB 폴링용이라 GROUP BY 1회다(3-3). */
    @Query("SELECT g.status, COUNT(g) FROM GroupBuy g GROUP BY g.status")
    List<Object[]> countAllByStatus();

    /** 탭 카운트 — 탭 묶음은 서버가 소유하므로 상태별로 받아 서비스가 묶는다(설계서 1-3). */
    @Query("SELECT g.status, COUNT(g) FROM GroupBuy g WHERE g.market.id = :marketId GROUP BY g.status")
    List<Object[]> countByStatus(@Param("marketId") Long marketId);

    /** 판매 중(진행중 · 중단 예정) 공구 수를 인플루언서별로 — [creatorId, count]. 어드민 브랜드 상세 연결 인플루언서 행(52 설계서 2-4). */
    @Query("SELECT g.creator.id, COUNT(g) FROM GroupBuy g WHERE g.market.id = :marketId "
            + "AND g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, "
            + "    showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED) GROUP BY g.creator.id")
    List<Object[]> countSellingByCreatorForMarket(@Param("marketId") Long marketId);

    /** GNB 배지 ① — 최소 물량 확인 대기(B1 「내 차례인 줄만 경고 톤」). */
    @Query("SELECT COUNT(g) FROM GroupBuy g WHERE g.market.id = :marketId "
            + "AND g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.PREPARING "
            + "AND g.stockConfirmedAt IS NULL")
    long countStockConfirmationPending(@Param("marketId") Long marketId);

    /** GNB 배지 ③ — 종료됐는데 내 측(SELLER) 이행 확인이 없다(B5). */
    @Query("SELECT COUNT(g) FROM GroupBuy g WHERE g.market.id = :marketId "
            + "AND g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.ENDED "
            + "AND NOT EXISTS (SELECT 1 FROM GroupBuyFulfillmentCheck f WHERE f.groupBuy = g "
            + "    AND f.checkerSide = showroomz.domain.groupbuy.type.FulfillmentSide.SELLER)")
    long countFulfillmentCheckPending(@Param("marketId") Long marketId);

    // ── 스케줄러(설계서 3-3) ─────────────────────────────────────────────────

    @Query("SELECT g.id FROM GroupBuy g "
            + "WHERE g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.READY AND g.startAt <= :now "
            + "ORDER BY g.startAt ASC, g.id ASC")
    List<Long> findIdsToOpen(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("SELECT g.id FROM GroupBuy g "
            + "WHERE g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, "
            + "                   showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED) "
            + "AND g.endAt < :now "
            + "ORDER BY g.endAt ASC, g.id ASC")
    List<Long> findIdsToEnd(@Param("now") LocalDateTime now, Pageable pageable);

    /**
     * 마감 게시물 내리기 대상(공구 게시물 설계 4-2) — 종결된 지 {@code CLOSED_POST_RETENTION}이 지났는데 게시물이 아직
     * 소비자에게 노출 중이다. {@code threshold = now − 보존 기간}.
     */
    @Query("SELECT g.id FROM GroupBuyPost gp JOIN gp.groupBuy g JOIN gp.post p "
            + "WHERE g.status IN :terminalStatuses "
            + "AND g.endedAt <= :threshold "
            + "AND p.status = showroomz.domain.post.type.PostStatus.PUBLISHED "
            + "ORDER BY g.endedAt ASC, g.id ASC")
    List<Long> findIdsToRetirePost(@Param("terminalStatuses") Collection<GroupBuyStatus> terminalStatuses,
                                   @Param("threshold") LocalDateTime threshold,
                                   Pageable pageable);

    /**
     * 마감 게시물 백필 대상(공구 게시물 설계 4-1 「기존 데이터」) — 보존 기간 안에 종결됐고 게시물이 있는 공구.
     * 노출 여부는 투영식이 다시 판정하므로 여기서는 기간만 거른다.
     */
    @Query("SELECT g.id FROM GroupBuyPost gp JOIN gp.groupBuy g "
            + "WHERE g.status IN :terminalStatuses AND g.endedAt > :threshold "
            + "ORDER BY g.endedAt ASC, g.id ASC")
    List<Long> findIdsWithPostEndedAfter(@Param("terminalStatuses") Collection<GroupBuyStatus> terminalStatuses,
                                         @Param("threshold") LocalDateTime threshold);

    /** 자동 이행 대상 — 기한이 지났는데 어느 한 측이라도 확인이 없다. */
    @Query("SELECT g.id FROM GroupBuy g "
            + "WHERE g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.ENDED "
            + "AND g.fulfillmentDueAt IS NOT NULL AND g.fulfillmentDueAt <= :now "
            + "AND (SELECT COUNT(f) FROM GroupBuyFulfillmentCheck f WHERE f.groupBuy = g) < 2 "
            + "ORDER BY g.fulfillmentDueAt ASC, g.id ASC")
    List<Long> findIdsToAutoConfirmFulfillment(@Param("now") LocalDateTime now, Pageable pageable);

    /**
     * 이 상품을 담은 <b>지금 판매 중인</b> 공구 — C7에 {@code groupBuyId} 없이 들어왔을 때 가격을 정할 공구 후보
     * (가격 계획서 4절). 판매 상태 ∧ 종료 시각의 그 초까지 — {@link GroupBuy#isOngoing}과 같은 식이라 {@code now}는 초 단위로 잘라 넘긴다.
     */
    @Query("SELECT DISTINCT g FROM GroupBuy g JOIN g.contract c JOIN c.items ci "
            + "WHERE ci.product.productId = :productId AND g.status IN :sellingStatuses AND g.endAt >= :now")
    List<GroupBuy> findSellingByProductId(@Param("productId") Long productId,
                                          @Param("sellingStatuses") Collection<GroupBuyStatus> sellingStatuses,
                                          @Param("now") LocalDateTime now);

    // ── 상품 groupBuyStatus 동기화(설계서 1-11) ─────────────────────────────────

    /** 주어진 상품을 담은 <b>활성</b> 공구의 (상품 id, 공구 상태) 쌍. 종결 3종은 상품을 붙들지 않는다. */
    @Query("SELECT ci.product.productId, g.status FROM GroupBuy g "
            + "JOIN g.contract c JOIN c.items ci "
            + "WHERE ci.product.productId IN :productIds AND g.status IN :activeStatuses")
    List<Object[]> findActiveStatusesByProductIds(@Param("productIds") Collection<Long> productIds,
                                                 @Param("activeStatuses") Collection<GroupBuyStatus> activeStatuses);

    /** 연결·소통 목록의 공구 3자 스레드 표시명(30-1 1-5) — 공구명은 계약명이다. */
    @Query("SELECT g.id, c.title FROM GroupBuy g JOIN g.contract c WHERE g.id IN :groupBuyIds")
    List<Object[]> findTitlesByIdIn(@Param("groupBuyIds") Collection<Long> groupBuyIds);

    /** 공구 id → 공구명. 빈 목록이면 조회하지 않는다. */
    default Map<Long, String> findTitleMapByIds(Collection<Long> groupBuyIds) {
        Map<Long, String> titles = new HashMap<>();
        if (groupBuyIds == null || groupBuyIds.isEmpty()) {
            return titles;
        }
        for (Object[] row : findTitlesByIdIn(groupBuyIds)) {
            titles.put((Long) row[0], (String) row[1]);
        }
        return titles;
    }

    /** 첫 공구 가이드(1017 설계서 4-1) — 한 번이라도 오픈된 공구가 있는가. */
    boolean existsByMarket_IdAndOpenedAtIsNotNull(Long marketId);

    /** 홈 — 마켓의 공구를 상태별로(진행 중 실시간 · 오픈 예정 · 달력). 계약을 함께 읽는다. */
    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.creator WHERE g.market.id = :marketId "
            + "AND g.status IN :statuses ORDER BY g.startAt ASC, g.id ASC")
    List<GroupBuy> findByMarketAndStatuses(@Param("marketId") Long marketId,
                                           @Param("statuses") Collection<GroupBuyStatus> statuses);

    /** 홈 달력 — 기간이 [from, to) 와 겹치는 마켓의 공구. */
    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract WHERE g.market.id = :marketId "
            + "AND g.startAt < :to AND g.endAt >= :from ORDER BY g.startAt ASC, g.id ASC")
    List<GroupBuy> findOverlappingForMarket(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                            @Param("to") LocalDateTime to);

    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market WHERE g.creator.id = :creatorId "
            + "AND g.status IN :statuses ORDER BY g.startAt ASC, g.id ASC")
    List<GroupBuy> findByCreatorAndStatuses(@Param("creatorId") Long creatorId,
                                            @Param("statuses") Collection<GroupBuyStatus> statuses);

    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract WHERE g.creator.id = :creatorId "
            + "AND g.startAt < :to AND g.endAt >= :from ORDER BY g.startAt ASC, g.id ASC")
    List<GroupBuy> findOverlappingForCreator(@Param("creatorId") Long creatorId, @Param("from") LocalDateTime from,
                                             @Param("to") LocalDateTime to);

    /** 채널 정보의 「진행 중」 공구(68 계획 AJ-55) — 회원 하나의 공구. 둘 중 하나는 null 이다. */
    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market JOIN FETCH g.creator WHERE g.status IN :statuses "
            + "AND (:marketId IS NULL OR g.market.id = :marketId) AND (:creatorId IS NULL OR g.creator.id = :creatorId) "
            + "ORDER BY g.id ASC")
    List<GroupBuy> findOfMemberByStatuses(@Param("marketId") Long marketId, @Param("creatorId") Long creatorId,
                                          @Param("statuses") Collection<GroupBuyStatus> statuses);

    @Query("SELECT DISTINCT g.market.id FROM GroupBuy g WHERE g.status IN :statuses")
    List<Long> findMarketIdsByStatuses(@Param("statuses") Collection<GroupBuyStatus> statuses);

    @Query("SELECT DISTINCT g.creator.id FROM GroupBuy g WHERE g.status IN :statuses")
    List<Long> findCreatorIdsByStatuses(@Param("statuses") Collection<GroupBuyStatus> statuses);

    /**
     * 대화 헤더 [공구 보기](개편정리 2026-12-09 2-3) — 이 브랜드와의 진행 중 공구 id · 최근 순. 진행 중 = 오픈 준비(준비중 · 준비완료) ~ 주문 처리 중
     * (진행중 · 중단 예정 · 그리고 종료 · 중단됐지만 아직 정산이 생기지 않은 공구 — 구매확정 · 클레임이 남아 있다).
     */
    @org.springframework.data.jpa.repository.Query("SELECT g.id FROM GroupBuy g WHERE g.creator.id = :creatorId AND g.market.id = :marketId "
            + "AND (g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.PREPARING, showroomz.domain.groupbuy.type.GroupBuyStatus.READY, "
            + "    showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED) "
            + "  OR (g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.ENDED, showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENDED) "
            + "      AND NOT EXISTS (SELECT 1 FROM Settlement s WHERE s.groupBuy.id = g.id))) "
            + "ORDER BY g.id DESC")
    List<Long> findActiveIdsForPair(@org.springframework.data.repository.query.Param("creatorId") Long creatorId,
                                    @org.springframework.data.repository.query.Param("marketId") Long marketId);
}
