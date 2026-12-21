package showroomz.domain.proposal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 보낸 때 사본(61 설계서 0-2 · 2-3 · 3-6) — 한 번 쓰면 고치지 않는다. 같은 제안서에서 내용 해시가 같으면 다시 쓴다. */
@Entity
@Table(name = "proposal_snapshot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "snapshot_id")
    private Long id;

    @Column(name = "proposal_id", nullable = false)
    private Long proposalId;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "content", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static ProposalSnapshot of(Long proposalId, String contentHash, String content, LocalDateTime now) {
        ProposalSnapshot s = new ProposalSnapshot();
        s.proposalId = proposalId;
        s.contentHash = contentHash;
        s.content = content;
        s.createdAt = now;
        return s;
    }
}
