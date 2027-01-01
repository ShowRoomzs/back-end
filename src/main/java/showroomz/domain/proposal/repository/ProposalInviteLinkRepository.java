package showroomz.domain.proposal.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.InviteLinkStatus;

import java.util.List;
import java.util.Optional;

public interface ProposalInviteLinkRepository extends JpaRepository<ProposalInviteLink, Long> {

    Optional<ProposalInviteLink> findByCode(String code);

    boolean existsByCode(String code);

    /** 쓰는 공용 링크 — 옛 규칙으로 여러 개가 열려 있으면 가장 최근 것. */
    Optional<ProposalInviteLink> findFirstByProposalIdAndKindAndStatusOrderByIdDesc(Long proposalId, InviteLinkKind kind,
                                                                                   InviteLinkStatus status);

    /** 제안서를 잠근 뒤 읽는다 — 잠그며 읽어야 앞서 끝난 요청이 만든 링크가 보인다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ProposalInviteLink l WHERE l.proposalId = :proposalId " +
           "AND l.kind = showroomz.domain.proposal.type.InviteLinkKind.PUBLIC " +
           "AND l.status = showroomz.domain.proposal.type.InviteLinkStatus.OPEN ORDER BY l.id DESC")
    List<ProposalInviteLink> findOpenPublicForUpdate(@Param("proposalId") Long proposalId);

    /** 열린 링크 전부(옛 전용 링크도) — 제안서를 고칠 때 내용을 바꾼다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ProposalInviteLink l WHERE l.proposalId = :proposalId " +
           "AND l.status = showroomz.domain.proposal.type.InviteLinkStatus.OPEN ORDER BY l.id ASC")
    List<ProposalInviteLink> findOpenForUpdate(@Param("proposalId") Long proposalId);

    List<ProposalInviteLink> findByProposalIdAndStatus(Long proposalId, InviteLinkStatus status);

    List<ProposalInviteLink> findBySendIdAndStatus(Long sendId, InviteLinkStatus status);

    List<ProposalInviteLink> findByMarketIdAndStatus(Long marketId, InviteLinkStatus status);
}
