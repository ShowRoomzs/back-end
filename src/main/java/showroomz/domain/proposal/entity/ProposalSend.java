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
import showroomz.domain.proposal.type.ProposalCancelReason;
import showroomz.domain.proposal.type.ProposalExpireReason;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;

/**
 * 보낸 건(61 설계서 0-3 · 2-4) — 제안서 하나를 한 사람에게 한 번 보낸 것. 상태의 주인이다(대화방 카드 · 요청함 · 보낸 사람 목록이 여기서 읽는다).
 * 끝난 뒤(수락 · 거절 · 기한 지남 · 취소) 다시 보내면 새 행이다. 상태 전이는 {@code ProposalSendService} 한 곳에서만 한다.
 */
@Entity
@Table(name = "proposal_send")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalSend extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "send_id")
    private Long id;

    @Column(name = "proposal_id", nullable = false)
    private Long proposalId;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "snapshot_id", nullable = false)
    private Long snapshotId;

    @Column(name = "creator_id")
    private Long creatorId;

    @Column(name = "recipient_handle", length = 30)
    private String recipientHandle;

    @Column(name = "applicant_user_id")
    private Long applicantUserId;

    /** 「한 사람」 키 — {@code C:{creatorId}} · {@code H:{handle}} · {@code U:{userId}}(2-4). */
    @Column(name = "recipient_key", nullable = false, length = 40)
    private String recipientKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private ProposalSendChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ProposalSendStatus status;

    @Column(name = "message", length = 200)
    private String message;

    @Column(name = "reply_deadline_at")
    private LocalDateTime replyDeadlineAt;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @Column(name = "last_sent_at", nullable = false)
    private LocalDateTime lastSentAt;

    @Column(name = "link_opened_at")
    private LocalDateTime linkOpenedAt;

    @Column(name = "applied_at")
    private LocalDateTime appliedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @Column(name = "expired_at")
    private LocalDateTime expiredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_reason", length = 30)
    private ProposalCancelReason cancelReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "expire_reason", length = 30)
    private ProposalExpireReason expireReason;

    @Column(name = "connection_request_id")
    private Long connectionRequestId;

    @Column(name = "thread_id")
    private Long threadId;

    @Column(name = "thread_message_id")
    private Long threadMessageId;

    @Column(name = "invite_link_id")
    private Long inviteLinkId;

    @Column(name = "creator_application_id")
    private Long creatorApplicationId;

    public static String creatorKey(Long creatorId) {
        return "C:" + creatorId;
    }

    public static String handleKey(String handle) {
        return "H:" + handle;
    }

    public static String userKey(Long userId) {
        return "U:" + userId;
    }

    /** 입점 인플루언서에게(연결 요청 · 대화방). */
    public static ProposalSend toCreator(Proposal proposal, Long snapshotId, Long creatorId, ProposalSendChannel channel,
                                         LocalDateTime replyDeadlineAt, LocalDateTime now) {
        ProposalSend s = base(proposal, snapshotId, channel, now);
        s.creatorId = creatorId;
        s.recipientKey = creatorKey(creatorId);
        s.replyDeadlineAt = replyDeadlineAt;
        return s;
    }

    /** 미가입 아이디에게(PDF · 링크 · 안내문). */
    public static ProposalSend toHandle(Proposal proposal, Long snapshotId, String handle, ProposalSendChannel channel,
                                        String message, LocalDateTime replyDeadlineAt, LocalDateTime now) {
        ProposalSend s = base(proposal, snapshotId, channel, now);
        s.recipientHandle = handle;
        s.recipientKey = handleKey(handle);
        s.message = message;
        s.replyDeadlineAt = replyDeadlineAt;
        return s;
    }

    /** 공용 링크로 들어온 사용자(신청 · 로그인한 때 생김). */
    public static ProposalSend toPublicApplicant(Proposal proposal, Long snapshotId, Long userId, String message,
                                                 LocalDateTime replyDeadlineAt, LocalDateTime now) {
        ProposalSend s = base(proposal, snapshotId, ProposalSendChannel.PUBLIC_LINK, now);
        s.applicantUserId = userId;
        s.recipientKey = userKey(userId);
        s.message = message;
        s.replyDeadlineAt = replyDeadlineAt;
        return s;
    }

    private static ProposalSend base(Proposal proposal, Long snapshotId, ProposalSendChannel channel, LocalDateTime now) {
        ProposalSend s = new ProposalSend();
        s.proposalId = proposal.getId();
        s.marketId = proposal.getMarketId();
        s.snapshotId = snapshotId;
        s.channel = channel;
        s.status = ProposalSendStatus.PENDING;
        s.sentAt = now;
        s.lastSentAt = now;
        return s;
    }

    public boolean isWaiting() {
        return status.isWaiting();
    }

    /** 기한이 있고 지났는가 — 가입 심사 중(APPLIED)은 마감하지 않는다(0-5). */
    public boolean isPastDeadline(LocalDateTime now) {
        return status != ProposalSendStatus.APPLIED && replyDeadlineAt != null && now.isAfter(replyDeadlineAt);
    }

    /** 조회 때 보일 상태 — 기한이 지났는데 배치가 아직이면 기한 지남(0-5 ①). */
    public ProposalSendStatus displayStatus(LocalDateTime now) {
        return isWaiting() && isPastDeadline(now) ? ProposalSendStatus.EXPIRED : status;
    }

    /** 상태 날짜(P4a) — 수락 · 거절 · 취소 · 기한 지남 · 신청 · 링크 열림. */
    public LocalDateTime getStatusAt() {
        return switch (status) {
            case PENDING -> null;
            case LINK_OPENED -> linkOpenedAt;
            case APPLIED -> appliedAt;
            case ACCEPTED, REJECTED -> respondedAt;
            case CANCELED -> canceledAt;
            case EXPIRED -> expiredAt;
        };
    }

    public void linkToRequest(Long connectionRequestId) {
        this.connectionRequestId = connectionRequestId;
    }

    public void linkToThread(Long threadId, Long messageId) {
        this.threadId = threadId;
        this.threadMessageId = messageId;
    }

    public void linkToInvite(Long inviteLinkId) {
        this.inviteLinkId = inviteLinkId;
    }

    /** 미가입 탭에서 같은 사람에게 다시 누름 — 행은 하나 · 보낸 방법은 마지막 것 · 보낸 날은 처음 것(0-3). 사본 · 메시지는 마지막 것. */
    public void resend(Long snapshotId, ProposalSendChannel channel, String message, LocalDateTime now) {
        this.snapshotId = snapshotId;
        this.channel = channel;
        this.message = message;
        this.lastSentAt = now;
    }

    public void accept(LocalDateTime now) {
        requireWaiting();
        this.status = ProposalSendStatus.ACCEPTED;
        this.respondedAt = now;
    }

    public void reject(LocalDateTime now) {
        requireWaiting();
        this.status = ProposalSendStatus.REJECTED;
        this.respondedAt = now;
    }

    public void cancel(ProposalCancelReason reason, LocalDateTime now) {
        requireWaiting();
        this.status = ProposalSendStatus.CANCELED;
        this.cancelReason = reason;
        this.canceledAt = now;
    }

    public void expire(ProposalExpireReason reason, LocalDateTime now) {
        requireWaiting();
        this.status = ProposalSendStatus.EXPIRED;
        this.expireReason = reason;
        this.expiredAt = now;
    }

    public void markLinkOpened(LocalDateTime now) {
        if (status == ProposalSendStatus.PENDING) {
            this.status = ProposalSendStatus.LINK_OPENED;
            this.linkOpenedAt = now;
        }
    }

    /** 그 링크로 스튜디오 신청을 냄 — 신청한 링크의 사본으로 바꾼다(6-1). */
    public void markApplied(Long applicationId, Long userId, Long linkSnapshotId, LocalDateTime now) {
        requireWaiting();
        this.status = ProposalSendStatus.APPLIED;
        this.appliedAt = now;
        this.creatorApplicationId = applicationId;
        this.applicantUserId = userId;
        if (linkSnapshotId != null) {
            this.snapshotId = linkSnapshotId;
        }
    }

    /** 승인 · 로그인으로 입점 인플루언서가 됨 — 키를 {@code C:} 로 바꾸고, 신청 상태였으면 기다리는 중으로 돌리며 기한을 정한다(6-5). */
    public void bindCreator(Long creatorId, LocalDateTime replyDeadlineAt) {
        this.creatorId = creatorId;
        this.recipientKey = creatorKey(creatorId);
        if (status == ProposalSendStatus.APPLIED || status == ProposalSendStatus.LINK_OPENED) {
            this.status = ProposalSendStatus.PENDING;
        }
        if (replyDeadlineAt != null) {
            this.replyDeadlineAt = replyDeadlineAt;
        }
    }

    public void bindApplicant(Long userId) {
        this.applicantUserId = userId;
    }

    private void requireWaiting() {
        if (!isWaiting()) {
            throw new IllegalStateException("기다리는 중인 보낸 건만 바꿀 수 있습니다 - sendId=" + id + ", status=" + status);
        }
    }
}
