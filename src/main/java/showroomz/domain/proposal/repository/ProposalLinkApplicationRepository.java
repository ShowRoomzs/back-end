package showroomz.domain.proposal.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.ProposalLinkApplication;

import java.util.List;

public interface ProposalLinkApplicationRepository extends JpaRepository<ProposalLinkApplication, Long> {

    boolean existsByCreatorApplicationIdAndProposalId(Long creatorApplicationId, Long proposalId);

    List<ProposalLinkApplication> findByCreatorApplicationIdOrderByIdAsc(Long creatorApplicationId);

    /** 가입 신청 인원 — 같은 회원이 반려 뒤 다시 신청해도 1. */
    @Query("SELECT COUNT(DISTINCT a.userId) FROM ProposalLinkApplication a WHERE a.proposalId = :proposalId")
    long countApplicants(@Param("proposalId") Long proposalId);
}
