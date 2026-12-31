package showroomz.api.admin.common;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberTodoQueries.Side;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 브랜드 · 인플루언서 목록의 순서와 줄 집계(1226 AF-30 · 31 · 39 · 40). 할 일은 여러 테이블에서 모으므로 DB 정렬로 낼 수 없다 — 검색에 맞는
 * 회원의 정렬 키를 모두 읽어 <b>쪽을 나누기 전에</b> 정렬하고, 본문은 그 쪽의 회원만 읽는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberListPager {

    private static final Comparator<Key> TIE = Comparator
            .comparing(Key::joinedAt, Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder()))
            .thenComparing(Key::id, Comparator.reverseOrder());

    private final AdminMemberTodoQueries queries;

    /** 정렬 키 — 목록 조건에 맞는 회원 하나. */
    public record Key(Long id, boolean withdrawn, LocalDateTime withdrawnAt, LocalDateTime joinedAt, LocalDateTime lastLoginAt,
                      String name) {
    }

    /**
     * @param ids      이 쪽의 회원 — 순서대로
     * @param total    조건에 맞는 전체 수
     * @param todos    이 쪽 회원의 할 일(없으면 키 없음)
     * @param ongoing  진행 중 공구 수
     * @param unpaid   브랜드는 미정산액 · 인플루언서는 지급 전 리워드
     */
    public record Slice(List<Long> ids, long total, Map<Long, AdminMemberTodos> todos, Map<Long, Long> ongoing,
                        Map<Long, Long> unpaid) {
    }

    public Slice slice(Side side, List<Key> keys, AdminMemberListSort sort, Pageable pageable,
                       Function<Collection<Long>, Map<Long, AdminMemberTodos>> todoReader) {
        Map<Long, AdminMemberTodos> todos = sort == AdminMemberListSort.TODO_FIRST ? todoReader.apply(null) : null;
        Map<Long, Long> ongoing = sort == AdminMemberListSort.ACTIVE_GROUP_BUYS ? queries.ongoingGroupBuys(side, null) : null;
        Map<Long, Long> unpaid = sort == AdminMemberListSort.UNSETTLED_AMOUNT ? queries.unpaidAmounts(side, null) : null;
        List<Long> ids = keys.stream().sorted(order(sort, todos, ongoing, unpaid))
                .skip(pageable.getOffset()).limit(pageable.getPageSize()).map(Key::id).toList();
        // 정렬에 쓴 것은 전체를 이미 읽었다 — 나머지는 이 쪽만 읽는다.
        return new Slice(ids, keys.size(), todos == null ? todoReader.apply(ids) : todos,
                ongoing == null ? queries.ongoingGroupBuys(side, ids) : ongoing,
                unpaid == null ? queries.unpaidAmounts(side, ids) : unpaid);
    }

    private static Comparator<Key> order(AdminMemberListSort sort, Map<Long, AdminMemberTodos> todos, Map<Long, Long> ongoing,
                                         Map<Long, Long> unpaid) {
        Comparator<Key> chosen = switch (sort) {
            case TODO_FIRST -> Comparator.comparing((Key k) -> todosOf(todos, k).rank())
                    .thenComparing(k -> todosOf(todos, k).topDueAt(), Comparator.nullsLast(Comparator.naturalOrder()));
            case ACTIVE_GROUP_BUYS -> byAmount(ongoing);
            case UNSETTLED_AMOUNT -> byAmount(unpaid);
            case LEAST_RECENT_LOGIN -> Comparator.comparing(k -> k.lastLoginAt() == null ? k.joinedAt() : k.lastLoginAt(),
                    Comparator.nullsLast(Comparator.naturalOrder()));
            case NAME -> Comparator.comparing((Key k) -> !startsWithHangul(k.name()))
                    .thenComparing(Key::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case MEMBER_NO, BRAND_NO -> Comparator.comparing(Key::id);
            case RECENT_JOINED -> TIE;
        };
        // 탈퇴는 정렬과 무관하게 맨 아래 — 그 안에서는 최근에 탈퇴한 순이다.
        Comparator<Key> withdrawnLast = Comparator.comparing(Key::withdrawn);
        Comparator<Key> recentlyWithdrawn = Comparator.comparing(Key::withdrawnAt, Comparator.nullsLast(Comparator.reverseOrder()));
        return withdrawnLast.thenComparing((a, b) -> a.withdrawn() ? recentlyWithdrawn.compare(a, b) : chosen.compare(a, b))
                .thenComparing(TIE);
    }

    private static Comparator<Key> byAmount(Map<Long, Long> amounts) {
        return Comparator.comparing((Key k) -> amounts.getOrDefault(k.id(), 0L), Comparator.reverseOrder());
    }

    private static AdminMemberTodos todosOf(Map<Long, AdminMemberTodos> todos, Key key) {
        return todos.getOrDefault(key.id(), AdminMemberTodos.NONE);
    }

    private static boolean startsWithHangul(String name) {
        return name != null && !name.isEmpty()
                && Character.UnicodeScript.of(name.codePointAt(0)) == Character.UnicodeScript.HANGUL;
    }
}
