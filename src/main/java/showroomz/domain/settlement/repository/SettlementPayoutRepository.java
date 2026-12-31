package showroomz.domain.settlement.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 3자 분배 행. 상태 · 계좌 · 결과의 쓰기는 <b>전부 조건부 UPDATE</b>다(44 어드민 설계서 3-3 · 7-5) — 0행이면 다른 요청이 먼저
 * 바꿨다. UPDATE 뒤에는 영속성 컨텍스트를 비운다 — 같은 트랜잭션에서 다시 읽는 행이 낡은 값이면 상태 파생이 틀린다.
 */
public interface SettlementPayoutRepository extends JpaRepository<SettlementPayout, Long> {

    /** 정산의 수취자 행 — 생성 순서(BRAND · CREATOR · PLATFORM). */
    @Query("SELECT p FROM SettlementPayout p WHERE p.settlementId = :settlementId ORDER BY p.id ASC")
    List<SettlementPayout> findBySettlementId(@Param("settlementId") Long settlementId);

    @Query("SELECT p FROM SettlementPayout p WHERE p.settlementId IN :settlementIds ORDER BY p.id ASC")
    List<SettlementPayout> findBySettlementIdIn(@Param("settlementIds") Collection<Long> settlementIds);

    Optional<SettlementPayout> findBySettlementIdAndPayee(Long settlementId, SettlementPayee payee);

