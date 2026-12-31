package showroomz.domain.notification.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationImageKind;
import showroomz.domain.notification.type.NotificationRecipientType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.terms.type.TermsTarget;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 전 회원 알림 — 약관 · 정책 개정과 개정 취소(C11 · 1017 설계서 1-3 · 68 계획 AJ-7 · AJ-9 · AK-9). 문서의 대상 모두에게 화면 알림 한 줄을 넣는다:
 * 소비자 = 소비자 앱, 브랜드 = 파트너센터, 인플루언서 = 쇼룸 스튜디오, 전체 = 세 곳 모두. 이용 정지 중인 회원도 받고 탈퇴한 회원은 뺀다.
 * 푸시와 이메일은 보내지 않는다.
 *
 * <p>수십만 행을 엔티티로 쓰지 않고 {@code INSERT … SELECT} 로 넣는다. 한 번에 다 넣으면 잠금이 길어지므로 회원 번호 {@value #CHUNK}개 구간씩
 * 따로 커밋한다. 약관을 등록한 트랜잭션이 끝난 뒤(커밋 뒤 콜백)에 불리므로 구간마다 새 트랜잭션을 연다.
 */
@Slf4j
@Service
public class NotificationBroadcastService {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");
    private static final int CHUNK = 5_000;

    /** 받는 회원 — 알림함 종류마다 회원 번호 열과 조건. SQL 에 들어가는 글자는 모두 여기 고정된 것이다. */
    private enum Audience {
        CONSUMER(NotificationRecipientType.USER, "u.USER_ID",
                "FROM users u WHERE u.STATUS <> 'WITHDRAWN' AND u.ROLE_TYPE IN ('USER', 'CREATOR')"),
        BRAND(NotificationRecipientType.SELLER, "m.market_id",
                "FROM market m JOIN seller s ON s.seller_id = m.seller_id WHERE m.status <> 'WITHDRAWN' AND s.status = 'APPROVED'"),
        INFLUENCER(NotificationRecipientType.CREATOR, "c.creator_id", "FROM creator c WHERE c.status <> 'WITHDRAWN'");

        private final NotificationRecipientType recipientType;
        private final String idColumn;
        private final String from;

        Audience(NotificationRecipientType recipientType, String idColumn, String from) {
            this.recipientType = recipientType;
            this.idColumn = idColumn;
            this.from = from;
        }

        static List<Audience> of(TermsTarget target) {
            return switch (target) {
                case USER -> List.of(CONSUMER);
                case BRAND -> List.of(BRAND);
                case INFLUENCER -> List.of(INFLUENCER);
                case ALL -> List.of(CONSUMER, BRAND, INFLUENCER);
            };
        }
    }

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate chunkTransaction;

    public NotificationBroadcastService(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.chunkTransaction = new TransactionTemplate(transactionManager);
        this.chunkTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** 「쇼룸 스튜디오 이용약관이 01.05부터 바뀌어요」 — 제목 한 줄 */
    public int termsChanged(Long documentId, String documentName, TermsTarget target, LocalDate effectiveDate) {
        return broadcast(NotificationType.TERMS_CHANGED, documentId, documentName, target,
                documentName + subjectParticle(documentName) + " " + effectiveDate.format(MD) + "부터 바뀌어요", null);
    }

    /** 알렸던 개정의 등록 취소(68 계획 · AJ-9) — 개정 알림과 같은 수신자에게 1건. */
    public int termsChangeCanceled(Long documentId, String documentName, TermsTarget target) {
        return broadcast(NotificationType.TERMS_CHANGE_CANCELED, documentId, documentName, target,
                documentName + " 변경이 취소됐어요", "지금 약관이 그대로 이어져요");
    }

    private int broadcast(NotificationType type, Long documentId, String documentName, TermsTarget target, String title, String body) {
        int inserted = 0;
        for (Audience audience : Audience.of(target)) {
            inserted += insertAll(audience, type, documentId, documentName, title, body);
        }
        log.info("약관 알림 - type: {}, documentId: {}, 대상: {}, 수신자: {}", type, documentId, target, inserted);
        return inserted;
    }

    private int insertAll(Audience audience, NotificationType type, Long documentId, String documentName, String title, String body) {
        Long max = jdbcTemplate.queryForObject("SELECT MAX(" + audience.idColumn + ") " + audience.from, Long.class);
        if (max == null) {
            return 0;
        }
        String sql = """
                INSERT INTO notification (recipient_type, recipient_id, type, category, actor_type, title, body, emphasis,
                                          target_type, target_id, image_kind, advertising, digest_count, created_at)
                SELECT ?, %s, ?, ?, ?, ?, ?, ?, ?, ?, ?, FALSE, 1, ?
                %s AND %s > ? AND %s <= ?""".formatted(audience.idColumn, audience.from, audience.idColumn, audience.idColumn);
        LocalDateTime now = LocalDateTime.now();
        int inserted = 0;
        List<Long> failed = new ArrayList<>();
        for (long after = 0; after < max; after += CHUNK) {
            long from = after;
            try {
                Integer rows = chunkTransaction.execute(tx -> jdbcTemplate.update(sql, audience.recipientType.name(), type.name(),
                        type.getCategory(), NotificationActorType.SYSTEM.name(), title, body, documentName,
                        NotificationTargetType.TERMS.name(), documentId, NotificationImageKind.ICON.name(), now, from, from + CHUNK));
                inserted += rows == null ? 0 : rows;
            } catch (RuntimeException e) {
                failed.add(from); // 한 구간이 실패해도 나머지 회원에게는 보낸다 — 약관 등록은 이미 끝났다
                log.error("약관 알림 구간 실패 - type: {}, documentId: {}, 대상: {}, 회원 번호 {} 다음 {}개", type, documentId, audience, from, CHUNK, e);
            }
        }
        if (!failed.isEmpty()) {
            log.error("약관 알림을 받지 못한 구간 - documentId: {}, 대상: {}, 시작 번호: {}", documentId, audience, failed);
        }
        return inserted;
    }

    /** 이 · 가 — 「처리방침이」 · 「동의가」. 한글로 끝나지 않으면 「이」 */
    private static String subjectParticle(String name) {
        char last = name.charAt(name.length() - 1);
        return last >= '가' && last <= '힣' && (last - '가') % 28 == 0 ? "가" : "이";
    }
}
