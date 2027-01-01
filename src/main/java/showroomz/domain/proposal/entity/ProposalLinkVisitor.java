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
 * 제안 링크를 연 브라우저 한 개(69 계획 3-6) — 제안서마다 한 줄. 닫은 링크와 새 링크의 수가 저절로 합쳐진다.
 * 누구인지는 모른다: 임의 값의 해시뿐이고 IP · 계정과 잇지 않는다. 연락처를 남긴 브라우저만 그 연락처를 가리킨다. 수는 행을 센다(따로 더하고 빼지 않는다).
 */
@Entity
@Table(name = "proposal_link_visitor",
        uniqueConstraints = @UniqueConstraint(name = "uk_proposal_link_visitor", columnNames = {"proposal_id", "visitor_hash"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalLinkVisitor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "visitor_id")
    private Long id;

    @Column(name = "proposal_id", nullable = false)
    private Long proposalId;

    @Column(name = "visitor_hash", nullable = false, length = 64)
    private String visitorHash;

    @Column(name = "opened_at", nullable = false)
    private LocalDateTime openedAt;

    @Column(name = "declined_at")
    private LocalDateTime declinedAt;

    /** 이 브라우저에서 연락처를 남긴 때 — 다시 열면 수락 완료 화면을 보여 준다. */
    @Column(name = "contact_left_at")
    private LocalDateTime contactLeftAt;

    /** 이 브라우저에서 남긴 연락처 — 남긴 번호를 가려 보여 주는 데만 쓴다. 연락처를 지우면 DB 가 비운다. */
    @Column(name = "contact_id")
    private Long contactId;
}
