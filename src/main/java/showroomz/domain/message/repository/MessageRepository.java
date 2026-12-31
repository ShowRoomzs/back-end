package showroomz.domain.message.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.type.ParticipantType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {

    Optional<Message> findByThreadAndClientMessageId(MessageThread thread, String clientMessageId);

    /** §3-4 커서 페이징 — 최신순, cursor 미지정(첫 페이지). */
    List<Message> findByThreadOrderByIdDesc(MessageThread thread, Pageable pageable);

    /** §3-4 커서 페이징 — cursor(직전 페이지 마지막 id)보다 작은 것만. */
    List<Message> findByThreadAndIdLessThanOrderByIdDesc(MessageThread thread, Long cursor, Pageable pageable);

    Optional<Message> findTopByThreadOrderByIdDesc(MessageThread thread);

    @Query("SELECT m FROM Message m JOIN FETCH m.thread WHERE m.targetType = :targetType AND m.targetId = :targetId "
            + "AND m.requestType IN :types AND m.requestCompletedAt IS NULL")
    List<Message> findOpenRequestsByTarget(@Param("targetType") showroomz.domain.message.type.MessageTargetType targetType,
                                           @Param("targetId") Long targetId,
                                           @Param("types") Collection<showroomz.domain.message.type.MessageRequestType> types);

    @Query("SELECT m FROM Message m JOIN FETCH m.thread WHERE m.thread.id IN :threadIds AND m.requestType IS NOT NULL "
            + "AND m.requestCompletedAt IS NULL ORDER BY m.id ASC")
    List<Message> findOpenRequests(@Param("threadIds") Collection<Long> threadIds);

    default List<Message> findOpenRequestsInThread(Long threadId) {
        return findOpenRequests(List.of(threadId));
    }

    /** 답하려는 요청 · 카드를 잠근다 — 운영자 둘이 같은 요청에 동시에 답하지 못한다. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Message m WHERE m.id = :messageId AND m.thread.id = :threadId")
    Optional<Message> findInThreadForUpdate(@Param("messageId") Long messageId, @Param("threadId") Long threadId);

    /** 사람이 쓴 글이 그 뒤에 있는가 — 자동 카드 · 자동 안내는 보지 않는다. */
    @Query("SELECT COUNT(m) > 0 FROM Message m WHERE m.thread.id = :threadId AND m.id > :messageId AND m.autoNotice = false "
            + "AND m.messageType = showroomz.domain.message.type.MessageType.TEXT")
    boolean existsHumanMessageAfter(@Param("threadId") Long threadId, @Param("messageId") Long messageId);

    /** [확인 취소] — 그때 확인으로 완료한 요청만 다시 연다. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE Message m SET m.requestCompletedAt = NULL, m.requestCompletedBy = NULL, m.requestCompletion = NULL "
            + "WHERE m.thread.id = :threadId AND m.requestCompletedAt = :confirmedAt "
            + "AND m.requestCompletion = showroomz.domain.message.type.MessageRequestCompletion.CONFIRMED")
    int reopenConfirmedRequests(@Param("threadId") Long threadId, @Param("confirmedAt") java.time.LocalDateTime confirmedAt);

    /** 참조 객체의 카드 — 직권 중단 통지 카드 등(1021 설계서 2-3). */
    Optional<Message> findFirstByThread_IdAndRefTypeAndRefIdOrderByIdAsc(Long threadId,
            showroomz.domain.message.type.MessageRefType refType, Long refId);

    /** 카드 뒤에 그 당사자가 남긴 메시지 수 — 「의견 N건」. */
    @org.springframework.data.jpa.repository.Query("SELECT COUNT(m) FROM Message m WHERE m.thread.id = :threadId "
            + "AND m.id > :afterId AND m.senderType = :senderType")
    long countAfter(@org.springframework.data.repository.query.Param("threadId") Long threadId,
                    @org.springframework.data.repository.query.Param("afterId") Long afterId,
                    @org.springframework.data.repository.query.Param("senderType")
                    showroomz.domain.message.type.ParticipantType senderType);

    /**
     * 여러 스레드의 안 읽은 수를 <b>한 쿼리로</b> 집계한다 — 배지(`/connections/summary`)는 30~60초
     * 폴링 대상(§0)이고 목록도 매 진입마다 불리므로, 스레드당 쿼리를 도는 방식은 스레드 수만큼 비용이 는다.
     *
     * <p>읽음 위치는 `ThreadParticipant`를 애드혹 조인으로 붙여 판정한다 — 참가자 행이 아직 없으면
     * (한 번도 읽지 않은 스레드) `lastReadMessageId`가 null이라 전체가 안 읽은 수가 된다.
     *
     * <p><b>본인이 보낸 메시지는 제외</b>한다. 전송 API는 읽음 처리를 하지 않으므로 이 조건이 없으면
     * 자기가 보낸 메시지가 자기 배지를 올린다.
     *
     * <p>스레드는 LEFT JOIN이라 안 읽은 메시지가 없는 스레드도 count 0으로 한 행 돌아온다.
     */
    @Query("SELECT t.id, COUNT(m.id) FROM MessageThread t " +
           "LEFT JOIN ThreadParticipant p ON p.thread = t " +
           "    AND p.participantType = :participantType AND p.participantId = :participantId " +
           "LEFT JOIN Message m ON m.thread = t " +
           "    AND (p.lastReadMessageId IS NULL OR m.id > p.lastReadMessageId) AND m.actionable = true " +
           "    AND (m.actionableFor IS NULL OR m.actionableFor = :participantType) " +
           "    AND NOT (m.senderType = :participantType AND m.senderId = :participantId) " +
           "WHERE t.id IN :threadIds " +
           "GROUP BY t.id")
    List<Object[]> countUnreadByThreadIds(@Param("threadIds") List<Long> threadIds,
                                           @Param("participantType") ParticipantType participantType,
                                           @Param("participantId") Long participantId);

    /**
     * 운영팀 기준 안 읽은 수(36 설계 3-3) — 읽음 위치는 팀 공용 1행({@code ADMIN} · {@code teamParticipantId})이고
     * 운영팀이 보낸 메시지는 어느 운영자의 것이든 세지 않는다.
     */
    @Query("SELECT t.id, COUNT(m.id) FROM MessageThread t " +
           "LEFT JOIN ThreadParticipant p ON p.thread = t " +
           "    AND p.participantType = showroomz.domain.message.type.ParticipantType.ADMIN " +
           "    AND p.participantId = :teamParticipantId " +
           "LEFT JOIN Message m ON m.thread = t " +
           "    AND (p.lastReadMessageId IS NULL OR m.id > p.lastReadMessageId) AND m.actionable = true " +
           "    AND m.senderType <> showroomz.domain.message.type.ParticipantType.ADMIN " +
           "WHERE t.id IN :threadIds " +
           "GROUP BY t.id")
    List<Object[]> countUnreadForOperatorTeam(@Param("threadIds") List<Long> threadIds,
                                              @Param("teamParticipantId") Long teamParticipantId);

    /** 탭 배지 — 운영팀 채널 전체의 팀 기준 안 읽은 수를 연결 타입별로 한 쿼리에 합친다(36 설계 3-2). */
    @Query("SELECT c.type, COUNT(m.id) FROM Message m JOIN m.thread t JOIN t.connection c " +
           "LEFT JOIN ThreadParticipant p ON p.thread = t " +
           "    AND p.participantType = showroomz.domain.message.type.ParticipantType.ADMIN " +
           "    AND p.participantId = :teamParticipantId " +
           "WHERE c.type IN :types " +
           "AND t.kind = showroomz.domain.message.type.ThreadKind.CONNECTION " +
           "AND m.senderType <> showroomz.domain.message.type.ParticipantType.ADMIN " +
           "AND (p.lastReadMessageId IS NULL OR m.id > p.lastReadMessageId) AND m.actionable = true " +
           "GROUP BY c.type")
    List<Object[]> sumUnreadForOperatorTeamByConnectionType(@Param("types") Collection<ConnectionType> types,
                                                            @Param("teamParticipantId") Long teamParticipantId);

    /** 브랜드 운영팀 채널에 붙은 이 공구의 직권 중단 통지 카드 — 최신순. 알림이 카드 위치로 데려간다(22 알림 N6). */
    @Query("SELECT m FROM Message m JOIN FETCH m.thread t JOIN t.connection c "
            + "WHERE c.type = showroomz.domain.connection.type.ConnectionType.OPERATOR_MARKET AND c.market.id = :marketId "
            + "AND m.refType = showroomz.domain.message.type.MessageRefType.GROUP_BUY_ADMIN_SUSPENSION "
            + "AND m.refId IN (SELECT s.id FROM GroupBuyAdminSuspension s WHERE s.groupBuy.id = :groupBuyId) "
            + "ORDER BY m.id DESC")
    List<Message> findSuspensionNoticeCards(@Param("marketId") Long marketId, @Param("groupBuyId") Long groupBuyId);

    /** 보존 기간 경과 파기(연결 해제 + 1년) — 스레드의 메시지 전부. 첨부를 먼저 지운 뒤 부른다(FK). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("DELETE FROM Message m WHERE m.thread.id = :threadId")
    int deleteByThreadId(@org.springframework.data.repository.query.Param("threadId") Long threadId);
}