    /** 상태만 — 확정(WAITING · HELD → …) · 조정 보류(WAITING → HELD) · 증빙 확인(BLOCKED → SCHEDULED). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = :to, p.dueDate = :dueDate "
            + "WHERE p.id = :payoutId AND p.status IN :from")
    int updateStatusWhere(@Param("payoutId") Long payoutId,
                          @Param("from") Collection<PayoutStatus> from,
                          @Param("to") PayoutStatus to,
                          @Param("dueDate") LocalDate dueDate);

    /** 정산의 전 수취자 행을 한 번에 — 조정 협의 보류(전 수취자 WAITING → HELD · 4-2). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = :to WHERE p.settlementId = :settlementId AND p.status IN :from")
    int updateAllStatusWhere(@Param("settlementId") Long settlementId,
                             @Param("from") Collection<PayoutStatus> from,
                             @Param("to") PayoutStatus to);

    // ------------------------------------------------------------------ 요약(파트너 · 스튜디오 KPI)

    /**
     * 마켓의 수취자 행 집계 — [상태, 건수, 금액 합, 가장 이른 예정일]. 파트너는 브랜드 행만 본다. 브랜드 행 금액에는 원천징수액이 실려 있으므로
     * (AI-31) 요약 금액은 그것을 뺀 브랜드 몫이다.
     */
    @Query("SELECT p.status, COUNT(p), COALESCE(SUM(CASE WHEN p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "THEN p.amount - s.withholdingAmount ELSE p.amount END), 0), MIN(p.dueDate) "
            + "FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND s.market.id = :marketId AND p.payee = :payee GROUP BY p.status")
    List<Object[]> aggregateForMarket(@Param("marketId") Long marketId, @Param("payee") SettlementPayee payee);

    /** 마켓의 수취자 행 집계 — 실제로 보내는 돈(브랜드 행이면 원천징수액 포함 · AI-31). 어드민 회원 상세의 정산 카드. */
    @Query("SELECT p.status, COUNT(p), COALESCE(SUM(p.amount), 0), MIN(p.dueDate) "
            + "FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND s.market.id = :marketId AND p.payee = :payee GROUP BY p.status")
    List<Object[]> aggregateDepositsForMarket(@Param("marketId") Long marketId, @Param("payee") SettlementPayee payee);

    /**
     * 브랜드 몫이 끝나지 않은 정산 건수 — 탈퇴 조건 ④(51 설계서 1-5 · D-1). 정산마다 브랜드 행은 1개라 행 수 = 정산 수다. 정산 상태로 세면
     * 브랜드 몫은 이미 지급됐는데 인플루언서 몫 보류 · 지급 실패로 탈퇴가 막힌다.
     */
    @Query("SELECT COUNT(p) FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id AND s.market.id = :marketId "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "AND p.status NOT IN (showroomz.domain.settlement.type.PayoutStatus.PAID, "
            + "showroomz.domain.settlement.type.PayoutStatus.NOT_APPLICABLE)")
    long countBrandOpenForMarket(@Param("marketId") Long marketId);

    /**
     * 위 건수의 내역 — [정산 상태, 브랜드 행 상태, 보류 사유, 건수, 가장 이른 지급 예정일, 가장 이른 확인 기한]. 같은 WHERE 라 내역 합계가 판정과
     * 어긋나지 않는다(51 설계서 4-4).
     */
    @Query("SELECT s.status, p.status, p.failCode, COUNT(p), MIN(p.dueDate), MIN(s.reviewDueAt) "
            + "FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id AND s.market.id = :marketId "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "AND p.status NOT IN (showroomz.domain.settlement.type.PayoutStatus.PAID, "
            + "showroomz.domain.settlement.type.PayoutStatus.NOT_APPLICABLE) "
            + "GROUP BY s.status, p.status, p.failCode")
    List<Object[]> countBrandOpenByStatus(@Param("marketId") Long marketId);

    /** 인플루언서의 수취자 행 집계 — 스튜디오는 내 행(CREATOR)만 본다. */
    @Query("SELECT p.status, COUNT(p), COALESCE(SUM(p.amount), 0), MIN(p.dueDate) "
            + "FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND s.creator.id = :creatorId AND p.payee = :payee GROUP BY p.status")
    List<Object[]> aggregateForCreator(@Param("creatorId") Long creatorId, @Param("payee") SettlementPayee payee);

    // ------------------------------------------------------------------ 지급(3-3)

    /** 지급 배치 대상 — 예정일이 된 지급 예정 행이 있는 정산. */
    @Query("SELECT DISTINCT p.settlementId FROM SettlementPayout p "
            + "WHERE p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED AND p.dueDate <= :today "
            + "ORDER BY p.settlementId ASC")
    List<Long> findSettlementIdsDue(@Param("today") LocalDate today, org.springframework.data.domain.Pageable pageable);

    /** 보류 재판정 대상(5-4) — 인플루언서 행 BLOCKED. */
    @Query("SELECT p FROM SettlementPayout p WHERE p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED ORDER BY p.id ASC")
    List<SettlementPayout> findBlockedCreatorPayouts(org.springframework.data.domain.Pageable pageable);

    /**
     * 확정 — 브랜드 계좌 고정(「이미 확정된 정산 회차는 기존 계좌로 지급」 · 기본정보 §16-4). 지시 전(SCHEDULED)이고 아직
     * 스냅샷이 없을 때만 — 지시({@link #markRequested})는 이 값을 그대로 쓴다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.bankName = :bankName, p.accountNumberEnc = :accountNumberEnc, "
            + "p.accountHolder = :accountHolder "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED "
            + "AND p.accountNumberEnc IS NULL")
    int pinAccount(@Param("payoutId") Long payoutId, @Param("bankName") String bankName,
                   @Param("accountNumberEnc") String accountNumberEnc, @Param("accountHolder") String accountHolder);

    /** 지시 — 계좌 스냅샷(브랜드는 확정 때 고정한 값 · 그 밖은 지시 시점 · 0-5)과 함께 SCHEDULED → REQUESTED. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED, "
            + "p.bankName = :bankName, p.accountNumberEnc = :accountNumberEnc, p.accountHolder = :accountHolder, "
            + "p.requestedAt = :requestedAt "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED")
    int markRequested(@Param("payoutId") Long payoutId, @Param("bankName") String bankName,
                      @Param("accountNumberEnc") String accountNumberEnc, @Param("accountHolder") String accountHolder,
                      @Param("requestedAt") LocalDateTime requestedAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.PAID, "
            + "p.pgReference = :pgReference, p.paidAt = :paidAt, p.failCode = NULL, p.failReason = NULL "
            + "WHERE p.id = :payoutId AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "    showroomz.domain.settlement.type.PayoutStatus.REQUESTED)")
    int markPaid(@Param("payoutId") Long payoutId, @Param("pgReference") String pgReference,
                 @Param("paidAt") LocalDateTime paidAt);

    /** [지급 완료 처리](68 계획 · AI-4) — 실패 행만. PG 관리자 화면 · 담당자를 통해 보낸 날 · 참조번호를 운영자가 적는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.PAID, "
            + "p.pgReference = :pgReference, p.paidAt = :paidAt, p.failCode = NULL, p.failReason = NULL "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED")
    int markPaidManually(@Param("payoutId") Long payoutId, @Param("pgReference") String pgReference,
                         @Param("paidAt") LocalDateTime paidAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED, "
            + "p.pgReference = COALESCE(:pgReference, p.pgReference), p.failedAt = :failedAt, "
            + "p.failCode = :failCode, p.failReason = :failReason "
            + "WHERE p.id = :payoutId AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "    showroomz.domain.settlement.type.PayoutStatus.REQUESTED)")
    int markFailed(@Param("payoutId") Long payoutId, @Param("pgReference") String pgReference,
                   @Param("failCode") String failCode, @Param("failReason") String failReason,
                   @Param("failedAt") LocalDateTime failedAt);

    // ------------------------------------------------------------------ 보류 · 고객확인(D-6 · 52 · 53 설계서)

    /** 브랜드의 최근 지시 · 지급 합계 — 7일 누적 고객확인 기준(D-6). */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND s.market.id = :marketId AND p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.REQUESTED, "
            + "    showroomz.domain.settlement.type.PayoutStatus.PAID) AND p.requestedAt >= :since")
    long sumRecentForMarket(@Param("marketId") Long marketId, @Param("since") LocalDateTime since);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND s.creator.id = :creatorId AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.REQUESTED, "
            + "    showroomz.domain.settlement.type.PayoutStatus.PAID) AND p.requestedAt >= :since")
    long sumRecentForCreator(@Param("creatorId") Long creatorId, @Param("since") LocalDateTime since);

    /** 한 회원 몫의 지급 예정 행 — 계정 정지 · 계좌 확인이 보류로 옮긴다. */
    @Query("SELECT p FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND p.payee = :payee AND ((p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND AND s.market.id = :refId) OR (p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR AND s.creator.id = :refId)) "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED ORDER BY p.id ASC")
    List<SettlementPayout> findScheduledFor(@Param("payee") SettlementPayee payee, @Param("refId") Long refId);

    /**
     * PG 서브몰 사유 보류 — 확정된 행을 사유와 함께 보류. 예정일은 지운다(재판정이 다시 정한다). <b>영속성 컨텍스트를 비운다</b> — PG 호출
     * 결과를 반영하는 짧은 트랜잭션 전용이다. 회원 사유(계정 정지 · 계좌 확인) 보류는 {@link #holdScheduled}를 쓴다({@code PayoutHoldTransitions}).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED, "
            + "p.dueDate = NULL, p.failCode = :failCode, p.failReason = :failReason "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED")
    int blockForPartner(@Param("payoutId") Long payoutId, @Param("failCode") String failCode,
                        @Param("failReason") String failReason);

    /**
     * 회원 사유 지급 보류(계정 정지 · 계좌 확인 · 52 설계서 6-1) — {@link #blockForPartner}와 같은 전이지만 <b>영속성 컨텍스트를 비우지
     * 않는다</b>. 정지 · 확정 트랜잭션이 붙들고 있는 마켓 · 정지 행이 준영속으로 떨어지면 그 뒤 변경이 저장되지 않는다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED, "
            + "p.dueDate = NULL, p.failCode = :failCode, p.failReason = :failReason "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED")
    int holdScheduled(@Param("payoutId") Long payoutId, @Param("failCode") String failCode,
                      @Param("failReason") String failReason);

    /**
     * 회원 사유 보류 해제(52 설계서 6-2 · 53 설계서 4-3) — 그 사유로 보류된 행을 SCHEDULED(예정일)로. {@code includeUncoded} 면 확정 때 정책
     * 보류로 사유 없이 BLOCKED 가 된 행(인플루언서 몫)도 함께 올린다. 영속성 컨텍스트는 비우지 않는다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "p.dueDate = :dueDate, p.failCode = NULL, p.failReason = NULL "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED "
            + "AND (p.failCode = :failCode OR (:includeUncoded = true AND p.failCode IS NULL))")
    int releaseHold(@Param("payoutId") Long payoutId, @Param("failCode") String failCode,
                    @Param("includeUncoded") boolean includeUncoded, @Param("dueDate") LocalDate dueDate);

    /** 이미 보류 중인 행의 사유 갱신(주민등록번호 보류에 파트너 사유를 덧붙일 때 · 재시도 실패 사유 변경). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.failCode = :failCode, p.failReason = :failReason "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED")
    int updateBlockReason(@Param("payoutId") Long payoutId, @Param("failCode") String failCode,
                          @Param("failReason") String failReason);

    /** 보류 해제 — 사유를 지우고 지급 예정으로. 다른 보류 사유(주민등록번호)가 남으면 호출자가 사유만 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = :to, p.dueDate = :dueDate, p.failCode = NULL, p.failReason = NULL "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED")
    int releaseBlocked(@Param("payoutId") Long payoutId, @Param("to") PayoutStatus to, @Param("dueDate") LocalDate dueDate);

    /** 파트너 사유로 보류된 행(수취자 무관) — 지급 배치 앞단 재판정 대상. */
    @Query("SELECT p FROM SettlementPayout p WHERE p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED "
            + "AND p.failCode IN :failCodes ORDER BY p.id ASC")
    List<SettlementPayout> findBlockedWithFailCodes(@Param("failCodes") Collection<String> failCodes,
                                                     org.springframework.data.domain.Pageable pageable);

    // ------------------------------------------------------------------ 지급 묶음(60 이니시스 전환 계획서 D-1)

    /**
     * 묶음 없는 REQUESTED 행 수 — 묶음 경로에서는 생기지 않는다(선점과 같은 트랜잭션에서 묶음에 붙는다 · 플랫폼 몫은 곧바로 PAID). 있으면 예전
     * 정산별 지급(토스)의 결과 미수신 행이다(60 전환 계획서 14-8).
     */
    @Query("SELECT COUNT(p) FROM SettlementPayout p WHERE p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED "
            + "AND p.payoutGroupId IS NULL")
    long countRequestedWithoutGroup();

    /** 묶음의 행 — id 순. */
    @Query("SELECT p FROM SettlementPayout p WHERE p.payoutGroupId = :groupId ORDER BY p.id ASC")
    List<SettlementPayout> findByPayoutGroupId(@Param("groupId") Long groupId);

    /** 같은 묶음으로 나간 정산 수 — 어드민 07b 「같은 묶음으로 나간 정산 n건」(60 이니시스 전환 계획서 6절). */
    @Query("SELECT COUNT(DISTINCT p.settlementId) FROM SettlementPayout p WHERE p.payoutGroupId = :groupId")
    long countSettlementsInGroup(@Param("groupId") Long groupId);

    /** 묶음의 합계 — 묶음에 속한 REQUESTED 행 전부(이미 올린 행 포함 · D-1 ①). */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM SettlementPayout p WHERE p.payoutGroupId = :groupId "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED")
    long sumRequestedInGroup(@Param("groupId") Long groupId);

    /**
     * 지시 선점 직후 묶음에 붙인다(같은 트랜잭션) — 지급일 · 차수 · PG 를 적고 PG 참조는 비운다(재지급 행의 지난 묶음 표시를 지운다 · PG 가
     * 이 행이 든 합계를 받으면 {@link #markConfirmedInGroup} 이 적는다).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.payoutGroupId = :groupId, p.pgProvider = :pgProvider, p.pgPayoutDate = :payDate, "
            + "p.pgScheduleType = :scheduleType, p.pgTransferId = NULL, p.pgPayoutId = NULL "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED")
    int attachToGroup(@Param("payoutId") Long payoutId, @Param("groupId") Long groupId, @Param("pgProvider") String pgProvider,
                      @Param("payDate") LocalDate payDate, @Param("scheduleType") String scheduleType);

    /**
     * PG 가 묶음 합계를 받았다 — 그 합계에 든 행(전송 때 센 행 id) 중 아직 표시가 없는 REQUESTED 행에 묶음 키를 적는다(합류 거절 · 마감 경과 때
     * 「PG 에 올라가지 않은 행」을 가르는 표시 · 5절). 전송 뒤 붙은 행은 다음 전송이 적는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.pgTransferId = :transferKey, p.pgReference = :transferKey "
            + "WHERE p.id IN :payoutIds AND p.payoutGroupId = :groupId "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED AND p.pgTransferId IS NULL")
    int markConfirmedInGroup(@Param("groupId") Long groupId, @Param("payoutIds") Collection<Long> payoutIds,
                             @Param("transferKey") String transferKey);

    /** 묶음에서 빼 다음 지급일 예정으로(잔액 부족 · 마감 놓침 · 합류 잔액 거절) — attempt 불변(D-9). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "p.dueDate = :dueDate, p.requestedAt = NULL, p.payoutGroupId = NULL, p.pgProvider = NULL, p.pgTransferId = NULL, "
            + "p.pgPayoutId = NULL, p.pgReference = NULL, p.pgScheduleType = NULL, p.pgPayoutDate = NULL, "
            + "p.failCode = NULL, p.failReason = NULL "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED")
    int detachAndDefer(@Param("payoutId") Long payoutId, @Param("dueDate") LocalDate dueDate);

    /** 합류가 확정 거절됐다 — 새로 붙은 행만 묶음에서 빼 지급 실패로(앞서 올라간 행은 PG 에 이전 합계로 살아 있다 · 5절). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED, "
            + "p.payoutGroupId = NULL, p.failedAt = :failedAt, p.failCode = :failCode, p.failReason = :failReason "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED")
    int detachAndFail(@Param("payoutId") Long payoutId, @Param("failCode") String failCode,
                      @Param("failReason") String failReason, @Param("failedAt") LocalDateTime failedAt);

    /**
     * 마감 전 보류 · 제재(D-7) — 지시한 행을 묶음에서 빼 BLOCKED(사유)로. <b>영속성 컨텍스트를 비우지 않는다</b> — 정지 트랜잭션이 붙들고 있는
     * 마켓 · 정지 행이 준영속으로 떨어지지 않게({@link #holdScheduled} 와 같은 이유). 남은 합계는 커밋 뒤 다시 올린다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED, "
            + "p.dueDate = NULL, p.requestedAt = NULL, p.payoutGroupId = NULL, p.pgProvider = NULL, p.pgTransferId = NULL, "
            + "p.pgPayoutId = NULL, p.pgReference = NULL, p.pgScheduleType = NULL, p.pgPayoutDate = NULL, "
            + "p.failCode = :failCode, p.failReason = :failReason "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED")
    int detachAndHold(@Param("payoutId") Long payoutId, @Param("failCode") String failCode,
                      @Param("failReason") String failReason);

    /** 한 회원 몫의 지시된(REQUESTED) 묶음 행 — 마감 전 보류 · 제재가 묶음에서 뺀다(D-7). */
    @Query("SELECT p FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND p.payee = :payee AND ((p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND AND s.market.id = :refId) OR (p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR AND s.creator.id = :refId)) "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.REQUESTED AND p.payoutGroupId IS NOT NULL ORDER BY p.id ASC")
    List<SettlementPayout> findRequestedInGroupFor(@Param("payee") SettlementPayee payee, @Param("refId") Long refId);

    /** 지급일 범위의 지급 예정(SCHEDULED) 합계(플랫폼 제외) — 10:00 잔액 선검사(D-9). */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM SettlementPayout p "
            + "WHERE p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED AND p.dueDate <= :target "
            + "AND p.payee <> showroomz.domain.settlement.type.SettlementPayee.PLATFORM")
    long sumScheduledDue(@Param("target") LocalDate target);

    /** 지급 실패 정산의 실패 행(68 계획 · AI-24 처리할 일) — 정산 상태가 지급 실패일 때만 다시 보낼 수 있다. */
    @Query("SELECT p FROM SettlementPayout p, Settlement s WHERE s.id = p.settlementId "
            + "AND s.status = showroomz.domain.settlement.type.SettlementStatus.PAYOUT_FAILED "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED ORDER BY p.failedAt ASC, p.id ASC")
    List<SettlementPayout> findFailedOfFailedSettlements();

    /**
     * 계좌가 바뀌었다(68 계획 · AI-4 · AI-26) — 그 브랜드 몫의 실패 행은 다시 보내기 횟수와 기한을 처음부터 센다. 승인 트랜잭션이 들고 있는
     * 엔티티가 떨어지지 않게 영속성 컨텍스트는 비우지 않는다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.attempt = 0, p.accountChangedAt = :now "
            + "WHERE p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED "
            + "AND p.settlementId IN (SELECT s.id FROM Settlement s WHERE s.market.id = :marketId)")
    int restartFailedOfBrand(@Param("marketId") Long marketId, @Param("now") LocalDateTime now);

    /** {@link #restartFailedOfBrand}의 인플루언서 몫. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.attempt = 0, p.accountChangedAt = :now "
            + "WHERE p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED "
            + "AND p.settlementId IN (SELECT s.id FROM Settlement s WHERE s.creator.id = :creatorId)")
    int restartFailedOfCreator(@Param("creatorId") Long creatorId, @Param("now") LocalDateTime now);

    /**
     * 재지급(7-5 M3) — FAILED → SCHEDULED(오늘) · 횟수 + 1 · 계좌 재스냅샷(현재 회원 정보면 새 값 · 이전 계좌면 그대로).
     * 금액은 손대지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.status = showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "p.dueDate = :dueDate, p.attempt = p.attempt + 1, "
            + "p.bankName = :bankName, p.accountNumberEnc = :accountNumberEnc, p.accountHolder = :accountHolder "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED "
            + "AND p.attempt < :retryLimit")
    int reschedule(@Param("payoutId") Long payoutId, @Param("dueDate") LocalDate dueDate,
                   @Param("bankName") String bankName, @Param("accountNumberEnc") String accountNumberEnc,
                   @Param("accountHolder") String accountHolder, @Param("retryLimit") int retryLimit);

    /** 합의 재계산(4-3) — 금액만 덮어쓴다. 확정 전(WAITING · HELD)에만. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.amount = :amount "
            + "WHERE p.settlementId = :settlementId AND p.payee = :payee "
            + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.WAITING, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.HELD)")
    int updateAmountBeforeConfirm(@Param("settlementId") Long settlementId,
                                  @Param("payee") SettlementPayee payee,
                                  @Param("amount") long amount);

    /** 지급 직전 원천징수 재계산(AI-29) — 아직 지시하지 않은 행(확정 전 · 보류 · 예정 · 실패)의 금액만 덮어쓴다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.amount = :amount "
            + "WHERE p.settlementId = :settlementId AND p.payee = :payee "
            + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.WAITING, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.HELD, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.BLOCKED, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.FAILED)")
    int updateAmountBeforeRequest(@Param("settlementId") Long settlementId,
                                  @Param("payee") SettlementPayee payee,
                                  @Param("amount") long amount);

    // ------------------------------------------------------------------ 어드민 07a 지급 실패 툴바(7-2)

    /** 지급 실패 행 집계 — [payee, count, amount, earliestFailedAt]. 「미지급 합계 · 실패 수취자 · 최장 경과」. */
    @Query("SELECT p.payee, COUNT(p), COALESCE(SUM(p.amount), 0), MIN(p.failedAt) FROM SettlementPayout p "
            + "WHERE p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED GROUP BY p.payee")
    List<Object[]> aggregateFailed();

    // ------------------------------------------------------------------ 인플루언서 계정 정지(53 설계서 4-3)

    /**
     * 회원 사유 해제가 다시 판정할 보류 행 — 그 사유 코드 행(+ {@code includeUncoded} 면 확정 때 정책 보류로 사유 없이 BLOCKED 가 된 행).
     * PG 셀러 사유 행은 셀러 재판정이 푼다(제외).
     */
    @Query("SELECT p FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id "
            + "AND p.payee = :payee AND ((p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND AND s.market.id = :refId) OR (p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR AND s.creator.id = :refId)) "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED "
            + "AND (p.failCode = :failCode OR (:includeUncoded = true AND p.failCode IS NULL)) ORDER BY p.id ASC")
    List<SettlementPayout> findRowsForRelease(@Param("payee") SettlementPayee payee, @Param("refId") Long refId,
                                              @Param("failCode") String failCode,
                                              @Param("includeUncoded") boolean includeUncoded);

    /**
     * 스튜디오 계좌 변경 모달(50 설계서 6-1) — 인플루언서 몫 지급 행의 상태별 [status, count, amount]. 예정 · 보류는 변경하면 확인이 끝날 때까지
     * 기다리고, 지시가 나간 행(REQUESTED)은 이전 계좌로 끝난다. 확정 전(WAITING · HELD)은 세지 않는다.
     */
    @Query("SELECT p.status, COUNT(p), COALESCE(SUM(p.amount), 0) FROM SettlementPayout p, Settlement s "
            + "WHERE p.settlementId = s.id AND s.creator.id = :creatorId "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.BLOCKED, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.REQUESTED) GROUP BY p.status")
    List<Object[]> aggregateCreatorPendingPayouts(@Param("creatorId") Long creatorId);

    /**
     * 계좌 변경 잠금(개편정리 12-10 2-3) — 지급 예정(SCHEDULED) · 지급 처리 중(REQUESTED) 인플루언서 지급 행의 [count, amount, 가장 이른 입금 예정일].
     * 보류(BLOCKED) · 지급 실패(FAILED)는 잠그지 않는다 — 계좌 문제로 막힌 지급을 고칠 길을 남긴다.
     */
    @Query("SELECT COUNT(p), COALESCE(SUM(p.amount), 0), MIN(p.dueDate) FROM SettlementPayout p, Settlement s "
            + "WHERE p.settlementId = s.id AND s.creator.id = :creatorId "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
            + "                 showroomz.domain.settlement.type.PayoutStatus.REQUESTED)")
    List<Object[]> aggregateCreatorAccountLockPayouts(@Param("creatorId") Long creatorId);

    /** 그 사유는 풀렸지만 다른 보류 사유(세금계산서 · 주민등록번호 · 다른 정지)가 남았다 — 그 사유 코드만 지우고 BLOCKED 로 둔다(재판정이 푼다). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.failCode = NULL, p.failReason = NULL "
            + "WHERE p.id = :payoutId AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED "
            + "AND p.failCode = :failCode")
    int clearHoldCode(@Param("payoutId") Long payoutId, @Param("failCode") String failCode);

    /**
     * 지급 조건 「세금계산서 확인 후」(1017 설계서 5-1 {@code reward.payoutCondition}) — 인플루언서 지급 행이 보류(BLOCKED)인데
     * 그 정산의 세금계산서가 아직 검증 전인가. 확정 시 보류 사유는 저장되지 않으므로({@code fail_code} 없음) 문서 상태로 판정한다.
     */
    @Query("SELECT COUNT(p) > 0 FROM SettlementPayout p, Settlement s, SettlementTaxDocument d "
            + "WHERE p.settlementId = s.id AND d.settlementId = s.id AND s.creator.id = :creatorId "
            + "AND p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.BLOCKED "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_TAX_INVOICE "
            + "AND d.clawbackId IS NULL "
            + "AND d.status <> showroomz.domain.settlement.type.TaxDocumentStatus.VERIFIED")
    boolean existsBlockedByUnverifiedTaxInvoice(@Param("creatorId") Long creatorId);

    /** 인플루언서 정산 정보 보존 기간 경과 파기(탈퇴 + 5년 · 2026-11-29 수정 요청 4) — 인플루언서 몫 행의 계좌 스냅샷(암호문 · 예금주). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.accountNumberEnc = NULL, p.accountHolder = NULL "
            + "WHERE p.payee = showroomz.domain.settlement.type.SettlementPayee.CREATOR "
            + "AND p.settlementId IN (SELECT s.id FROM Settlement s WHERE s.creator.id = :creatorId)")
    int purgeCreatorAccountSnapshots(@Param("creatorId") Long creatorId);

    /** 브랜드 정산 정보 파기(탈퇴 + 5년 · AF-1) — 브랜드 몫 행의 계좌 스냅샷. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementPayout p SET p.accountNumberEnc = NULL, p.accountHolder = NULL "
            + "WHERE p.payee = showroomz.domain.settlement.type.SettlementPayee.BRAND "
            + "AND p.settlementId IN (SELECT s.id FROM Settlement s WHERE s.market.id = :marketId)")
    int purgeBrandAccountSnapshots(@Param("marketId") Long marketId);
}
