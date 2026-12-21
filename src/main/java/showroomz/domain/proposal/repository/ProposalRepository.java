package showroomz.domain.proposal.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.Proposal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProposalRepository extends JpaRepository<Proposal, Long> {

    List<Proposal> findByMarketIdAndDeletedAtIsNullOrderByModifiedAtDesc(Long marketId);

    long countByMarketIdAndDeletedAtIsNull(Long marketId);

    List<Proposal> findByIdInAndMarketIdAndDeletedAtIsNull(Collection<Long> ids, Long marketId);

    /** 같은 제안서 겹침 판정 · 삭제 연쇄 전에 잡는다(61 설계서 4-4 — 순서 connection → proposal → proposal_send). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Proposal p WHERE p.id = :id")
    Optional<Proposal> findByIdForUpdate(@Param("id") Long id);
}
