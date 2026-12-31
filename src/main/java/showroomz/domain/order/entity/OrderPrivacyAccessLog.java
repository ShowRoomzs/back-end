package showroomz.domain.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.member.common.entity.PrivacyAccessSession;
import showroomz.domain.member.user.type.UserPrivacyAccessReason;

/** 주문 상세의 받는 사람 정보 [마스킹 해제] 1회(68 계획 · AH-21 ④) — 주문 1건 · 운영자 1명 · 10분. 규칙은 소비자 상세의 해제와 같다({@link PrivacyAccessSession}). */
@Entity
@Table(name = "order_privacy_access_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderPrivacyAccessLog implements PrivacyAccessSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "operator_id", nullable = false)
    private Long operatorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 40)
    private UserPrivacyAccessReason reason;

    @Column(name = "accessed_at", nullable = false)
    private LocalDateTime accessedAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    public static OrderPrivacyAccessLog open(Long orderId, Long operatorId, UserPrivacyAccessReason reason,
                                                  LocalDateTime now) {
        OrderPrivacyAccessLog log = new OrderPrivacyAccessLog();
        log.orderId = orderId;
        log.operatorId = operatorId;
        log.reason = reason;
        log.accessedAt = now;
        log.expiresAt = now.plus(TTL);
        return log;
    }

    @Override
    public void lock(LocalDateTime now) {
        this.lockedAt = now;
    }
}
