package showroomz.api.admin.common;

import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.member.common.type.MemberTodoType;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 회원의 할 일 전부 — 급한 순(기한 있는 운영팀 할 일은 기한이 이른 순 → 기한 없는 운영팀 할 일 → 회원이 할 일). 맨 앞 하나가 목록의
 * 대표 할 일이고 「확인할 일 먼저」 정렬의 키다(1226 AF-31).
 */
public record AdminMemberTodos(List<Item> items) {

    public static final AdminMemberTodos NONE = new AdminMemberTodos(List.of());

    private static final Comparator<Item> URGENCY = Comparator.comparing((Item i) -> !i.type().isOperator())
            .thenComparing(Item::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Item::type);

    /** @param firstId 건 id 중 가장 작은 것 — 1건이면 그 건 */
    public record Item(MemberTodoType type, long count, LocalDateTime dueAt, boolean overdue, Long firstId) {
    }

    /** 「확인할 일 먼저」 순서 — 작을수록 앞이다. 기한이 지난 일과 남은 일은 기한 순서로 저절로 갈린다. */
    public int rank() {
        if (items.isEmpty()) {
            return 4;
        }
        Item top = items.getFirst();
        if (!top.type().isOperator()) {
            return 3;
        }
        if (top.dueAt() != null) {
            return 0;
        }
        return top.type() == MemberTodoType.PAYOUT_FAILED ? 1 : 2;
    }

    public LocalDateTime topDueAt() {
        return items.isEmpty() ? null : items.getFirst().dueAt();
    }

    /** 대표 할 일을 뺀 나머지의 건수 합 — 「외 N건」. */
    public long otherCount() {
        return items.stream().skip(1).mapToLong(Item::count).sum();
    }

    public AdminMemberTodo top(String memberParam, Long memberId) {
        return items.isEmpty() ? null : toDto(items.getFirst(), memberParam, memberId);
    }

    public List<AdminMemberTodo> all(String memberParam, Long memberId) {
        return items.stream().map(item -> toDto(item, memberParam, memberId)).toList();
    }

    private static AdminMemberTodo toDto(Item item, String memberParam, Long memberId) {
        MemberTodoType type = item.type();
        boolean thread = type == MemberTodoType.OPERATOR_THREAD_UNREAD;
        boolean self = "MEMBER".equals(type.getTarget());
        Map<String, String> query = new LinkedHashMap<>(type.getQuery());
        if (!thread && !self) {
            // 게시물 목록은 쇼룸(= 인플루언서)으로 거른다.
            query.put("POSTS".equals(type.getTarget()) ? "showroomId" : memberParam, String.valueOf(memberId));
        }
        Long targetId = self ? memberId : thread || item.count() == 1 ? item.firstId() : null;
        return new AdminMemberTodo(type.name(), type.getLabel(), type.isOperator() ? "OPERATOR" : "MEMBER", type.getTone(), item.count(),
                item.dueAt(), item.overdue(), type.getTarget(), targetId, query, thread ? item.firstId() : null);
    }

    /** 종류별 집계를 회원별로 모은다. */
    public static final class Collector {

        private final LocalDateTime now;
        private final Map<Long, List<Item>> byMember = new HashMap<>();

        public Collector(LocalDateTime now) {
            this.now = now;
        }

        /** 같은 종류가 이미 있으면 합친다 — 건마다 더하는 종류도 이 메서드 하나로 모은다. */
        public void add(Long memberId, MemberTodoType type, long count, Long firstId, LocalDateTime dueAt) {
            if (memberId == null || count <= 0) {
                return;
            }
            List<Item> items = byMember.computeIfAbsent(memberId, key -> new ArrayList<>());
            for (int i = 0; i < items.size(); i++) {
                Item same = items.get(i);
                if (same.type() == type) {
                    LocalDateTime due = same.dueAt() == null || dueAt != null && dueAt.isBefore(same.dueAt()) ? dueAt : same.dueAt();
                    items.set(i, new Item(type, same.count() + count, due, AdminDuePolicy.isOverdue(due, now), same.firstId()));
                    return;
                }
            }
            items.add(new Item(type, count, dueAt, AdminDuePolicy.isOverdue(dueAt, now), firstId));
        }

        public Map<Long, AdminMemberTodos> collect() {
            Map<Long, AdminMemberTodos> result = new HashMap<>();
            byMember.forEach((id, items) -> result.put(id, new AdminMemberTodos(items.stream().sorted(URGENCY).toList())));
            return result;
        }
    }
}
