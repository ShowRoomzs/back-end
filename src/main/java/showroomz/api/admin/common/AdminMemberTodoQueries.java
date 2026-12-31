package showroomz.api.admin.common;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.contract.repository.AdminContractRepository;
import showroomz.domain.member.common.repository.MemberTodoQueryRepository;
import showroomz.domain.member.common.type.MemberTodoType;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 브랜드와 인플루언서가 함께 얽힌 할 일(1226 AF-30 · 39) — 어느 쪽 회원으로 묶는지만 다르다. 처리하면 두 목록에서 같이 사라진다.
 *
 * <p>조건은 공구 관리({@code AdminGroupBuyQueuePredicate}) · 계약 관리({@code AdminContractRepository}) 큐와 같다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberTodoQueries {

    private static final String GB = "showroomz.domain.groupbuy.type.";
    private static final String CT = "showroomz.domain.contract.type.";

    private final MemberTodoQueryRepository queries;
    private final AdminDuePolicy duePolicy;

    /** 어느 쪽 회원으로 묶는가 — 공구 · 계약 · 정산 · 변경 요청 · 연결에서 그 회원의 연관 이름이 같다. */
    public enum Side {
        BRAND("market", ConnectionType.OPERATOR_MARKET, SettlementPayee.BRAND),
        CREATOR("creator", ConnectionType.OPERATOR_CREATOR, SettlementPayee.CREATOR);

        private final String path;
        private final ConnectionType channel;
        private final SettlementPayee payee;

        Side(String path, ConnectionType channel, SettlementPayee payee) {
            this.path = path;
            this.channel = channel;
            this.payee = payee;
        }

        String of(String alias) {
            return alias + "." + path + ".id";
        }
    }

    /** 공구 5종 · 계약 서명 확인 · 해지 요청 · 지급 실패 · 운영팀 채널. */
    public void addShared(AdminMemberTodos.Collector todos, Side side, Collection<Long> members, LocalDateTime now) {
        String g = side.of("g");
        count(todos, MemberTodoType.GROUP_BUY_OPEN_REVIEW, g, "g.id", "gp.submittedAt",
                "FROM GroupBuyPost gp JOIN gp.groupBuy g WHERE g.status = " + GB + "GroupBuyStatus.PREPARING "
                        + "AND gp.reviewStatus = " + GB + "GroupBuyPostReviewStatus.PENDING", members, Map.of(), duePolicy::reviewDueAt);
        for (var request : Map.of(MemberTodoType.GROUP_BUY_SUSPEND_REQUEST, "SUSPEND",
                MemberTodoType.GROUP_BUY_EARLY_CLOSE_REQUEST, "EARLY_CLOSE").entrySet()) {
            count(todos, request.getKey(), g, "g.id", "r.requestedAt",
                    "FROM GroupBuyChangeRequest r JOIN r.groupBuy g WHERE r.requestType = " + GB + "ChangeRequestType." + request.getValue()
                            + " AND r.status = " + GB + "ChangeRequestStatus.PENDING", members, Map.of(), duePolicy::reviewDueAt);
        }
        // 소명 검토의 기한은 중단 예정일이다.
        count(todos, MemberTodoType.GROUP_BUY_APPEAL_REVIEW, g, "g.id", "s.executeScheduledAt",
                "FROM GroupBuyAdminSuspension s JOIN s.groupBuy g WHERE s.status = " + GB + "AdminSuspensionStatus.NOTICED "
                        + "AND (s.appealSubmittedAt IS NOT NULL OR s.appealDeadlineAt < :now)", members, Map.of("now", now), Function.identity());
        count(todos, MemberTodoType.GROUP_BUY_POST_FIX_REVIEW, g, "g.id", "COALESCE(gp.lastEditedAt, gp.hiddenAt)",
                "FROM GroupBuyPost gp JOIN gp.groupBuy g WHERE " + HIDDEN + " AND " + FIXED, members, Map.of(), duePolicy::reviewDueAt);
        // 서명 확인의 기한은 서명 기한이다.
        count(todos, MemberTodoType.CONTRACT_SIGNATURE_CHECK, side.of("c"), "c.id", "c.signatureDeadlineAt",
                "FROM Contract c WHERE c.deletedAt IS NULL AND c.status = " + CT + "ContractStatus.SIGNING "
                        + "AND c.sanctionHoldSince IS NULL AND c.signatureDeadlineAt <= :until", members,
                Map.of("until", now.plusHours(AdminContractRepository.SIGNATURE_CHECK_HOURS)), Function.identity());
        // 해지 요청의 기한은 접수 + 3영업일과 공구 시작 중 이른 쪽 — 건마다 계산한다.
        for (Object[] row : queries.rows(side.of("c") + ", c.id, t.requestedAt, c.groupBuyStartAt", side.of("c"),
                "FROM ContractTerminationRequest t JOIN t.contract c WHERE c.deletedAt IS NULL "
                        + "AND t.status = " + CT + "ContractTerminationRequestStatus.PENDING", members, Map.of())) {
            todos.add((Long) row[0], MemberTodoType.CONTRACT_TERMINATION_REVIEW, 1, (Long) row[1],
                    duePolicy.terminationDueAt((LocalDateTime) row[2], (LocalDateTime) row[3]));
        }
        count(todos, MemberTodoType.PAYOUT_FAILED, side.of("s"), "s.id", null,
                "FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id AND p.payee = :payee "
                        + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED", members, Map.of("payee", side.payee), null);
        unreadChannel(todos, side, members);
    }

    /** 변경 요청 — 접수 + 3영업일. */
    public void addChangeRequests(AdminMemberTodos.Collector todos, Side side, MemberTodoType type, List<ChangeRequestType> types,
                                  Collection<Long> members) {
        count(todos, type, side.of("r"), "r.id", "r.requestedAt",
                "FROM ChangeRequest r WHERE r.status = showroomz.domain.changerequest.type.ChangeRequestStatus.PENDING "
                        + "AND r.type IN :types", members, Map.of("types", types), duePolicy::reviewDueAt);
    }

    /** 건수는 읽지 않은 메시지 수, 이동할 곳은 채널이다 — 소통 스레드 배지와 같은 조건. */
    private void unreadChannel(AdminMemberTodos.Collector todos, Side side, Collection<Long> members) {
        String member = side.of("c");
        List<Object[]> rows = queries.rows(member + ", t.id, m.id", member,
                "FROM Message m JOIN m.thread t JOIN t.connection c LEFT JOIN ThreadParticipant p ON p.thread = t "
                        + "AND p.participantType = showroomz.domain.message.type.ParticipantType.ADMIN AND p.participantId = :team "
                        + "WHERE c.type = :channel AND t.kind = showroomz.domain.message.type.ThreadKind.CONNECTION "
                        + "AND m.senderType <> showroomz.domain.message.type.ParticipantType.ADMIN AND m.actionable = true "
                        + "AND (p.lastReadMessageId IS NULL OR m.id > p.lastReadMessageId)", members,
                Map.of("team", showroomz.domain.message.service.MessageThreadService.OPERATOR_TEAM_PARTICIPANT_ID, "channel", side.channel));
        for (Object[] row : rows) {
            todos.add((Long) row[0], MemberTodoType.OPERATOR_THREAD_UNREAD, 1, (Long) row[1], null);
        }
    }

    /** @param due 기준 시각 → 기한. null 이면 기한 없음 */
    public <T> void count(AdminMemberTodos.Collector todos, MemberTodoType type, String member, String id, String basis, String source,
                          Collection<Long> members, Map<String, Object> params, Function<T, LocalDateTime> due) {
        for (Object[] row : queries.group(member, id, basis == null ? id : basis, source, members, params)) {
            @SuppressWarnings("unchecked") T earliest = basis == null ? null : (T) row[3];
            todos.add((Long) row[0], type, ((Number) row[1]).longValue(), (Long) row[2],
                    due == null || earliest == null ? null : due.apply(earliest));
        }
    }

    /** 회원별 값 하나 — [회원 id, 수]. */
    public Map<Long, Long> values(String select, String member, String source, Collection<Long> members, Map<String, Object> params) {
        Map<Long, Long> values = new HashMap<>();
        for (Object[] row : queries.rows(member + ", " + select, member, source, members, params)) {
            values.merge((Long) row[0], ((Number) row[1]).longValue(), Long::sum);
        }
        return values;
    }

    /** 진행 중 공구 수 — 상세 운영 현황과 같은 기준(판매 중인 상태). */
    public Map<Long, Long> ongoingGroupBuys(Side side, Collection<Long> members) {
        String member = side.of("g");
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : queries.group(member, "g.id", "g.id", "FROM GroupBuy g WHERE g.status IN :selling", members,
                Map.of("selling", showroomz.domain.groupbuy.type.GroupBuyStatus.SELLING))) {
            counts.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    /** 브랜드는 미정산액(브랜드 몫 지급 전 합), 인플루언서는 지급 전 리워드(세전) — 상세의 금액과 같은 식이다. */
    public Map<Long, Long> unpaidAmounts(Side side, Collection<Long> members) {
        return values(side == Side.BRAND ? "p.amount" : "s.rewardAmount", side.of("s"),
                "FROM SettlementPayout p, Settlement s WHERE p.settlementId = s.id AND p.payee = :payee AND p.status NOT IN :settled",
                members, Map.of("payee", side.payee, "settled", showroomz.domain.settlement.type.PayoutStatus.SETTLED));
    }

    public static LocalDateTime endOfDay(LocalDate date) {
        return KstDates.endOfDay(date);
    }

    /** 공구 게시물이 노출 중지 중이고 공구가 끝나지 않았다. */
    public static final String HIDDEN = "g.status IN (" + GB + "GroupBuyStatus.READY, " + GB + "GroupBuyStatus.IN_PROGRESS, "
            + GB + "GroupBuyStatus.SUSPENSION_SCHEDULED) AND gp.hiddenAt IS NOT NULL "
            + "AND (gp.unhiddenAt IS NULL OR gp.unhiddenAt < gp.hiddenAt)";
    /** 숨긴 뒤에 고친 판본이 있다. */
    public static final String FIXED = "EXISTS (SELECT 1 FROM GroupBuyPostRevision rv WHERE rv.groupBuyPost = gp "
            + "AND rv.revisionNo > COALESCE(gp.hiddenRevisionNo, 0))";
}
