package showroomz.domain.connection.service;

import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.notification.service.NotificationCommand;

import java.time.LocalDateTime;

/**
 * 연결 요청 상태 전이에 붙는 쪽(61 설계서 1-4) — 붙은 제안서 보낸 건(P2)이 요청과 같이 움직인다. 모든 메서드는 요청 · 쌍 잠금을 잡은
 * 같은 트랜잭션 안에서 불린다. 연결 요청 도메인이 제안서 도메인을 모르게 하려고 둔 구멍이다.
 */
public interface ConnectionRequestListener {

    default void onRequested(ConnectionRequest request, LocalDateTime now) {
    }

    /**
     * 수락 직전 — 함께 수락할 건을 다시 판정한다(기다리는 중 · 기한 안). 막아야 하면 예외.
     *
     * @param seenSnapshotId 화면에서 본 제안서 사본 — 함께 수락할 때만 본다. 없으면 null
     */
    default void beforeAccept(ConnectionRequest request, boolean acceptProposal, Long seenSnapshotId, LocalDateTime now) {
    }

    default void onAccepted(ConnectionRequest request, boolean acceptProposal, MessageThread thread, LocalDateTime now) {
    }

    default void onRejected(ConnectionRequest request, LocalDateTime now) {
    }

    default void onCanceled(ConnectionRequest request, LocalDateTime now) {
    }

    default void onExpired(ConnectionRequest request, LocalDateTime now) {
    }

    /** 수락 첫 카드에 붙은 제안서 요약(5-6) — 붙은 것이 없으면 null. */
    default showroomz.domain.message.entity.MessageCardPayload.ProposalSendCard attachedProposalCard(ConnectionRequest request) {
        return null;
    }

    /** 스튜디오 「연결 요청」 알림에 보조 줄 · 할 일 기한을 더한다(제안서가 붙었을 때). */
    default void decorateRequestedNotification(ConnectionRequest request,
                                               NotificationCommand.NotificationCommandBuilder command) {
    }
}
