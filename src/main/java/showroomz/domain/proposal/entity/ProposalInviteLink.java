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
 * 미가입 초대 코드 링크(61 설계서 0-7 · 2-5). 전용 링크는 처음 신청(또는 로그인해 답)한 한 명만 쓴다. 공용 링크는 (제안서, 사본)마다 1개고
 * 브랜드가 닫는다. 내용은 버튼을 누른 때의 사본이다.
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

    @Column(name = "send_id")
    private Long sendId;

    @Column(name = "recipient_handle", length = 30)
    private String recipientHandle;

    @Column(name = "message", length = 200)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private InviteLinkStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "closed_reason", length = 30)
    private InviteLinkClosedReason closedReason;

    @Column(name = "claimed_user_id")
    private Long claimedUserId;

    @Column(name = "claimed_at")
    private LocalDateTime claimedAt;

    @Column(name = "first_opened_at")
    private LocalDateTime firstOpenedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    public static ProposalInviteLink dedicated(String code, Proposal proposal, Long snapshotId, Long sendId, String handle,
                                               String message) {
        ProposalInviteLink l = base(code, proposal, snapshotId, InviteLinkKind.DEDICATED);
        l.sendId = sendId;
        l.recipientHandle = handle;
        l.message = message;
        return l;
    }

    public static ProposalInviteLink publicLink(String code, Proposal proposal, Long snapshotId) {
        return base(code, proposal, snapshotId, InviteLinkKind.PUBLIC);
    }

    private static ProposalInviteLink base(String code, Proposal proposal, Long snapshotId, InviteLinkKind kind) {
        ProposalInviteLink l = new ProposalInviteLink();
        l.code = code;
        l.proposalId = proposal.getId();
        l.snapshotId = snapshotId;
        l.marketId = proposal.getMarketId();
        l.kind = kind;
        l.status = InviteLinkStatus.OPEN;
        return l;
    }

    public boolean isOpen() {
        return status == InviteLinkStatus.OPEN;
    }

    public boolean isDedicated() {
        return kind == InviteLinkKind.DEDICATED;
    }

    public boolean isClaimedByOther(Long userId) {
        return claimedUserId != null && !claimedUserId.equals(userId);
    }

    public void markOpened(LocalDateTime now) {
        if (firstOpenedAt == null) {
            this.firstOpenedAt = now;
        }
    }

    public void claim(Long userId, LocalDateTime now) {
        if (claimedUserId == null && isDedicated()) {
            this.claimedUserId = userId;
            this.claimedAt = now;
        }
    }

    public void close(InviteLinkClosedReason reason, LocalDateTime now) {
        if (isOpen()) {
            this.status = InviteLinkStatus.CLOSED;
            this.closedReason = reason;
            this.closedAt = now;
        }
    }
}
