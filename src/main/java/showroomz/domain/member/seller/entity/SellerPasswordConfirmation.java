package showroomz.domain.member.seller.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 판매자 비밀번호 다시 확인(68 계획 3-3 · 요청서 AI-32 ② · AI-35) — 판매자마다 한 줄. 원천세 신고 자료 엑셀 · 원천징수영수증처럼
 * 주민등록번호가 든 파일을 받기 전에 비밀번호를 다시 묻고, 맞으면 5분짜리 토큰을 준다(토큰은 해시만 저장). 5번 연속 틀리면 10분 막는다.
 */
@Entity
@Table(name = "seller_password_confirmation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SellerPasswordConfirmation {

    public static final int MAX_FAILURES = 5;

    @Id
    @Column(name = "seller_id")
    private Long sellerId;

    @Column(name = "fail_count", nullable = false)
    private int failCount;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "token_hash", columnDefinition = "char(64)")
    private String tokenHash;

    @Column(name = "token_expires_at")
    private LocalDateTime tokenExpiresAt;

    @Column(name = "modified_at", nullable = false)
    private LocalDateTime modifiedAt;

    public static SellerPasswordConfirmation of(Long sellerId, LocalDateTime now) {
        SellerPasswordConfirmation c = new SellerPasswordConfirmation();
        c.sellerId = sellerId;
        c.modifiedAt = now;
        return c;
    }

    public boolean isLocked(LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** 틀림 — 5번째면 {@code lockMinutes} 막고 횟수를 처음으로. 막혔으면 true. */
    public boolean fail(LocalDateTime now, int lockMinutes) {
        failCount++;
        modifiedAt = now;
        if (failCount >= MAX_FAILURES) {
            failCount = 0;
            lockedUntil = now.plusMinutes(lockMinutes);
            tokenHash = null;
            tokenExpiresAt = null;
            return true;
        }
        return false;
    }

    public void issue(String tokenHash, LocalDateTime expiresAt, LocalDateTime now) {
        this.failCount = 0;
        this.lockedUntil = null;
        this.tokenHash = tokenHash;
        this.tokenExpiresAt = expiresAt;
        this.modifiedAt = now;
    }

    public boolean accepts(String tokenHash, LocalDateTime now) {
        return this.tokenHash != null && this.tokenHash.equals(tokenHash)
                && tokenExpiresAt != null && tokenExpiresAt.isAfter(now);
    }
}
