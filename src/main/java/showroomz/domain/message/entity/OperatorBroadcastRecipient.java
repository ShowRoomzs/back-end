package showroomz.domain.message.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.message.type.ParticipantType;

/** 전체 메시지를 받는 채널 하나 — {@code messageId} 가 비어 있으면 아직 보내지 않았다. */
@Entity
@Table(name = "operator_broadcast_recipient",
        uniqueConstraints = @UniqueConstraint(name = "uk_operator_broadcast_recipient", columnNames = {"broadcast_id", "thread_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperatorBroadcastRecipient {

    /** 이만큼 실패하면 더 시도하지 않는다 — 「안 읽음」에 남아 운영자가 직접 연락할 수 있다. */
    public static final int MAX_ATTEMPTS = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "recipient_id")
    private Long id;

    @Column(name = "broadcast_id", nullable = false)
    private Long broadcastId;

    @Column(name = "thread_id", nullable = false)
    private Long threadId;

    /** SELLER(브랜드) · CREATOR(인플루언서). */
    @Enumerated(EnumType.STRING)
    @Column(name = "party", nullable = false, length = 20)
    private ParticipantType party;

    @Column(name = "message_id")
    private Long messageId;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    public static OperatorBroadcastRecipient of(Long broadcastId, Long threadId, ParticipantType party) {
        OperatorBroadcastRecipient recipient = new OperatorBroadcastRecipient();
        recipient.broadcastId = broadcastId;
        recipient.threadId = threadId;
        recipient.party = party;
        return recipient;
    }

    public boolean isUnsent() {
        return messageId == null && attempts < MAX_ATTEMPTS;
    }

    public void sent(Long messageId) {
        this.messageId = messageId;
    }

    public void failed() {
        this.attempts++;
    }
}
