package showroomz.global.privacy;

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
import org.hibernate.annotations.Immutable;

/**
 * 운영자의 개인정보 접근 기록 1행(AF-42) — 누가 · 언제 · 어디서(IP) · 누구의 정보를 · 무엇을 했는지. 고치거나 지우는 길이 없고(리포지토리에 저장만
 * 있다) 최소 2년 보관이라 파기 배치도 두지 않는다.
 */
@Entity
@Immutable
@Table(name = "admin_privacy_access_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminPrivacyAccessLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long id;

    @Column(name = "operator_id", nullable = false)
    private Long operatorId;

    @Column(name = "accessed_at", nullable = false)
    private LocalDateTime accessedAt;

    @Column(name = "ip", length = 64)
    private String ip;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 16)
    private PrivacyAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 32)
    private PrivacyTarget targetType;

    /** 쉼표로 이은 id — 목록은 그 쪽에 나온 줄 전부. */
    @Column(name = "target_ids", columnDefinition = "TEXT")
    private String targetIds;

    @Column(name = "http_method", nullable = false, length = 8)
    private String httpMethod;

    @Column(name = "request_path", nullable = false, length = 255)
    private String requestPath;

    public static AdminPrivacyAccessLog of(Long operatorId, LocalDateTime accessedAt, String ip, PrivacyAction action,
                                           PrivacyTarget targetType, String targetIds, String httpMethod, String requestPath) {
        AdminPrivacyAccessLog log = new AdminPrivacyAccessLog();
        log.operatorId = operatorId;
        log.accessedAt = accessedAt;
        log.ip = cut(ip, 64);
        log.action = action;
        log.targetType = targetType;
        log.targetIds = targetIds;
        log.httpMethod = httpMethod;
        log.requestPath = cut(requestPath, 255);
        return log;
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
