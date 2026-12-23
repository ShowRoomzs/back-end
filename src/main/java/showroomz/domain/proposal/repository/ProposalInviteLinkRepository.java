package showroomz.domain.proposal.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.InviteLinkStatus;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProposalInviteLinkRepository extends JpaRepository<ProposalInviteLink, Long> {

    Optional<ProposalInviteLink> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ProposalInviteLink l WHERE l.code = :code")
    Optional<ProposalInviteLink> findByCodeForUpdate(@Param("code") String code);

    boolean existsByCode(String code);

    Optional<ProposalInviteLink> findFirstByProposalIdAndSnapshotIdAndKindAndStatus(Long proposalId, Long snapshotId,
                                                                                  InviteLinkKind kind, InviteLinkStatus status);

    List<ProposalInviteLink> findByProposalIdAndKindAndStatus(Long proposalId, InviteLinkKind kind, InviteLinkStatus status);

    List<ProposalInviteLink> findByProposalIdAndStatus(Long proposalId, InviteLinkStatus status);

    List<ProposalInviteLink> findBySendIdAndStatus(Long sendId, InviteLinkStatus status);

    List<ProposalInviteLink> findByMarketIdAndStatus(Long marketId, InviteLinkStatus status);

    List<ProposalInviteLink> findBySendIdIn(Collection<Long> sendIds);
}
