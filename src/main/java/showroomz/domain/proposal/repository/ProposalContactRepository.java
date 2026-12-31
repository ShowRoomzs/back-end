package showroomz.domain.proposal.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.ProposalContact;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProposalContactRepository extends JpaRepository<ProposalContact, Long> {

    Optional<ProposalContact> findByProposalIdAndPhoneHash(Long proposalId, String phoneHash);

    List<ProposalContact> findByProposalIdOrderByAcceptedAtDescIdDesc(Long proposalId);

    interface Count {
        Long getProposalId();

        long getTotal();
    }

    @Query("SELECT c.proposalId AS proposalId, COUNT(c) AS total FROM ProposalContact c WHERE c.proposalId IN :proposalIds " +
           "GROUP BY c.proposalId")
    List<Count> countByProposalIds(@Param("proposalIds") Collection<Long> proposalIds);

    @Query("SELECT c.id FROM ProposalContact c WHERE c.purgeAt <= :now ORDER BY c.id ASC")
    List<Long> findIdsDueForPurge(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("SELECT c.id FROM ProposalContact c WHERE c.proposalId = :proposalId")
    List<Long> findIdsByProposalId(@Param("proposalId") Long proposalId);

    @Query("SELECT c.id FROM ProposalContact c WHERE c.marketId = :marketId")
    List<Long> findIdsByMarketId(@Param("marketId") Long marketId);

    /** 지우는 사이에 같은 번호로 다시 남겨 기한이 늘었으면 지우지 않는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ProposalContact c WHERE c.id = :id AND c.purgeAt <= :now")
    int deleteIfDue(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProposalContact c WHERE c.id IN :ids")
    int deleteByIds(@Param("ids") Collection<Long> ids);
}
