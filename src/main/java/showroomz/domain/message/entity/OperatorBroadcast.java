package showroomz.domain.message.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 운영팀 전체 메시지(68 계획 · AJ-52) — 보낸 뒤에는 고치거나 지우지 않는다. 본문은 여기 한 번만 있고 채널의 「공지」 카드가 이 행을 읽는다. */
@Entity
@Table(name = "operator_broadcast",
        uniqueConstraints = @UniqueConstraint(name = "uk_operator_broadcast_client_key", columnNames = "client_key"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperatorBroadcast {

    public static final int TITLE_MAX = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "broadcast_id")
    private Long id;

    @Column(name = "client_key", nullable = false, length = 64)
    private String clientKey;

    @Column(name = "title", nullable = false, length = TITLE_MAX)
    private String title;

    @Column(name = "content", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "sent_by", nullable = false)
    private Long sentBy;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    public static OperatorBroadcast of(String clientKey, String title, String content, Long operatorId, LocalDateTime now) {
        OperatorBroadcast broadcast = new OperatorBroadcast();
        broadcast.clientKey = clientKey;
        broadcast.title = title;
        broadcast.content = content;
        broadcast.sentBy = operatorId;
        broadcast.sentAt = now;
        return broadcast;
    }
}
