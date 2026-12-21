package showroomz.domain.proposal.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.proposal.entity.ProposalSnapshot;

import java.util.Optional;

public interface ProposalSnapshotRepository extends JpaRepository<ProposalSnapshot, Long> {

    Optional<ProposalSnapshot> findByProposalIdAndContentHash(Long proposalId, String contentHash);
}
