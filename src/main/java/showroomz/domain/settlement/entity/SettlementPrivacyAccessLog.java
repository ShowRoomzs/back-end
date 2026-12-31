package showroomz.domain.settlement.entity;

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
import showroomz.domain.member.creator.type.CreatorPrivacyAccessReason;

/** 정산 상세의 계좌번호 [마스킹 해제] 1회(AF-2) — 정산 1건 · 운영자 1명 · 10분. 규칙은 회원 상세의 해제와 같다({@link PrivacyAccessSession}). */
@Entity
@Table(name = "settlement_privacy_access_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementPrivacyAccessLog implements PrivacyAccessSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long id;

    @Column(name = "settlement_id", nullable = false)
    private Long settlementId;

    @Column(name = "operator_id", nullable = false)
    private Long operatorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 40)
    private CreatorPrivacyAccessReason reason;

    @Column(name = "accessed_at", nullable = false)
    private LocalDateTime accessedAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    public static SettlementPrivacyAccessLog open(Long settlementId, Long operatorId, CreatorPrivacyAccessReason reason,
                                                  LocalDateTime now) {
        SettlementPrivacyAccessLog log = new SettlementPrivacyAccessLog();
        log.settlementId = settlementId;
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
