package showroomz.domain.proposal.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.proposal.entity.ProposalLinkVisitor;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProposalLinkVisitorRepository extends JpaRepository<ProposalLinkVisitor, Long> {

    Optional<ProposalLinkVisitor> findByProposalIdAndVisitorHash(Long proposalId, String visitorHash);

    /** 처음 연 브라우저면 한 줄 — 같은 브라우저의 요청 둘이 겹쳐도 하나만 남는다. 있으면 그 줄을 쓰기로 잠근다({@code INSERT IGNORE} 는 읽기로 잠가 이어지는 UPDATE 와 교착이 난다). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = "INSERT INTO proposal_link_visitor (proposal_id, visitor_hash, opened_at) VALUES (:proposalId, :hash, :now) " +
                   "ON DUPLICATE KEY UPDATE visitor_hash = :hash",
            nativeQuery = true)
    void insertIfAbsent(@Param("proposalId") Long proposalId, @Param("hash") String hash, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE ProposalLinkVisitor v SET v.declinedAt = :now WHERE v.proposalId = :proposalId AND v.visitorHash = :hash " +
           "AND v.declinedAt IS NULL AND v.contactLeftAt IS NULL")
    void markDeclined(@Param("proposalId") Long proposalId, @Param("hash") String hash, @Param("now") LocalDateTime now);

    /** 마음이 바뀌어 [수락]을 누름 — 거절 수가 1 줄어든다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE ProposalLinkVisitor v SET v.declinedAt = NULL WHERE v.proposalId = :proposalId AND v.visitorHash = :hash")
    void clearDeclined(@Param("proposalId") Long proposalId, @Param("hash") String hash);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE ProposalLinkVisitor v SET v.declinedAt = NULL, v.contactLeftAt = :now, v.contactId = :contactId " +
           "WHERE v.proposalId = :proposalId AND v.visitorHash = :hash")
    void markContactLeft(@Param("proposalId") Long proposalId, @Param("hash") String hash, @Param("contactId") Long contactId,
                         @Param("now") LocalDateTime now);

    interface Counts {
        Long getProposalId();

        long getOpened();

        long getDeclined();
    }

    @Query("SELECT v.proposalId AS proposalId, COUNT(v) AS opened, COUNT(v.declinedAt) AS declined FROM ProposalLinkVisitor v " +
           "WHERE v.proposalId IN :proposalIds GROUP BY v.proposalId")
    List<Counts> countByProposalIds(@Param("proposalIds") Collection<Long> proposalIds);
}
