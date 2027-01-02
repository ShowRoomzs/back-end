package showroomz.domain.connection.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.type.ConnectionRequestStatus;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ConnectionRequestRepository extends JpaRepository<ConnectionRequest, Long> {

    /** 쌍 잠금을 잡은 뒤 요청 행도 잠가 다시 읽는다 — 상태를 잠근 뒤에 판정한다(61 설계서 4-4). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ConnectionRequest r WHERE r.id = :id")
    Optional<ConnectionRequest> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT r.connection.id FROM ConnectionRequest r WHERE r.id = :id")
    Optional<Long> findConnectionIdById(@Param("id") Long id);

    /** 쌍의 기다리는 요청(쌍당 1건). */
    @Query("SELECT r FROM ConnectionRequest r WHERE r.connection.id = :connectionId " +
           "AND r.status = showroomz.domain.connection.type.ConnectionRequestStatus.PENDING")
    Optional<ConnectionRequest> findPendingByConnectionId(@Param("connectionId") Long connectionId);

    /** 쇼룸 검색 줄에 붙일 기다리는 요청 — {@code [쇼룸 id, 요청 id]}. */
    @Query("SELECT r.creator.id, r.id FROM ConnectionRequest r WHERE r.market.id = :marketId AND r.creator.id IN :creatorIds " +
           "AND r.status = showroomz.domain.connection.type.ConnectionRequestStatus.PENDING")
    List<Object[]> findPendingIdsByCreators(@Param("marketId") Long marketId,
                                            @Param("creatorIds") Collection<Long> creatorIds);

    /** 쇼룸 검색 줄에 붙일 최근 거절 시각 — {@code [쇼룸 id, 시각]}. */
    @Query("SELECT r.creator.id, MAX(r.respondedAt) FROM ConnectionRequest r WHERE r.market.id = :marketId " +
           "AND r.creator.id IN :creatorIds " +
           "AND r.status = showroomz.domain.connection.type.ConnectionRequestStatus.REJECTED GROUP BY r.creator.id")
    List<Object[]> findLastRejectedAtByCreators(@Param("marketId") Long marketId,
                                                @Param("creatorIds") Collection<Long> creatorIds);

    /** 상세 — 브랜드 · 쇼룸을 함께 읽는다. */
    @Query("SELECT r FROM ConnectionRequest r JOIN FETCH r.market JOIN FETCH r.creator cr JOIN FETCH cr.user " +
           "WHERE r.id = :id")
    Optional<ConnectionRequest> findDetailById(@Param("id") Long id);

    /**
     * 브랜드 보낸 요청(B7) — 줄 = 인플루언서. 기다리는 중은 보낸 순, 처리함은 처리된 순(최근 먼저). keyword 는 쇼룸명 부분 일치.
     */
    @Query(value = "SELECT r FROM ConnectionRequest r JOIN FETCH r.creator cr JOIN FETCH cr.user " +
           "WHERE r.market.id = :marketId AND r.status IN :statuses " +
           "AND (:keyword IS NULL OR cr.showroomName LIKE CONCAT('%', :keyword, '%')) " +
           "ORDER BY COALESCE(r.respondedAt, r.canceledAt, r.expiredAt, r.requestedAt) DESC, r.id DESC",
           countQuery = "SELECT COUNT(r) FROM ConnectionRequest r JOIN r.creator cr " +
           "WHERE r.market.id = :marketId AND r.status IN :statuses " +
           "AND (:keyword IS NULL OR cr.showroomName LIKE CONCAT('%', :keyword, '%'))")
    Page<ConnectionRequest> findSentByMarket(@Param("marketId") Long marketId,
                                             @Param("statuses") Collection<ConnectionRequestStatus> statuses,
                                             @Param("keyword") String keyword,
                                             Pageable pageable);

    /** 스튜디오 받은 요청(S12) — 줄 = 브랜드. keyword 는 브랜드명 부분 일치. 취소된 요청은 호출하는 쪽이 상태 목록에서 뺀다. */
    @Query(value = "SELECT r FROM ConnectionRequest r JOIN FETCH r.market m " +
           "WHERE r.creator.id = :creatorId AND r.status IN :statuses " +
           "AND (:keyword IS NULL OR m.marketName LIKE CONCAT('%', :keyword, '%')) " +
           "ORDER BY COALESCE(r.respondedAt, r.expiredAt, r.requestedAt) DESC, r.id DESC",
           countQuery = "SELECT COUNT(r) FROM ConnectionRequest r JOIN r.market m " +
           "WHERE r.creator.id = :creatorId AND r.status IN :statuses " +
           "AND (:keyword IS NULL OR m.marketName LIKE CONCAT('%', :keyword, '%'))")
    Page<ConnectionRequest> findReceivedByCreator(@Param("creatorId") Long creatorId,
                                                  @Param("statuses") Collection<ConnectionRequestStatus> statuses,
                                                  @Param("keyword") String keyword,
                                                  Pageable pageable);

    long countByMarket_IdAndStatus(Long marketId, ConnectionRequestStatus status);

    long countByCreator_IdAndStatus(Long creatorId, ConnectionRequestStatus status);

    /** 탈퇴 정리(61 설계서 6-7) — 그 브랜드 · 쇼룸의 기다리는 요청 전부. */
    List<ConnectionRequest> findByMarket_IdAndStatus(Long marketId, ConnectionRequestStatus status);

    List<ConnectionRequest> findByCreator_IdAndStatus(Long creatorId, ConnectionRequestStatus status);
}
