package showroomz.domain.proposal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.proposal.type.InviteLinkClosedReason;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.InviteLinkStatus;

import java.time.LocalDateTime;

/**
 * 제안 링크(61 설계서 0-7 · 69 계획 3-5) — 제안서마다 열린 공용 링크 하나를 누구에게나 건넨다. 다시 복사하거나 제안서를 고치면 코드는
 * 그대로 두고 내용만 새 사본으로 바꾼다. 받는 사람마다 만들던 전용 링크({@code DEDICATED})는 새로 만들지 않고, 이미 건넨 것은 공용처럼 다룬다.
 */
@Entity
@Table(name = "proposal_invite_link")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalInviteLink extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "link_id")
    private Long id;

    @Column(name = "code", nullable = false, length = 12, unique = true)
    private String code;

    @Column(name = "proposal_id", nullable = false)
    private Long proposalId;

    @Column(name = "snapshot_id", nullable = false)
    private Long snapshotId;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private InviteLinkKind kind;

    /** 옛 전용 링크의 보낸 건. */
    @Column(name = "send_id")
    private Long sendId;

    /** 회신 기한 — 마지막으로 복사한 날 + N일(AK-124). 「링크를 닫을 때까지」거나 아직 복사하지 않은 새 링크면 비어 있다. */
    @Column(name = "reply_deadline_at")
    private LocalDateTime replyDeadlineAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private InviteLinkStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "closed_reason", length = 30)
    private InviteLinkClosedReason closedReason;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    public static ProposalInviteLink publicLink(String code, Proposal proposal, Long snapshotId, LocalDateTime replyDeadlineAt) {
        ProposalInviteLink l = new ProposalInviteLink();
        l.code = code;
        l.proposalId = proposal.getId();
        l.snapshotId = snapshotId;
        l.marketId = proposal.getMarketId();
        l.kind = InviteLinkKind.PUBLIC;
        l.status = InviteLinkStatus.OPEN;
        l.replyDeadlineAt = replyDeadlineAt;
        return l;
    }

    /** 제안서를 고침 — 내용만 바꾸고 회신 기한은 그대로 둔다. */
    public void replaceContent(Long snapshotId) {
        this.snapshotId = snapshotId;
    }

    /** 다시 복사함 — 지금 내용 · 새 회신 기한. */
    public void copyAgain(Long snapshotId, LocalDateTime replyDeadlineAt) {
        this.snapshotId = snapshotId;
        this.replyDeadlineAt = replyDeadlineAt;
    }

    /** 「링크를 닫을 때까지」로 보낸 건이 생김 — 날짜로 먼저 닫히지 않게 한다. */
    public void keepOpenUntilClosed() {
        this.replyDeadlineAt = null;
    }

    public boolean isOpen() {
        return status == InviteLinkStatus.OPEN;
    }

    public boolean isPastDeadline(LocalDateTime now) {
        return replyDeadlineAt != null && now.isAfter(replyDeadlineAt);
    }

    public void close(InviteLinkClosedReason reason, LocalDateTime now) {
        if (isOpen()) {
            this.status = InviteLinkStatus.CLOSED;
            this.closedReason = reason;
            this.closedAt = now;
        }
    }
}
