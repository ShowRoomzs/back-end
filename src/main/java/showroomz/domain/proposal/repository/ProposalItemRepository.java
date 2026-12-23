package showroomz.domain.proposal.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.proposal.entity.ProposalItem;

import java.util.Collection;
import java.util.List;

public interface ProposalItemRepository extends JpaRepository<ProposalItem, Long> {

    List<ProposalItem> findByProposal_IdInOrderBySortOrderAsc(Collection<Long> proposalIds);
}
