package showroomz.domain.message.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.message.entity.OperatorBroadcastRecipient;
import showroomz.domain.message.type.ParticipantType;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OperatorBroadcastRecipientRepository extends JpaRepository<OperatorBroadcastRecipient, Long> {

    /**
     * 받은 쪽이 그 공지를 읽었는가 — 채널의 읽음 위치가 공지 카드까지 왔는지로 본다(AJ-54 와 같은 기준). 운영팀 채널에는 상대가 한 명이다.
     */
    String READ = "EXISTS (SELECT 1 FROM ThreadParticipant p WHERE p.thread.id = r.threadId "
            + "AND p.participantType <> showroomz.domain.message.type.ParticipantType.ADMIN AND p.lastReadMessageId >= r.messageId)";

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM OperatorBroadcastRecipient r WHERE r.id = :id")
    Optional<OperatorBroadcastRecipient> findByIdForUpdate(@Param("id") Long id);

    /** 아직 보내지 않은 것 — 번호 커서로 앞으로만 간다(실패한 행을 같은 회차에 다시 집지 않는다). */
    @Query("SELECT r.id FROM OperatorBroadcastRecipient r WHERE r.broadcastId = :broadcastId AND r.messageId IS NULL "
            + "AND r.attempts < :maxAttempts AND r.id > :afterId ORDER BY r.id ASC")
    List<Long> findUnsentIds(@Param("broadcastId") Long broadcastId, @Param("maxAttempts") int maxAttempts,
                             @Param("afterId") Long afterId, Pageable pageable);

    /** 보내다 멈춘 전체 메시지 — 서버가 다시 시작됐거나 일부가 실패했다. */
    @Query("SELECT DISTINCT r.broadcastId FROM OperatorBroadcastRecipient r, OperatorBroadcast b WHERE b.id = r.broadcastId "
            + "AND r.messageId IS NULL AND r.attempts < :maxAttempts AND b.sentAt < :sentBefore")
    List<Long> findUnfinishedBroadcastIds(@Param("maxAttempts") int maxAttempts, @Param("sentBefore") LocalDateTime sentBefore);

    /** (전체 메시지, 받은 쪽, 읽음) 마다 몇 곳인가. */
    @Query("SELECT r.broadcastId AS broadcastId, r.party AS party, COUNT(r) AS total, "
            + "SUM(CASE WHEN " + READ + " THEN 1 ELSE 0 END) AS readCount "
            + "FROM OperatorBroadcastRecipient r WHERE r.broadcastId IN :broadcastIds GROUP BY r.broadcastId, r.party")
    List<Count> countByBroadcastIds(@Param("broadcastIds") Collection<Long> broadcastIds);

    interface Count {
        Long getBroadcastId();

        ParticipantType getParty();

        long getTotal();

        long getReadCount();
    }

    /** 받은 곳의 이름 · 담당자 · 휴대폰과 읽음 — 읽지 않은 곳에 직접 연락할 때 본다. */
    @Query("SELECT r.threadId AS threadId, r.party AS party, "
            + "CASE WHEN m.id IS NOT NULL THEN m.marketName ELSE cr.showroomName END AS name, "
            + "CASE WHEN m.id IS NOT NULL THEN s.name ELSE u.name END AS personName, "
            + "CASE WHEN m.id IS NOT NULL THEN s.phoneNumber ELSE u.phoneNumber END AS phoneNumber, "
            + "CASE WHEN " + READ + " THEN true ELSE false END AS readYn "
            + "FROM OperatorBroadcastRecipient r JOIN MessageThread t ON t.id = r.threadId JOIN t.connection c "
            + "LEFT JOIN c.market m LEFT JOIN m.seller s LEFT JOIN c.creator cr LEFT JOIN cr.user u "
            + "WHERE r.broadcastId = :broadcastId")
    List<Row> findRows(@Param("broadcastId") Long broadcastId);

    interface Row {
        Long getThreadId();

        ParticipantType getParty();

        String getName();

        String getPersonName();

        String getPhoneNumber();

        boolean getReadYn();
    }
}
