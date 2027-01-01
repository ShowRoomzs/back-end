package showroomz.domain.message.entity;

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
import showroomz.domain.message.type.ThreadViewReason;

import java.time.LocalDateTime;

/**
 * 운영자가 브랜드 · 인플루언서 스레드를 연 기록(68 계획 · AJ-48) — 1행 = 열람 1번. 만료 전에는 그 운영자가 그 스레드의 메시지와 첨부를 읽을 수
 * 있다. 기록은 지우지 않는다(2년 이상 보관).
 */
@Entity
@Table(name = "thread_view_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ThreadViewLog {

    /** 한 번 열면 읽을 수 있는 시간 — 개인정보 해제 세션과 같다. */
    public static final int SESSION_MINUTES = 10;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long id;

    @Column(name = "thread_id", nullable = false)
    private Long threadId;

    @Column(name = "operator_id", nullable = false)
    private Long operatorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 40)
    private ThreadViewReason reason;

    @Column(name = "viewed_at", nullable = false)
    private LocalDateTime viewedAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    public static ThreadViewLog open(Long threadId, Long operatorId, ThreadViewReason reason, LocalDateTime now, String ipAddress) {
        ThreadViewLog log = new ThreadViewLog();
        log.threadId = threadId;
        log.operatorId = operatorId;
        log.reason = reason;
        log.viewedAt = now;
        log.expiresAt = now.plusMinutes(SESSION_MINUTES);
        log.ipAddress = ipAddress;
        return log;
    }
}
