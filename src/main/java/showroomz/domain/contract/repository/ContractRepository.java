package showroomz.domain.contract.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.ContractStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ContractRepository extends JpaRepository<Contract, Long>, ContractRepositoryCustom {

    /**
     * 서명 기한 경과 자동 불성립 대상(2026-11-10) — 서명 진행 중 ∧ 기한 경과 ∧ 정지 보류 아님. 판정은 잠근 뒤 한 번 더 한다.
     */
    @Query("SELECT c.id FROM Contract c WHERE c.status = showroomz.domain.contract.type.ContractStatus.SIGNING "
            + "AND c.deletedAt IS NULL AND c.signatureDeadlineAt IS NOT NULL AND c.signatureDeadlineAt < :now "
            + "AND c.sanctionHoldSince IS NULL ORDER BY c.signatureDeadlineAt ASC, c.id ASC")
    java.util.List<Long> findIdsToExpireBySignatureDeadline(@Param("now") java.time.LocalDateTime now,
                                                            org.springframework.data.domain.Pageable pageable);

    /** 스레드 자동 안내의 대상 이름 — {@code [계약 id, 제목, 계약번호]}. */
    @Query("SELECT c.id, c.title, c.contractNumber FROM Contract c WHERE c.id IN :ids")
    List<Object[]> findTitlesByIds(@Param("ids") java.util.Collection<Long> ids);

    /** 문서 변경과 체결 검증도 동일한 계약 행을 잠가 원자적으로 처리한다. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Contract c WHERE c.id = :contractId AND c.deletedAt IS NULL")
    Optional<Contract> findForAdminUpdate(@Param("contractId") Long contractId);

    /**
     * 임시저장의 낙관적 락 — <b>버전 검사와 증가를 조건부 UPDATE 하나로</b> 한다(설계서 3-3·3-4).
     *
     * <p>{@code items}는 {@code mappedBy} 역방향 컬렉션이라 항목만 갈아 끼운 저장은 계약 행을
     * 더럽히지 않는다 — JPA에 맡기면 {@code @Version}이 오르지 않고, 탭 두 개가 같은 버전을 들고
     * 번갈아 저장해도 둘 다 통과해 <b>나중 저장이 앞 저장을 말없이 덮는다</b>.
     *
     * <p>{@code OPTIMISTIC_FORCE_INCREMENT}를 쓰지 않는 이유는 그쪽 증가가 <b>커밋 시점</b>이라
     * 응답에 실어 보내는 버전이 한 박자 뒤처지기 때문이다 — FE가 그 값을 그대로 다음 저장에 쓰면
     * 자기 저장에 자기가 막힌다. 읽어서 비교하는 대신 DB가 한 번에 판정하게 두면 동시 요청에서도
     * 한쪽만 1행을 얻는다.
     *
     * <p>「마지막 저장 시각」도 여기서 찍는다 — 엔티티에 따로 쓰면 행이 더러워져 {@code @Version}이
     * 한 번 더 오른다. 삭제된 계약은 0행이라 다른 탭의 저장이 되살리지 못한다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Contract c SET c.version = c.version + 1, c.lastSavedAt = :now "
            + "WHERE c.id = :contractId AND c.version = :version AND c.deletedAt IS NULL")
    int bumpVersion(@Param("contractId") Long contractId, @Param("version") Long version,
                    @Param("now") LocalDateTime now);

    /**
     * 브랜드 삭제 — 행을 지우지 않고 표시만 한다. 상태 조건이 WHERE에 있어 다른 탭의 검토 요청과
     * 동시에 들어와도 한쪽만 1행을 얻는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Contract c SET c.deletedAt = :now "
            + "WHERE c.id = :contractId AND c.status IN :statuses AND c.deletedAt IS NULL")
    int softDelete(@Param("contractId") Long contractId,
                   @Param("statuses") Collection<ContractStatus> statuses,
                   @Param("now") LocalDateTime now);

    /** 브랜드 탈퇴 승인 — 작성중(보내지 않은 초안)은 함께 삭제한다(§51-5 · 52 설계서 4-3). 영속성 컨텍스트는 비우지 않는다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.deletedAt = :now WHERE c.market.id = :marketId "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.DRAFT AND c.deletedAt IS NULL")
    int softDeleteDraftsOfMarket(@Param("marketId") Long marketId, @Param("now") LocalDateTime now);

    @Query("SELECT c.status, COUNT(c) FROM Contract c WHERE c.status <> showroomz.domain.contract.type.ContractStatus.DRAFT "
            + "AND c.deletedAt IS NULL GROUP BY c.status")
    List<Object[]> countAdminStatuses();

    @Query("SELECT c FROM Contract c "
            + "LEFT JOIN FETCH c.creator cr "
            + "LEFT JOIN FETCH c.market m "
            + "WHERE c.id = :contractId AND c.deletedAt IS NULL")
    Optional<Contract> findDetailById(@Param("contractId") Long contractId);

    /**
     * 상태 전이의 경합 차단(설계서 3-3). 읽고-판정하고-저장하는 사이에 다른 요청이 상태를 바꿔도
     * DB가 한 번 더 막는다 — 브랜드의 [요청 취소]와 어드민의 [검토 통과]가 동시에 들어오면
     * 하나는 반드시 0행이 되어야 한다. 둘 다 통과하면 「작성중인데 서명 요청이 발송된 계약」이 생긴다.
     *
     * <p>status 컬럼만 건드리고 version은 올리지 않는다 — 전이에 딸린 나머지 필드는 같은 트랜잭션에서
     * 엔티티 변경 감지로 쓰이고, 그때 낙관적 락이 정상적으로 동작해야 한다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.status = :to WHERE c.id = :contractId AND c.status = :from")
    int transitionStatus(@Param("contractId") Long contractId,
                         @Param("from") ContractStatus from,
                         @Param("to") ContractStatus to);

    /**
     * 검토 요청·재요청은 출발 상태가 둘(DRAFT · REVIEW_REJECTED)이라 IN으로 받는다.
     * 출발 상태가 삭제 허용 집합과 같으므로 삭제와 경합하면 삭제된 계약이 검토 큐에 올라가지 않게 막는다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.status = :to "
            + "WHERE c.id = :contractId AND c.status IN :from AND c.deletedAt IS NULL")
    int transitionStatusFromAny(@Param("contractId") Long contractId,
                                @Param("from") List<ContractStatus> from,
                                @Param("to") ContractStatus to);

    /**
     * 공구 생성 게이트(설계서 1-8). 계약 1건 = 공구 1건.
     * 0행이면 체결완료가 아니거나 이미 공구가 생성된 계약이다 —
     * B5a의 "공구가 이미 생성돼 있어 추가로 만들 수 없습니다"가 이 한 줄로 성립한다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.groupBuyId = :groupBuyId "
            + "WHERE c.id = :contractId AND c.status = showroomz.domain.contract.type.ContractStatus.CONCLUDED "
            + "AND c.groupBuyId IS NULL")
    int assignGroupBuy(@Param("contractId") Long contractId, @Param("groupBuyId") Long groupBuyId);

    /**
     * 공구 백필 대상 — 공구 모듈보다 먼저 체결된 계약(공구 설계서 2-3).
     * 체결 트랜잭션이 공구를 만들기 시작한 뒤로는 이 집합이 새로 생기지 않는다.
     */
    @Query("SELECT c.id FROM Contract c "
            + "WHERE c.status = showroomz.domain.contract.type.ContractStatus.CONCLUDED AND c.groupBuyId IS NULL "
            + "ORDER BY c.concludedAt ASC, c.id ASC")
    List<Long> findConcludedIdsWithoutGroupBuy();

    /** 탭 카운트(설계서 4-4). 탭 묶음은 서버가 소유하므로 상태별 카운트를 받아 서비스가 묶는다. */
    @Query("SELECT c.status, COUNT(c) FROM Contract c WHERE c.market.id = :marketId AND c.deletedAt IS NULL "
            + "GROUP BY c.status")
    List<Object[]> countByStatus(@Param("marketId") Long marketId);

    /**
     * GNB 배지 — 브랜드가 지금 조치해야 하는 건수(설계서 4-4).
     * 검토 반려(브랜드 조치로만 풀리는 유일한 진행 상태)와 B4c(상대만 서명 완료)만 센다.
     * 검토 대기·공구 생성 대기·B4는 공이 상대에게 있는 정상 대기라 넣지 않는다.
     */
    @Query("SELECT COUNT(c) FROM Contract c WHERE c.market.id = :marketId AND c.deletedAt IS NULL AND ("
            + "  c.status = showroomz.domain.contract.type.ContractStatus.REVIEW_REJECTED"
            + "  OR (c.status = showroomz.domain.contract.type.ContractStatus.SIGNING"
            + "      AND c.creatorSignedAt IS NOT NULL AND c.brandSignedAt IS NULL))")
    long countActionRequired(@Param("marketId") Long marketId);

    // ── §27 쇼룸 스튜디오 ────────────────────────────────────────────────────

    /**
     * 스튜디오 상세 조회 — <b>가시성 판정이 쿼리 안에 있다</b>(설계서 1-1).
     *
     * <p>판정 없는 {@code findByCreatorId} 류를 두지 않는다. 목록·상세·거절·재발송·문서·조항
     * 여섯 경로가 전부 이 판정을 통과해야 하고, 한 곳만 빠져도 브랜드가 아직 보내지도 않은 계약이
     * 인플루언서에게 나간다.
     *
     * <p>비어 있으면 <b>404</b>다 — 403이 아니다(설계서 1-2). 「있는데 못 본다」를 알리면
     * 인플루언서가 브랜드가 자기 앞으로 계약을 작성 중이라는 사실을, 반려된 계약이라면
     * 「나한테 보내려다 운영자에게 막혔다」까지 읽는다.
     */
    @Query("SELECT c FROM Contract c "
            + "JOIN FETCH c.market m "
            + "JOIN FETCH c.creator cr "
            + "WHERE c.id = :contractId AND cr.id = :creatorId "
            + "AND c.signatureRequestedAt IS NOT NULL "
            + "AND c.status IN :statuses")
    Optional<Contract> findReceivedByCreator(@Param("contractId") Long contractId,
                                             @Param("creatorId") Long creatorId,
                                             @Param("statuses") Collection<ContractStatus> statuses);

    /** 스튜디오 탭 카운트(설계서 3) — 탭 묶음은 서버가 소유하므로 상태별 카운트를 받아 서비스가 묶는다. */
    @Query("SELECT c.status, COUNT(c) FROM Contract c "
            + "WHERE c.creator.id = :creatorId AND c.signatureRequestedAt IS NOT NULL "
            + "AND c.status IN :statuses "
            + "GROUP BY c.status")
    List<Object[]> countByStatusForCreator(@Param("creatorId") Long creatorId,
                                           @Param("statuses") Collection<ContractStatus> statuses);

    /**
     * GNB 배지 — <b>내 서명이 필요한 계약 건수</b>(설계서 3-1). 파트너와 정의가 다르다.
     *
     * <p>{@code brandSignedAt}을 조건에 넣지 않는다. S3a는 「내 차례」가 아니라 「내 몫이 남은 것」이고,
     * 양측 미서명(S3)에서도 내 몫은 똑같이 남아 있다 — rev.2에서 서명 순서가 사라졌다(§27-2).
     * 파트너가 B4c(상대만 서명함) 하나만 배지에 넣은 것과 반대인데, 대칭이 깨져서가 아니라
     * 스튜디오가 그 순서 감각을 명시적으로 폐기했기 때문이다.
     */
    @Query("SELECT COUNT(c) FROM Contract c WHERE c.creator.id = :creatorId "
            + "AND c.signatureRequestedAt IS NOT NULL "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING "
            + "AND c.creatorSignedAt IS NULL")
    long countCreatorActionRequired(@Param("creatorId") Long creatorId);

    /**
     * 스튜디오 스레드 목록의 [계약 확인] 게이트 — 이 페이지의 브랜드 중 <b>나에게 도착한</b> 계약이 있는 곳.
     *
     * <p>{@code connection_id}가 아니라 (브랜드, 인플루언서) 쌍으로 찾는다 — 목록에서 상대를 직접 고른
     * 계약은 {@code connection_id}가 비어 있다. 가시성 판정은 상세 조회({@link #findReceivedByCreator})와 같다.
     */
    @Query("SELECT DISTINCT c.market.id FROM Contract c "
            + "WHERE c.creator.id = :creatorId AND c.market.id IN :marketIds "
            + "AND c.signatureRequestedAt IS NOT NULL "
            + "AND c.status IN :statuses")
    List<Long> findMarketIdsWithReceivedContract(@Param("creatorId") Long creatorId,
                                                 @Param("marketIds") Collection<Long> marketIds,
                                                 @Param("statuses") Collection<ContractStatus> statuses);

    /**
     * 인플루언서의 [거절](설계서 5-1) — 조건부 UPDATE에 <b>서명 조건까지</b> 건다.
     *
     * <p>{@code creatorSignedAt IS NULL}이 WHERE에 있어야 하는 이유: 내가 거절 모달을 열어 둔 사이에
     * 운영자가 내 서명을 체크할 수 있다. 서명한 계약이 거절로 종결되면
     * <b>모두싸인에는 내 서명이 남고 우리 시스템은 거절인</b> 상태가 된다.
     *
     * <p>{@code SIGNING}에서만 허용한다 — {@code CONCLUSION_PENDING}은 양측 서명이 끝난 계약이라
     * 409다. 0행이면 상태나 서명 여부가 읽은 뒤에 바뀐 것이다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Contract c "
            + "SET c.status = showroomz.domain.contract.type.ContractStatus.DECLINED, "
            + "    c.closedAt = :now, "
            + "    c.closeActorType = showroomz.domain.contract.type.ContractActorType.CREATOR, "
            + "    c.closeReasonCode = :reasonCode, "
            + "    c.closeReasonMemo = :memo "
            + "WHERE c.id = :contractId AND c.creator.id = :creatorId "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING "
            + "AND c.creatorSignedAt IS NULL")
    int declineByCreator(@Param("contractId") Long contractId,
                         @Param("creatorId") Long creatorId,
                         @Param("reasonCode") String reasonCode,
                         @Param("memo") String memo,
                         @Param("now") LocalDateTime now);

    /**
     * 열람 기록(설계서 5-3) — 상세 GET의 <b>부수 효과</b>다. 별도 API를 만들지 않는다.
     *
     * <p>FE가 {@code POST /view}를 부르는 안은, 호출을 빠뜨리거나 순서를 바꾸면 브랜드 화면이
     * 「열람 안 함」(B7)으로 거짓말을 한다. 열람 여부는 FE가 선택할 사실이 아니다.
     *
     * <p>GET이 쓰기를 한다는 점이 걸리지만 <b>최초 1회 CAS라 멱등이다</b> —
     * 두 번째 호출부터는 0행이고 시각이 덮어써지지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Contract c SET c.creatorViewedAt = :now "
            + "WHERE c.id = :contractId AND c.creatorViewedAt IS NULL")
    int markCreatorViewed(@Param("contractId") Long contractId, @Param("now") LocalDateTime now);

    // ── 당사자 정지 보류(1017 설계서 8-4) — bulk UPDATE 라 버전을 올리지 않는다. 영속성 컨텍스트는 비우지 않는다(정지 서비스가 같은
    //    트랜잭션에서 정지 행 · 마켓을 계속 고친다).

    /** 그 브랜드의 진행 중 계약 중 아직 보류가 아닌 것 — 보류 시작. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.sanctionHoldSince = :now, c.sanctionHoldParty = showroomz.domain.contract.type.SanctionHoldParty.BRAND "
            + "WHERE c.market.id = :marketId AND c.status IN :statuses AND c.deletedAt IS NULL AND c.sanctionHoldSince IS NULL")
    int holdForMarket(@Param("marketId") Long marketId, @Param("statuses") Collection<ContractStatus> statuses,
                      @Param("now") LocalDateTime now);

    /** 이미 인플루언서 정지로 보류 중인 계약 — 양측 보류로 넓힌다(시작 시각은 그대로 — 먼저 멈춘 시각부터 멈춰 있다). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.sanctionHoldParty = showroomz.domain.contract.type.SanctionHoldParty.BOTH "
            + "WHERE c.market.id = :marketId AND c.status IN :statuses AND c.deletedAt IS NULL "
            + "AND c.sanctionHoldParty = showroomz.domain.contract.type.SanctionHoldParty.CREATOR")
    int widenHoldForMarket(@Param("marketId") Long marketId, @Param("statuses") Collection<ContractStatus> statuses);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.sanctionHoldSince = :now, c.sanctionHoldParty = showroomz.domain.contract.type.SanctionHoldParty.CREATOR "
            + "WHERE c.creator.id = :creatorId AND c.status IN :statuses AND c.deletedAt IS NULL AND c.sanctionHoldSince IS NULL")
    int holdForCreator(@Param("creatorId") Long creatorId, @Param("statuses") Collection<ContractStatus> statuses,
                       @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.sanctionHoldParty = showroomz.domain.contract.type.SanctionHoldParty.BOTH "
            + "WHERE c.creator.id = :creatorId AND c.status IN :statuses AND c.deletedAt IS NULL "
            + "AND c.sanctionHoldParty = showroomz.domain.contract.type.SanctionHoldParty.BRAND")
    int widenHoldForCreator(@Param("creatorId") Long creatorId, @Param("statuses") Collection<ContractStatus> statuses);

    /** 해제 대상 — 그 브랜드 몫 보류가 걸린 계약(상태 무관 — 보류 중 거절 · 취소된 계약도 표시를 지운다). */
    @Query("SELECT c FROM Contract c WHERE c.market.id = :marketId AND c.sanctionHoldSince IS NOT NULL "
            + "AND c.sanctionHoldParty IN (showroomz.domain.contract.type.SanctionHoldParty.BRAND, "
            + "showroomz.domain.contract.type.SanctionHoldParty.BOTH)")
    List<Contract> findHeldForMarket(@Param("marketId") Long marketId);

    @Query("SELECT c FROM Contract c WHERE c.creator.id = :creatorId AND c.sanctionHoldSince IS NOT NULL "
            + "AND c.sanctionHoldParty IN (showroomz.domain.contract.type.SanctionHoldParty.CREATOR, "
            + "showroomz.domain.contract.type.SanctionHoldParty.BOTH)")
    List<Contract> findHeldForCreator(@Param("creatorId") Long creatorId);

    /** 보류 종료 — 남은 당사자가 없으면 기한을 민 값으로 바꾸고 표시를 지운다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.sanctionHoldSince = NULL, c.sanctionHoldParty = NULL, c.signatureDeadlineAt = :deadline "
            + "WHERE c.id = :contractId")
    int endHold(@Param("contractId") Long contractId, @Param("deadline") LocalDateTime deadline);

    /** 한쪽만 풀렸다 — 남은 당사자로 줄인다(기한은 계속 멈춰 있다). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Contract c SET c.sanctionHoldParty = :party WHERE c.id = :contractId")
    int narrowHold(@Param("contractId") Long contractId,
                   @Param("party") showroomz.domain.contract.type.SanctionHoldParty party);

    /** 파트너 계약 목록 「내 서명이 필요한 계약 N건」(1226 AK-21) — 상대 서명 여부와 무관하게 내 서명이 남은 서명 진행중. */
    @Query("SELECT COUNT(c) FROM Contract c WHERE c.market.id = :marketId AND c.deletedAt IS NULL "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING AND c.brandSignedAt IS NULL")
    long countMySignatureRequired(@Param("marketId") Long marketId);

    /** 기한순 목록 — 상대 이름까지 한 번에 읽는다. */
    @Query("SELECT c FROM Contract c LEFT JOIN FETCH c.creator WHERE c.id IN :ids")
    List<Contract> findWithCreatorByIds(@Param("ids") java.util.Collection<Long> ids);

    /** 파트너 홈 「내 서명 필요」(1017 설계서 4-1) — 상대만 서명을 마친 서명 진행중. {@link #countActionRequired}의 서명 쪽 절반. */
    @Query("SELECT COUNT(c) FROM Contract c WHERE c.market.id = :marketId AND c.deletedAt IS NULL "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING "
            + "AND c.creatorSignedAt IS NOT NULL AND c.brandSignedAt IS NULL")
    long countSigningAwaitingBrand(@Param("marketId") Long marketId);

    /** 파트너 홈 첫 공구 가이드(1220 X-2) — 그 상태의 계약 중 가장 최근 것부터. */
    @Query("SELECT c FROM Contract c WHERE c.market.id = :marketId AND c.deletedAt IS NULL AND c.status = :status "
            + "ORDER BY c.modifiedAt DESC, c.id DESC")
    List<Contract> findGuideCandidates(@Param("marketId") Long marketId, @Param("status") ContractStatus status,
                                       Pageable pageable);

    /** 파트너 홈 「계약 진행」(1017 설계서 4-1) — 체결 전 진행 상태 · 공구 시작일 순. 상대 쇼룸을 함께 읽는다. */
    @Query("SELECT c FROM Contract c JOIN FETCH c.creator WHERE c.market.id = :marketId AND c.deletedAt IS NULL "
            + "AND c.status IN :statuses ORDER BY c.groupBuyStartAt ASC, c.id ASC")
    List<Contract> findInProgressForMarket(@Param("marketId") Long marketId,
                                           @Param("statuses") Collection<ContractStatus> statuses,
                                           Pageable pageable);

    /** 파트너 홈 달력 「서명 기한」(1017 설계서 4-3) — 서명 진행중 · 정지 보류 아님(보류 중이면 기한이 멈춰 있다). */
    @Query("SELECT c FROM Contract c WHERE c.market.id = :marketId AND c.deletedAt IS NULL "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING AND c.sanctionHoldSince IS NULL "
            + "AND c.signatureDeadlineAt >= :from AND c.signatureDeadlineAt < :to "
            + "ORDER BY c.signatureDeadlineAt ASC, c.id ASC")
    List<Contract> findSignatureDeadlinesForMarket(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                                   @Param("to") LocalDateTime to);

    /**
     * 스튜디오 홈 할 일 「계약 서명」 · 달력 「서명 기한」(1017 설계서 5-1 · 5-3) — 서명 요청됐고 내 서명이 아직 없는 서명 진행중
     * ({@link #countCreatorActionRequired}의 행). 브랜드를 함께 읽는다.
     */
    @Query("SELECT c FROM Contract c JOIN FETCH c.market WHERE c.creator.id = :creatorId "
            + "AND c.signatureRequestedAt IS NOT NULL "
            + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING AND c.creatorSignedAt IS NULL "
            + "ORDER BY c.signatureDeadlineAt ASC, c.id ASC")
    List<Contract> findCreatorSignatureTodos(@Param("creatorId") Long creatorId);

    /** 대화 헤더 [계약 보기](개편정리 2026-12-09 2-3) — 이 브랜드와의 계약 id · 최근 순. */
    @org.springframework.data.jpa.repository.Query("SELECT c.id FROM Contract c WHERE c.creator.id = :creatorId "
            + "AND c.market.id = :marketId AND c.status IN :statuses ORDER BY c.id DESC")
    List<Long> findIdsForPair(@org.springframework.data.repository.query.Param("creatorId") Long creatorId,
                              @org.springframework.data.repository.query.Param("marketId") Long marketId,
                              @org.springframework.data.repository.query.Param("statuses") Collection<ContractStatus> statuses);

    /**
     * 두 사람의 진행 중인 공구 이름(68 계획 AJ-56) — 체결 전 계약 · 끝나지 않은 공구 · 지급을 마치지 않은 정산. [marketId, creatorId, 공구 이름,
     * 계약 id]. 넘긴 브랜드와 인플루언서의 모든 조합이 나오므로 부르는 쪽이 쌍으로 묶는다.
     */
    @Query("SELECT c.market.id, c.creator.id, c.title, c.id FROM Contract c WHERE c.market.id IN :marketIds AND c.creator.id IN :creatorIds "
            + "AND c.deletedAt IS NULL AND (c.status IN (showroomz.domain.contract.type.ContractStatus.REVIEW_PENDING, "
            + "  showroomz.domain.contract.type.ContractStatus.REVIEW_REJECTED, showroomz.domain.contract.type.ContractStatus.SIGNING, "
            + "  showroomz.domain.contract.type.ContractStatus.CONCLUSION_PENDING) "
            + "OR EXISTS (SELECT 1 FROM GroupBuy g WHERE g.contract = c AND g.status IN ("
            + "  showroomz.domain.groupbuy.type.GroupBuyStatus.PREPARING, showroomz.domain.groupbuy.type.GroupBuyStatus.READY, "
            + "  showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED)) "
            + "OR EXISTS (SELECT 1 FROM Settlement s WHERE s.contract = c "
            + "  AND s.status <> showroomz.domain.settlement.type.SettlementStatus.PAID))")
    List<Object[]> findOngoingTitles(@Param("marketIds") java.util.Collection<Long> marketIds,
                                     @Param("creatorIds") java.util.Collection<Long> creatorIds);
}
