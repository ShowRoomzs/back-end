package showroomz.domain.message.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.message.entity.ThreadViewLog;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ThreadViewLogRepository extends JpaRepository<ThreadViewLog, Long> {

    /** 지금 읽을 수 있는 열람 — 이 운영자가 이 스레드를 연 것 중 만료 전. */
    Optional<ThreadViewLog> findFirstByOperatorIdAndThreadIdAndExpiresAtAfterOrderByIdDesc(Long operatorId, Long threadId,
                                                                                            LocalDateTime now);

    /** [스레드 닫기] — 기록은 두고 읽기만 막는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ThreadViewLog l SET l.expiresAt = :now WHERE l.operatorId = :operatorId AND l.threadId = :threadId AND l.expiresAt > :now")
    int close(@Param("operatorId") Long operatorId, @Param("threadId") Long threadId, @Param("now") LocalDateTime now);

    /** 스레드를 본 기록 — 최근 순. */
    List<ThreadViewLog> findByThreadIdOrderByIdDesc(Long threadId);

    /** 스레드마다 마지막 열람. */
    @Query("SELECT l FROM ThreadViewLog l WHERE l.id IN (SELECT MAX(x.id) FROM ThreadViewLog x WHERE x.threadId IN :threadIds GROUP BY x.threadId)")
    List<ThreadViewLog> findLatestOf(@Param("threadIds") Collection<Long> threadIds);

    /** 「최근에 본 스레드」 — 대화가 지워진 스레드는 뺀다. */
    @Query("SELECT l.threadId FROM ThreadViewLog l, MessageThread t WHERE t.id = l.threadId AND t.purgedAt IS NULL "
            + "GROUP BY l.threadId ORDER BY MAX(l.id) DESC")
    List<Long> findRecentlyViewedThreadIds(Pageable pageable);
}
