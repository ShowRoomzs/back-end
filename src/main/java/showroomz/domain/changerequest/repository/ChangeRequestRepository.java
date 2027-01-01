package showroomz.domain.changerequest.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import showroomz.domain.changerequest.entity.ChangeRequest;
import showroomz.domain.changerequest.type.ChangeRequestStatus;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.changerequest.type.ChangeRequesterType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ChangeRequestRepository extends JpaRepository<ChangeRequest, Long> {

    Optional<ChangeRequest> findByMarket_IdAndTypeAndStatus(Long marketId, ChangeRequestType type, ChangeRequestStatus status);

    long countByRequestCodeStartingWith(String prefix);

    /** §3-2 배너 후보 — PENDING이거나, 처리완료인데 아직 확인(acknowledge)하지 않은 최신 1건. */
    @Query("SELECT r FROM ChangeRequest r WHERE r.market.id = :marketId AND r.type = :type " +
            "AND (r.status = :pending OR (r.status IN :terminalStatuses AND r.resultAcknowledgedAt IS NULL)) " +
            "ORDER BY r.requestedAt DESC")
    List<ChangeRequest> findBannerCandidates(@Param("marketId") Long marketId,
                                                   @Param("type") ChangeRequestType type,
                                                   @Param("pending") ChangeRequestStatus pending,
                                                   @Param("terminalStatuses") Collection<ChangeRequestStatus> terminalStatuses,
                                                   Pageable pageable);

    /**
     * 어드민 목록(§16-1) — 검토 대기가 항상 위, 그 안에서 경과 내림차순(=요청일시 오름차순),
     * 처리 완료 건은 요청일시 최신순으로 내려간다. 요청자(브랜드 · 인플루언서)가 섞여도 한 정렬이다 · 검색은 브랜드명 · 쇼룸명(rev.7).
     */
    @Query(value =
            "SELECT * FROM brand_change_request r " +
            "WHERE r.status IN (:statuses) " +
            "AND (:requesterType IS NULL OR r.requester_type = :requesterType) " +
            "AND (:type IS NULL OR r.type = :type) " +
            "AND (:marketId IS NULL OR r.market_id = :marketId) " +
            "AND (:creatorId IS NULL OR r.creator_id = :creatorId) " +
            "AND (:keyword IS NULL OR :keyword = '' OR EXISTS (" +
            "    SELECT 1 FROM market m WHERE m.market_id = r.market_id AND m.market_name LIKE CONCAT('%', :keyword, '%')" +
            ") OR EXISTS (" +
            "    SELECT 1 FROM creator c WHERE c.creator_id = r.creator_id AND c.showroom_name LIKE CONCAT('%', :keyword, '%')" +
            ")) " +
            "ORDER BY (r.status = 'PENDING') DESC, CASE WHEN r.status = 'PENDING' THEN r.requested_at END ASC, r.requested_at DESC",
            countQuery =
            "SELECT COUNT(*) FROM brand_change_request r " +
            "WHERE r.status IN (:statuses) " +
            "AND (:requesterType IS NULL OR r.requester_type = :requesterType) " +
            "AND (:type IS NULL OR r.type = :type) " +
            "AND (:marketId IS NULL OR r.market_id = :marketId) " +
            "AND (:creatorId IS NULL OR r.creator_id = :creatorId) " +
            "AND (:keyword IS NULL OR :keyword = '' OR EXISTS (" +
            "    SELECT 1 FROM market m WHERE m.market_id = r.market_id AND m.market_name LIKE CONCAT('%', :keyword, '%')" +
            ") OR EXISTS (" +
            "    SELECT 1 FROM creator c WHERE c.creator_id = r.creator_id AND c.showroom_name LIKE CONCAT('%', :keyword, '%')" +
            "))",
            nativeQuery = true)
    Page<ChangeRequest> search(@Param("statuses") Collection<String> statuses,
                                     @Param("keyword") String keyword,
                                     @Param("requesterType") String requesterType,
                                     @Param("type") String type,
                                     @Param("marketId") Long marketId,
                                     @Param("creatorId") Long creatorId,
                                     Pageable pageable);

    /** 필터 없는 목록(1021 이전 호출부). */
    default Page<ChangeRequest> search(Collection<String> statuses, String keyword, Pageable pageable) {
        return search(statuses, keyword, null, null, null, null, pageable);
    }

    /** 상세의 이전/다음(§16-2) — 현재 탭과 동일한 정렬의 전체 id 목록. */
    @Query(value =
            "SELECT r.request_id FROM brand_change_request r " +
            "WHERE r.status IN (:statuses) " +
            "ORDER BY (r.status = 'PENDING') DESC, CASE WHEN r.status = 'PENDING' THEN r.requested_at END ASC, r.requested_at DESC",
            nativeQuery = true)
    List<Long> findOrderedIds(@Param("statuses") Collection<String> statuses);

    /** 탭 건수 — 인플루언서 요청은 market 이 없으므로 LEFT JOIN 이어야 빠지지 않는다(16 설계서 2-4). */
    @Query("SELECT r.status, r.requesterType, COUNT(r) FROM ChangeRequest r LEFT JOIN r.market m LEFT JOIN r.creator c " +
            "WHERE (:keyword IS NULL OR :keyword = '' OR m.marketName LIKE CONCAT('%', :keyword, '%') " +
            "    OR c.showroomName LIKE CONCAT('%', :keyword, '%')) " +
            "GROUP BY r.status, r.requesterType")
    List<Object[]> countByStatusAndRequester(@Param("keyword") String keyword);

    long countByStatus(ChangeRequestStatus status);

    /** 요청자별 건수 — 어드민 홈 「변경 요청 검토」 행의 「브랜드 N · 인플루언서 N」(55 계획서 A3). */
    long countByStatusAndRequesterType(ChangeRequestStatus status, ChangeRequesterType requesterType);

    /** 어드민 브랜드 상세 — 정산 정보 카드 「변경 요청 대기 N건」(52 설계서 2-2). 유형 무관 · 오래된 순. */
    List<ChangeRequest> findByMarket_IdAndStatusOrderByRequestedAtAsc(Long marketId, ChangeRequestStatus status);

    List<ChangeRequest> findByCreator_IdAndStatusOrderByRequestedAtAsc(Long creatorId, ChangeRequestStatus status);

    /** 어드민 브랜드 상세 처리 이력의 파생 행(52 설계서 5-2). */
    List<ChangeRequest> findByMarket_IdOrderByRequestedAtDesc(Long marketId);

    long countByRequestCode(String requestCode);

    // ------------------------------------------------------------------ 인플루언서 사업자 구분 변경(§16-2a · 50 설계서 7절)
    // 인플루언서당 요청은 많아야 수십 건이다 — 열린 요청 1건 + 처리된 요청 목록 두 파인더로 화면 · 이력이 고른다(정합 계획서 R3-3).

    /**
     * 열린 사업자 정보 변경 요청(사업자 여부 · 과세유형) — 인플루언서당 1건(2026-12-10 2-3 · 운영 DB 생성 컬럼 UNIQUE · V241). 스튜디오 배너 ·
     * 중복 접수 차단 · 어드민 상세 「확인 중」.
     */
    default Optional<ChangeRequest> findOpenProfileRequestForCreator(Long creatorId) {
        return findFirstByCreator_IdAndStatusAndTypeInOrderByRequestedAtDesc(creatorId, ChangeRequestStatus.PENDING,
                List.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL, ChangeRequestType.CREATOR_TAX_TYPE));
    }

    /** 열린 계좌 변경 요청 — 인플루언서당 1건 · 사업자 정보 변경과 병행할 수 있다(2026-12-10 2-3). */
    default Optional<ChangeRequest> findOpenAccountRequestForCreator(Long creatorId) {
        return findFirstByCreator_IdAndStatusAndTypeInOrderByRequestedAtDesc(creatorId, ChangeRequestStatus.PENDING,
                List.of(ChangeRequestType.CREATOR_ACCOUNT));
    }

    Optional<ChangeRequest> findFirstByCreator_IdAndStatusAndTypeInOrderByRequestedAtDesc(Long creatorId,
                                                                                         ChangeRequestStatus status,
                                                                                         Collection<ChangeRequestType> types);

    /** 처리가 끝난(승인 · 반려) 요청 — 최근 처리순. 결과 배너 · 확정일 · 승인된 등록증 · 처리 이력 파생 행이 여기서 고른다. */
    default List<ChangeRequest> findProcessedForCreator(Long creatorId) {
        return findByCreator_IdAndStatusInOrderByProcessedAtDescIdDesc(creatorId,
                List.of(ChangeRequestStatus.APPROVED, ChangeRequestStatus.REJECTED));
    }


    List<ChangeRequest> findByCreator_IdAndStatusInOrderByProcessedAtDescIdDesc(Long creatorId,
                                                                               Collection<ChangeRequestStatus> statuses);

    /**
     * 인플루언서 정산 정보 보존 기간 경과 파기(탈퇴 + 5년 · 2026-11-29 수정 요청 4) — 그 인플루언서 요청 행의 주민등록번호 · 계좌 암호문 ·
     * 예금주. 계좌 변경 요청의 증빙(통장 사본)은 경로를 비운다(열은 NOT NULL).
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE ChangeRequest r SET r.residentNumberEnc = NULL, r.accountNumberEnc = NULL, "
            + "r.accountHolderName = NULL, r.evidenceFileUrl = '', r.evidenceFileName = NULL "
            + "WHERE r.creator.id = :creatorId")
    int purgeCreatorSettlementData(@org.springframework.data.repository.query.Param("creatorId") Long creatorId);

    /** 브랜드 변경 요청의 사업자 · 계좌 값 파기(탈퇴 + 5년 · AF-1). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE ChangeRequest r SET r.accountNumberEnc = NULL, r.accountHolderName = NULL, "
            + "r.representativeBirthdateEnc = NULL, r.evidenceFileUrl = '', r.evidenceFileName = NULL, "
            + "r.extraEvidenceFileUrl = NULL, r.extraEvidenceFileName = NULL, r.extraEvidenceFileSize = NULL WHERE r.market.id = :marketId")
    int purgeBrandSettlementData(@org.springframework.data.repository.query.Param("marketId") Long marketId);

    /** 변경 전후 값 — 요청 행의 값을 지운 뒤에도 항목에 상호 · 등록번호 · 계좌가 남는다. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE ChangeRequestItem i SET i.currentValue = NULL, i.requestedValue = NULL "
            + "WHERE i.request.id IN (SELECT r.id FROM ChangeRequest r WHERE r.market.id = :marketId)")
    int purgeBrandItemValues(@org.springframework.data.repository.query.Param("marketId") Long marketId);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE ChangeRequestItem i SET i.currentValue = NULL, i.requestedValue = NULL "
            + "WHERE i.request.id IN (SELECT r.id FROM ChangeRequest r WHERE r.creator.id = :creatorId)")
    int purgeCreatorItemValues(@org.springframework.data.repository.query.Param("creatorId") Long creatorId);

    /** 증빙 파일 원본 주소 — 파기 전에 읽어 원본까지 지운다. */
    @org.springframework.data.jpa.repository.Query("SELECT r.extraEvidenceFileUrl FROM ChangeRequest r WHERE r.market.id = :marketId "
            + "AND r.extraEvidenceFileUrl IS NOT NULL")
    java.util.List<String> findExtraEvidenceUrlsByMarketId(@org.springframework.data.repository.query.Param("marketId") Long marketId);

    /** 같은 회원의 다른 검토 대기 요청(1226 AF-23 ④) — 오래된 순. */
    @Query("SELECT r FROM ChangeRequest r WHERE r.id <> :requestId AND r.status = showroomz.domain.changerequest.type.ChangeRequestStatus.PENDING "
            + "AND (r.market.id = :marketId OR r.creator.id = :creatorId) ORDER BY r.requestedAt ASC, r.id ASC")
    List<ChangeRequest> findOtherPending(@Param("requestId") Long requestId, @Param("marketId") Long marketId,
                                         @Param("creatorId") Long creatorId);

    @org.springframework.data.jpa.repository.Query("SELECT r.evidenceFileUrl FROM ChangeRequest r WHERE r.market.id = :marketId")
    java.util.List<String> findEvidenceUrlsByMarketId(@org.springframework.data.repository.query.Param("marketId") Long marketId);

    @org.springframework.data.jpa.repository.Query("SELECT r.evidenceFileUrl FROM ChangeRequest r WHERE r.creator.id = :creatorId")
    java.util.List<String> findEvidenceUrlsByCreatorId(@org.springframework.data.repository.query.Param("creatorId") Long creatorId);
}
