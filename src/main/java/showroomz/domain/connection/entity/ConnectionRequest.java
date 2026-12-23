package showroomz.domain.connection.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;

import java.time.LocalDateTime;

/**
 * 연결 요청 1건(61 설계서 0-1 · 2-6). {@link Connection} 은 쌍의 상태만 들고, 요청마다의 메시지 · 첨부 · 회신 기한 · 처리 결과는 여기 남는다.
 * 같은 쌍이 거절 뒤 다시 요청하면 새 행이 생긴다 — 이전 거절 기록이 처리함에 그대로 남는다(Y-6).
 *
 * <p>상태 전이는 {@code ConnectionRequestService} 한 곳에서만 한다. 그곳이 쌍 행을 먼저 잠그고(4-4) 이 행의 상태를 다시 본다.
 */
@Entity
@Table(name = "connection_request")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConnectionRequest extends BaseTimeEntity {

    public static final int MESSAGE_MAX_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "request_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "connection_id", nullable = false)
    private Connection connection;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "market_id", nullable = false)
    private Market market;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "creator_id", nullable = false)
    private Creator creator;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ConnectionRequestStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", nullable = false, length = 20)
    private ConnectionRequestOrigin origin;

    @Column(name = "message", length = MESSAGE_MAX_LENGTH)
    private String message;

    /** 붙은 제안서 보낸 건 — P2 부터 채운다. */
    @Column(name = "proposal_send_id")
    private Long proposalSendId;

    /** 제안서가 붙었을 때만 — 그 건 기한과 같다(0-5). */
    @Column(name = "reply_deadline_at")
    private LocalDateTime replyDeadlineAt;

    @Column(name = "accepted_with_proposal", nullable = false)
    private boolean acceptedWithProposal;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @Column(name = "expired_at")
    private LocalDateTime expiredAt;

    public static ConnectionRequest pending(Connection connection, ConnectionRequestOrigin origin, String message,
                                            LocalDateTime now) {
        ConnectionRequest request = new ConnectionRequest();
        request.connection = connection;
        request.market = connection.getMarket();
        request.creator = connection.getCreator();
        request.status = ConnectionRequestStatus.PENDING;
        request.origin = origin;
        request.message = message;
        request.requestedAt = now;
        return request;
    }

    /** 제안서를 붙인다(4-1) — 요청의 회신 기한 = 붙은 건의 기한. 기다리는 중에만. */
    public void attachProposal(Long proposalSendId, LocalDateTime replyDeadlineAt) {
        requirePending();
        this.proposalSendId = proposalSendId;
        this.replyDeadlineAt = replyDeadlineAt;
    }

    public boolean isPending() {
        return status == ConnectionRequestStatus.PENDING;
    }

    public boolean isCanceled() {
        return status == ConnectionRequestStatus.CANCELED;
    }

    /** 기한이 있고 지났는가 — 배치가 아직 마감하지 않았어도 응답 때 다시 본다(0-5 ①). 제안서 없는 요청은 기한이 없다. */
    public boolean isPastDeadline(LocalDateTime now) {
        return replyDeadlineAt != null && now.isAfter(replyDeadlineAt);
    }

    public void accept(boolean withProposal, LocalDateTime now) {
        requirePending();
        this.status = ConnectionRequestStatus.ACCEPTED;
        this.acceptedWithProposal = withProposal;
        this.respondedAt = now;
    }

    public void reject(LocalDateTime now) {
        requirePending();
        this.status = ConnectionRequestStatus.REJECTED;
        this.respondedAt = now;
    }

    public void cancel(LocalDateTime now) {
        requirePending();
        this.status = ConnectionRequestStatus.CANCELED;
        this.canceledAt = now;
    }

    public void expire(LocalDateTime now) {
        requirePending();
        this.status = ConnectionRequestStatus.EXPIRED;
        this.expiredAt = now;
    }

    /** 처리된 시각 — 처리함 정렬 · 「MM.DD에 연결됐어요」. 기다리는 중이면 null. */
    public LocalDateTime getClosedAt() {
        return switch (status) {
            case PENDING -> null;
            case ACCEPTED, REJECTED -> respondedAt;
            case CANCELED -> canceledAt;
            case EXPIRED -> expiredAt;
        };
    }

    private void requirePending() {
        if (!isPending()) {
            throw new IllegalStateException("기다리는 중인 연결 요청만 바꿀 수 있습니다 - requestId=" + id + ", status=" + status);
        }
    }
}
