package showroomz.domain.settlement.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.SettlementStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SettlementRepository extends JpaRepository<Settlement, Long>, SettlementRepositoryCustom {

    @Query("SELECT s FROM Settlement s WHERE s.groupBuy.id = :groupBuyId")
    Optional<Settlement> findByGroupBuyId(@Param("groupBuyId") Long groupBuyId);

    /** 성과 목록 · KPI(48 파트너 설계서 7-2) — 공구 여럿의 정산을 한 번에. */
    @Query("SELECT s FROM Settlement s WHERE s.groupBuy.id IN :groupBuyIds")
    List<Settlement> findByGroupBuyIdIn(@Param("groupBuyIds") Collection<Long> groupBuyIds);

    /** 스레드 자동 안내의 대상 이름 — {@code [정산 id, 계약 제목, 정산번호]}. */
    @Query("SELECT s.id, c.title, s.settlementNumber FROM Settlement s JOIN s.contract c WHERE s.id IN :ids")
    List<Object[]> findContractTitlesByIds(@Param("ids") Collection<Long> ids);

    /** 상세 — 공구 · 계약 · 브랜드 · 인플루언서를 함께 올린다. */
    @Query("SELECT s FROM Settlement s "
            + "JOIN FETCH s.groupBuy g "
            + "JOIN FETCH s.contract c "
            + "JOIN FETCH s.market m "
            + "JOIN FETCH s.creator cr "
            + "WHERE s.id = :settlementId")
    Optional<Settlement> findDetailById(@Param("settlementId") Long settlementId);

    /** 여러 정산을 공구 · 계약 · 브랜드 · 인플루언서까지 한 번에(68 계획 · AI-24 처리할 일). */
    @Query("SELECT s FROM Settlement s JOIN FETCH s.groupBuy JOIN FETCH s.contract JOIN FETCH s.market JOIN FETCH s.creator "
            + "WHERE s.id IN :ids")
    java.util.List<Settlement> findAllDetailByIdIn(@Param("ids") java.util.Collection<Long> ids);

    /** 정산 · 수취자 행을 함께 바꾸는 쓰기(확정 · 지급 결과 · 재지급)의 행 잠금 — 조건부 UPDATE 앞의 선검사를 직렬화한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Settlement s WHERE s.id = :settlementId")
    Optional<Settlement> findForUpdate(@Param("settlementId") Long settlementId);

    /**
     * 모든 상태 전이는 조건부 UPDATE(44 어드민 설계서 3-1) — 0행이면 다른 요청이 먼저 상태를 바꿨다(409 SETTLEMENT_STATE_CHANGED).
     * 자동 확정 배치와 조정 요청이 겹쳐도 하나만 통과한다.
     *
     * <p>status 만 건드리고 version 은 올리지 않는다 — 딸린 필드는 같은 트랜잭션에서 엔티티 변경 감지로 쓰인다(공구와 같은 방식).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Settlement s SET s.status = :to WHERE s.id = :settlementId AND s.status IN :from")
    int transition(@Param("settlementId") Long settlementId,
                   @Param("from") Collection<SettlementStatus> from,
                   @Param("to") SettlementStatus to);

    /**
     * 조정 요청의 보류 전이(4-2 {@code holdForAdjustment}) — 상태에 더해 <b>확인 마감이 지나지 않았는지</b>를 UPDATE 조건으로 다시 본다.
     * 마감 직후 요청과 자동 확정이 겹쳐도 하나만 통과한다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Settlement s SET s.status = showroomz.domain.settlement.type.SettlementStatus.ADJUSTING "
            + "WHERE s.id = :settlementId "
            + "AND s.status = showroomz.domain.settlement.type.SettlementStatus.REVIEWING "
            + "AND s.reviewDueAt >= :now")
    int holdIfInReviewWindow(@Param("settlementId") Long settlementId, @Param("now") LocalDateTime now);

    // ------------------------------------------------------------------ 파트너 · 스튜디오 요약(KPI · 상태 칩 · GNB)

    @Query("SELECT s.status, COUNT(s) FROM Settlement s WHERE s.market.id = :marketId GROUP BY s.status")
    List<Object[]> countByStatusForMarket(@Param("marketId") Long marketId);

    @Query("SELECT s.status, COUNT(s) FROM Settlement s WHERE s.creator.id = :creatorId GROUP BY s.status")
    List<Object[]> countByStatusForCreator(@Param("creatorId") Long creatorId);

    /** 파트너 상태 칩 — [정산 상태, 브랜드 몫 지급 상태(없으면 null), 건수]. 화면 상태는 내 몫 결과로 센다(수정요청 Y-14 · SettlementPartyViews#viewerStatus). */
    @Query("SELECT s.status, p.status, COUNT(s) FROM Settlement s LEFT JOIN SettlementPayout p ON p.settlementId = s.id "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "WHERE s.market.id = :marketId GROUP BY s.status, p.status")
    List<Object[]> countPartyStatusForMarket(@Param("marketId") Long marketId);

    /** 스튜디오 상태 칩 — [정산 상태, 인플루언서 몫 지급 상태(없으면 null), 건수](수정요청 Z-8 ③). */
    @Query("SELECT s.status, p.status, COUNT(s) FROM Settlement s LEFT JOIN SettlementPayout p ON p.settlementId = s.id "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "WHERE s.creator.id = :creatorId GROUP BY s.status, p.status")
    List<Object[]> countPartyStatusForCreator(@Param("creatorId") Long creatorId);

    /** 요청 가능 창이 열린 정산 확인 중 — [건수, 가장 임박한 마감]. GNB 「정산 관리」 배지(공통 결정 #19). */
    @Query("SELECT COUNT(s), MIN(s.reviewDueAt) FROM Settlement s WHERE s.market.id = :marketId "
            + "AND s.status = showroomz.domain.settlement.type.SettlementStatus.REVIEWING AND s.reviewDueAt >= :now")
    List<Object[]> reviewWindowForMarket(@Param("marketId") Long marketId, @Param("now") LocalDateTime now);

    @Query("SELECT COUNT(s), MIN(s.reviewDueAt) FROM Settlement s WHERE s.creator.id = :creatorId "
            + "AND s.status = showroomz.domain.settlement.type.SettlementStatus.REVIEWING AND s.reviewDueAt >= :now")
    List<Object[]> reviewWindowForCreator(@Param("creatorId") Long creatorId, @Param("now") LocalDateTime now);

    /** 「지급 예정」 KPI 의 차감 표시 — 브랜드 행이 예정인 정산 중 차감이 반영된 것이 있는가. */
    @Query("SELECT COUNT(s) > 0 FROM Settlement s, SettlementPayout p WHERE p.settlementId = s.id "
            + "AND s.market.id = :marketId AND s.brandClawbackAmount > 0 "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED")
    boolean existsScheduledWithBrandClawback(@Param("marketId") Long marketId);

    // ------------------------------------------------------------------ 배치(3절)

    /** 자동 확정 대상(3-2) — 확인 마감이 지난 정산 확인 중. */
    @Query("SELECT s.id FROM Settlement s "
            + "WHERE s.status = showroomz.domain.settlement.type.SettlementStatus.REVIEWING AND s.reviewDueAt < :now "
            + "ORDER BY s.reviewDueAt ASC, s.id ASC")
    List<Long> findIdsToAutoConfirm(@Param("now") LocalDateTime now, Pageable pageable);

    /**
     * 생성 대상(2-1) — 종료(ENDED)됐고 정산이 없으며 결제된 하위주문이 하나라도 있는 공구. 판매 0건 공구는 정산을 만들지 않으므로
     * (공통 결정 #16) 처음부터 고르지 않는다 — 영구 미생성 공구가 쌓여 회차 상한을 잡아먹지 않게.
     */
    @Query("SELECT g.id FROM GroupBuy g "
            + "WHERE g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.ENDED "
            + "AND NOT EXISTS (SELECT s.id FROM Settlement s WHERE s.groupBuy = g) "
            + "AND EXISTS (SELECT d.id FROM OrderDeliveryGroup d WHERE d.groupBuy = g AND d.order.paidAt IS NOT NULL) "
            + "ORDER BY g.endedAt ASC, g.id ASC")
    List<Long> findGroupBuyIdsToGenerate(Pageable pageable);

    // ------------------------------------------------------------------ 어드민 07a(7-3)

    /** 상태별 건수 — [status, count]. 탭 숫자 · GNB 배지. */
    @Query("SELECT s.status, COUNT(s) FROM Settlement s GROUP BY s.status")
    List<Object[]> countAllByStatus();

    // ------------------------------------------------------------------ 증빙 자료(5-5 · 스튜디오 4-3)

    /** 인플루언서 몫 지급 완료가 기간에 속한 비사업자 정산 — [정산, 지급 시각]. 원천세 신고 자료. */
    @Query("SELECT s, p.paidAt FROM Settlement s, SettlementPayout p WHERE p.settlementId = s.id "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.PAID "
            + "AND s.creatorBusinessType = showroomz.domain.member.creator.type.CreatorBusinessType.INDIVIDUAL "
            + "AND p.paidAt >= :from AND p.paidAt < :to ORDER BY p.paidAt ASC, s.id ASC")
    List<Object[]> findWithholdingTargets(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /**
     * 한 브랜드의 원천세 신고 대상(68 계획 3-3 · AI-32) — 인플루언서 몫 지급이 끝난 비사업자 정산 가운데 원천징수액이 있는 것 · [정산, 지급 시각].
     * 달은 인플루언서에게 <b>실제로 지급된 날</b>이다.
     */
    @Query("SELECT s, p.paidAt FROM Settlement s JOIN FETCH s.creator JOIN FETCH s.contract, SettlementPayout p "
            + "WHERE p.settlementId = s.id AND s.market.id = :marketId "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.PAID "
            + "AND s.withholdingAmount > 0 "
            + "AND p.paidAt >= :from AND p.paidAt < :to ORDER BY p.paidAt ASC, s.id ASC")
    List<Object[]> findWithholdingTargetsForMarket(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                                   @Param("to") LocalDateTime to);

    /** 내 몫 지급 완료가 기간에 속한 정산 — [정산, 지급 시각]. 스튜디오 연간 지급 내역. */
    @Query("SELECT s, p.paidAt FROM Settlement s, SettlementPayout p WHERE p.settlementId = s.id "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.PAID "
            + "AND s.creator.id = :creatorId AND p.paidAt >= :from AND p.paidAt < :to ORDER BY p.paidAt ASC, s.id ASC")
    List<Object[]> findCreatorPaidBetween(@Param("creatorId") Long creatorId, @Param("from") LocalDateTime from,
                                          @Param("to") LocalDateTime to);

    // ------------------------------------------------------------------ 정산 리더(8-5)

    @Query("SELECT COUNT(s) > 0 FROM Settlement s WHERE s.creator.id = :creatorId "
            + "AND s.status <> showroomz.domain.settlement.type.SettlementStatus.PAID")
    boolean existsUnpaidForCreator(@Param("creatorId") Long creatorId);

    @Query("SELECT COUNT(s) > 0 FROM Settlement s WHERE s.market.id = :marketId "
            + "AND s.status <> showroomz.domain.settlement.type.SettlementStatus.PAID")
    boolean existsUnpaidForMarket(@Param("marketId") Long marketId);

    /** 마켓의 이 상태 정산 id — 탈퇴 조건 내역의 조정 협의 행(51 설계서 4-4 · 이슈 스레드 링크). */
    @Query("SELECT s.id FROM Settlement s WHERE s.market.id = :marketId AND s.status = :status ORDER BY s.id ASC")
    List<Long> findIdsByMarketAndStatus(@Param("marketId") Long marketId,
                                        @Param("status") showroomz.domain.settlement.type.SettlementStatus status);

    /**
     * 지급 완료 전 정산 건수(정산 상태 기준). 브랜드 탈퇴 조건 ④는 브랜드 몫 기준({@code SettlementPayoutRepository#countBrandOpenForMarket})으로
     * 바뀌었다(51 설계서 1-5 · D-1).
     */
    @Query("SELECT COUNT(s) FROM Settlement s WHERE s.market.id = :marketId "
            + "AND s.status <> showroomz.domain.settlement.type.SettlementStatus.PAID")
    long countUnpaidForMarket(@Param("marketId") Long marketId);

    /**
     * 사업자 구분 변경 「승인하면」 카드(16 설계서 3-5 · 구현 계획서 2-2 #21) — 기존 구분으로 끝나는 정산: 그 인플루언서 · 지금 구분으로
     * <b>이미 확정된</b> 정산 · 인플루언서 몫을 아직 지급하지 않음(지급 실패 포함 — 기존 구분으로 다시 나간다). 확정 전 정산은 확정일에 승인된 값으로 바뀐다
     * (개편정리 12-10 2-3 · 소급 없음).
     */
    @Query("SELECT s FROM Settlement s WHERE s.creator.id = :creatorId AND s.creatorBusinessType = :businessType "
            + "AND s.confirmedAt IS NOT NULL "
            + "AND s.status <> showroomz.domain.settlement.type.SettlementStatus.PAID "
            + "AND NOT EXISTS (SELECT 1 FROM SettlementPayout p WHERE p.settlementId = s.id "
            + "    AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "    AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.PAID, showroomz.domain.settlement.type.PayoutStatus.NOT_APPLICABLE)) ORDER BY s.settlementNumber ASC")
    List<Settlement> findRetainedForBusinessTypeChange(@Param("creatorId") Long creatorId,
                                                       @Param("businessType") showroomz.domain.member.creator.type.CreatorBusinessType businessType);

    /** 재계산(1021 설계서 6-3) — 원래 리워드는 갱신 불가 열이라 여기서만 바꾼다. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Settlement s SET s.originalRewardAmount = :amount WHERE s.id = :settlementId")
    int updateOriginalReward(@Param("settlementId") Long settlementId, @Param("amount") long amount);
}
