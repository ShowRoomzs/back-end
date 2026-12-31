package showroomz.domain.proposal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 제안 링크에서 [수락]을 누르고 쇼룸 스튜디오를 신청함(69 계획 3-8) — 승인되면 연결과 수락을 한 번에 한다. 심사 중에는 보낸 건을 만들지 않는다
 * (보낸 사람 목록 · 자동 마감 · 수락 수에 섞이지 않게). 반려돼도 줄은 남아 가입 신청 인원에 들어간다.
 */
@Entity
@Table(name = "proposal_link_application",
        uniqueConstraints = @UniqueConstraint(name = "uk_proposal_link_application",
                columnNames = {"creator_application_id", "proposal_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalLinkApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "link_application_id")
    private Long id;

    @Column(name = "proposal_id", nullable = false)
    private Long proposalId;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "link_id")
    private Long linkId;

    /** 신청한 때 링크의 사본 — 승인되면 이 내용으로 수락된다. */
    @Column(name = "snapshot_id", nullable = false)
    private Long snapshotId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "creator_application_id", nullable = false)
    private Long creatorApplicationId;

    @Column(name = "applied_at", nullable = false)
    private LocalDateTime appliedAt;

    public static ProposalLinkApplication of(ProposalInviteLink link, Long userId, Long creatorApplicationId, LocalDateTime now) {
        ProposalLinkApplication a = new ProposalLinkApplication();
        a.proposalId = link.getProposalId();
        a.marketId = link.getMarketId();
        a.linkId = link.getId();
        a.snapshotId = link.getSnapshotId();
        a.userId = userId;
        a.creatorApplicationId = creatorApplicationId;
        a.appliedAt = now;
        return a;
    }
}
