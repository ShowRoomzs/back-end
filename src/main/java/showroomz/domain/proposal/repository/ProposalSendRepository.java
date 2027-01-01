package showroomz.domain.proposal.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProposalSendRepository extends JpaRepository<ProposalSend, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ProposalSend s WHERE s.id = :id")
    Optional<ProposalSend> findByIdForUpdate(@Param("id") Long id);

    /** 제안서를 고치면 내용이 바뀌는 건 — 인플루언서가 답을 기다리는 건. 가입 심사 중(APPLIED)은 빠진다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ProposalSend s WHERE s.proposalId = :proposalId AND s.creatorId IS NOT NULL " +
           "AND s.status IN (showroomz.domain.proposal.type.ProposalSendStatus.PENDING, showroomz.domain.proposal.type.ProposalSendStatus.LINK_OPENED) ORDER BY s.id ASC")
    List<ProposalSend> findWaitingForUpdate(@Param("proposalId") Long proposalId);

    /** 위와 같은 건의 수 — 회신 기한이 지났는데 배치가 아직인 건은 뺀다. 저장 전 확인 창이 쓴다. */
    @Query("SELECT COUNT(s) FROM ProposalSend s WHERE s.proposalId = :proposalId AND s.creatorId IS NOT NULL " +
           "AND s.status IN (showroomz.domain.proposal.type.ProposalSendStatus.PENDING, showroomz.domain.proposal.type.ProposalSendStatus.LINK_OPENED) " +
           "AND (s.replyDeadlineAt IS NULL OR s.replyDeadlineAt >= :now)")
    long countWaiting(@Param("proposalId") Long proposalId, @Param("now") LocalDateTime now);

    /** 잠금 전에 쌍을 알아내는 스칼라 조회 — 건 엔티티를 잠금 전에 올리지 않는다(4-4). */
    interface Parties {
        Long getMarketId();

        Long getCreatorId();
    }

    @Query("SELECT s.marketId AS marketId, s.creatorId AS creatorId FROM ProposalSend s WHERE s.id = :id")
    Optional<Parties> findPartiesById(@Param("id") Long id);

    @Query("SELECT s.connectionRequestId FROM ProposalSend s WHERE s.id = :id AND s.connectionRequestId IS NOT NULL")
    Optional<Long> findConnectionRequestIdById(@Param("id") Long id);

    /** 같은 제안서가 그 사람에게 기다리는 중인가(0-6). */
    boolean existsByProposalIdAndRecipientKeyAndStatusIn(Long proposalId, String recipientKey,
                                                         Collection<ProposalSendStatus> statuses);

    Optional<ProposalSend> findFirstByProposalIdAndRecipientKeyAndStatusInOrderByIdDesc(
            Long proposalId, String recipientKey, Collection<ProposalSendStatus> statuses);

    /** 사람마다 최신 건(2-4) — 창 함수 대신 MAX(id) GROUP BY 로. */
    @Query("SELECT MAX(s.id) FROM ProposalSend s WHERE s.proposalId = :proposalId GROUP BY s.recipientKey")
    List<Long> findLatestIdsPerRecipient(@Param("proposalId") Long proposalId);

    @Query("SELECT MAX(s.id) FROM ProposalSend s WHERE s.proposalId IN :proposalIds GROUP BY s.proposalId, s.recipientKey")
    List<Long> findLatestIdsPerRecipientIn(@Param("proposalIds") Collection<Long> proposalIds);

    List<ProposalSend> findByIdInOrderByIdDesc(Collection<Long> ids);

    Optional<ProposalSend> findByConnectionRequestId(Long connectionRequestId);

    List<ProposalSend> findByConnectionRequestIdIn(Collection<Long> connectionRequestIds);

    /** 공용 링크를 닫으면 마감되는 건(69 계획 3-7) — 쌍을 늘 같은 순서로 잠그게 인플루언서 순. */
    List<ProposalSend> findByProposalIdAndReplyUntilClosedTrueAndStatusInOrderByCreatorIdAsc(
            Long proposalId, Collection<ProposalSendStatus> statuses);

    long countByProposalIdAndReplyUntilClosedTrueAndStatusIn(Long proposalId, Collection<ProposalSendStatus> statuses);

    List<ProposalSend> findByProposalIdAndStatusIn(Long proposalId, Collection<ProposalSendStatus> statuses);

    long countByProposalId(Long proposalId);

    /** 자동 마감 대상(5-5) — 가입 심사 중(APPLIED)은 빠진다. */
    @Query("SELECT s.id FROM ProposalSend s WHERE s.status IN (showroomz.domain.proposal.type.ProposalSendStatus.PENDING, " +
           "showroomz.domain.proposal.type.ProposalSendStatus.LINK_OPENED) AND s.replyDeadlineAt IS NOT NULL " +
           "AND s.replyDeadlineAt < :now ORDER BY s.id ASC")
    List<Long> findIdsDueForExpiry(@Param("now") LocalDateTime now, Pageable pageable);

    List<ProposalSend> findByThreadIdOrderByIdDesc(Long threadId);

    List<ProposalSend> findByThreadIdInAndStatus(Collection<Long> threadIds, ProposalSendStatus status);

    List<ProposalSend> findByMarketIdAndCreatorIdOrderByIdDesc(Long marketId, Long creatorId);

    List<ProposalSend> findByCreatorIdAndStatusIn(Long creatorId, Collection<ProposalSendStatus> statuses);

    List<ProposalSend> findByMarketIdAndStatusIn(Long marketId, Collection<ProposalSendStatus> statuses);

    List<ProposalSend> findByCreatorApplicationId(Long creatorApplicationId);

    /** 스튜디오 「제안 답하기」 · 배지(10-2 · 7-6) — 연결된 대화방에 온 기다리는 건. */
    @Query("SELECT s FROM ProposalSend s WHERE s.creatorId = :creatorId " +
           "AND s.status = showroomz.domain.proposal.type.ProposalSendStatus.PENDING AND s.threadId IS NOT NULL " +
           "AND (s.replyDeadlineAt IS NULL OR s.replyDeadlineAt >= :now) " +
           "ORDER BY CASE WHEN s.replyDeadlineAt IS NULL THEN 1 ELSE 0 END ASC, s.replyDeadlineAt ASC, s.id ASC")
    List<ProposalSend> findAnswerableInThreads(@Param("creatorId") Long creatorId, @Param("now") LocalDateTime now);
}
