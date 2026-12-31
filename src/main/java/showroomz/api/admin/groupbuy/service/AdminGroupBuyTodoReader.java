package showroomz.api.admin.groupbuy.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.AdminGroupBuyQueue;
import showroomz.domain.groupbuy.type.ChangeRequestType;
import showroomz.domain.metrics.repository.AdminOperationsQueryRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * 공구 관리 「처리할 일」(68 계획 3-13 · AG-27) — 오픈 승인 · 의견 검토 · 중단 요청 · 조기 마감 요청 · 게시물 수정 확인. 조건은 조치
 * 큐({@code AdminGroupBuyQueuePredicate}) · 어드민 홈과 같아 줄 수가 왼쪽 메뉴 숫자와 같다. 한 공구에 일이 둘이면 두 줄이다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminGroupBuyTodoReader {

    private final AdminOperationsQueryRepository opsRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final AdminDuePolicy duePolicy;

    /** @param dueAt 오픈 승인 · 요청 · 수정 확인은 접수 + 3영업일, 의견 검토는 예고한 중단 시각 */
    public record Row(GroupBuy groupBuy, AdminGroupBuyQueue kind, LocalDateTime dueAt) {
    }

    private record Found(Long groupBuyId, AdminGroupBuyQueue kind, LocalDateTime dueAt) {
    }

    /** 기한이 이른 순. @param keyword 공구명 · 공구번호 · 브랜드명 · 인플루언서명 일부 — null 이면 전부 */
    public List<Row> read(String keyword, LocalDateTime now) {
        List<Found> found = new ArrayList<>();
        collect(found, AdminGroupBuyQueue.OPEN_REVIEW, opsRepository.findOpenReviews(), duePolicy::reviewDueAt);
        collect(found, AdminGroupBuyQueue.SUSPEND_REQUEST,
                opsRepository.findPendingGroupBuyChangeRequests(ChangeRequestType.SUSPEND), duePolicy::reviewDueAt);
        collect(found, AdminGroupBuyQueue.EARLY_CLOSE_REQUEST,
                opsRepository.findPendingGroupBuyChangeRequests(ChangeRequestType.EARLY_CLOSE), duePolicy::reviewDueAt);
        collect(found, AdminGroupBuyQueue.POST_FIX_REVIEW, opsRepository.findHiddenPostFixes(), duePolicy::reviewDueAt);
        collect(found, AdminGroupBuyQueue.APPEAL_REVIEW, opsRepository.findAppealReviews(now), UnaryOperator.identity());
        if (found.isEmpty()) {
            return List.of();
        }
        Map<Long, GroupBuy> groupBuys = groupBuyRepository
                .findAllWithPartiesByIdIn(found.stream().map(Found::groupBuyId).distinct().toList()).stream()
                .collect(Collectors.toMap(GroupBuy::getId, Function.identity()));
        return found.stream()
                .filter(f -> groupBuys.containsKey(f.groupBuyId()))
                .map(f -> new Row(groupBuys.get(f.groupBuyId()), f.kind(), f.dueAt()))
                .filter(row -> matches(row.groupBuy(), keyword))
                .sorted(Comparator.comparing(Row::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(row -> row.groupBuy().getId()).thenComparing(Row::kind))
                .toList();
    }

    /** @param source [공구 id, 공구명, 기준 시각, …] */
    private static void collect(List<Found> found, AdminGroupBuyQueue kind, List<Object[]> source,
                                UnaryOperator<LocalDateTime> dueAt) {
        source.forEach(row -> found.add(new Found((Long) row[0], kind, dueAt.apply((LocalDateTime) row[2]))));
    }

    private static boolean matches(GroupBuy groupBuy, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        String term = keyword.trim().toLowerCase(Locale.ROOT);
        return contains(groupBuy.getContract().getTitle(), term) || contains(groupBuy.getGroupBuyNumber(), term)
                || contains(groupBuy.getMarket().getMarketName(), term)
                || contains(groupBuy.getCreator().getShowroomName(), term);
    }

    private static boolean contains(String value, String term) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(term);
    }
}
