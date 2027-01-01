package showroomz.api.admin.thread.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.thread.dto.AdminThreadDto.PairThreadItem;
import showroomz.api.common.attachment.service.MessageThreadRetentionPurgeService;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.entity.ThreadViewLog;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.repository.ThreadViewLogRepository;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 「이슈 · 스레드」의 「스레드」 구분(68 계획 · AJ-56) — 찾는 조건이 없으면 최근에 본 스레드만 준다. 전체 목록은 내려 주지 않는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminPairThreadQueryService {

    /** 「최근에 본 스레드」에 보이는 수 */
    static final int RECENT_LIMIT = 20;

    private final MessageThreadRepository threads;
    private final ThreadViewLogRepository viewLogs;
    private final ContractRepository contracts;
    private final AdminOperatorResolver operators;

    /** @param marketId · creatorId 다른 화면에서 회원이나 두 사람을 정해 들어올 때. 검색어와 함께면 모두 만족하는 것 */
    public PageResponse<PairThreadItem> list(String keyword, Long marketId, Long creatorId, PagingRequest paging) {
        String term = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim() + "%";
        if (term == null && marketId == null && creatorId == null) {
            return PageResponse.of(recent());
        }
        Pageable pageable = paging.toPageable(Sort.unsorted());
        Page<MessageThread> page = threads.searchPairThreads(term, marketId, creatorId, pageable);
        return PageResponse.of(new PageImpl<>(items(page.getContent()), pageable, page.getTotalElements()));
    }

    private Page<PairThreadItem> recent() {
        List<Long> ids = viewLogs.findRecentlyViewedThreadIds(PageRequest.of(0, RECENT_LIMIT));
        Map<Long, MessageThread> byId = ids.isEmpty() ? Map.of() : threads.findPairsByIdIn(ids).stream()
                .collect(Collectors.toMap(MessageThread::getId, Function.identity()));
        List<PairThreadItem> items = items(ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList());
        return new PageImpl<>(items, PageRequest.of(0, RECENT_LIMIT), items.size());
    }

    private List<PairThreadItem> items(List<MessageThread> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(MessageThread::getId).toList();
        Map<Long, ThreadViewLog> latest = viewLogs.findLatestOf(ids).stream()
                .collect(Collectors.toMap(ThreadViewLog::getThreadId, Function.identity()));
        Map<Long, String> names = operators.namesOf(latest.values().stream().map(ThreadViewLog::getOperatorId).distinct().toList());
        Map<String, List<String>> titles = ongoingTitles(rows);
        return rows.stream().map(thread -> {
            Connection c = thread.getConnection();
            boolean disconnected = c.getStatus() == ConnectionStatus.DISCONNECTED;
            ThreadViewLog view = latest.get(thread.getId());
            return new PairThreadItem(thread.getId(), c.getMarket().getId(), c.getMarket().getMarketName(), c.getCreator().getId(),
                    c.getCreator().getShowroomName(), titles.getOrDefault(key(c.getMarket().getId(), c.getCreator().getId()), List.of()),
                    !disconnected, disconnected ? c.getDisconnectedAt() : null,
                    disconnected && c.getDisconnectedAt() != null ? MessageThreadRetentionPurgeService.deletesOn(c.getDisconnectedAt()) : null,
                    view == null ? null : AdminThreadViewService.toView(view, names));
        }).toList();
    }

    /** 두 사람의 진행 중인 공구 이름 — 계약 번호 순. 쌍마다 따로 묻지 않는다. */
    private Map<String, List<String>> ongoingTitles(List<MessageThread> rows) {
        Map<String, List<String>> titles = new HashMap<>();
        List<Object[]> found = new ArrayList<>(contracts.findOngoingTitles(
                rows.stream().map(t -> t.getConnection().getMarket().getId()).distinct().toList(),
                rows.stream().map(t -> t.getConnection().getCreator().getId()).distinct().toList()));
        found.sort(Comparator.comparing(row -> (Long) row[3]));
        for (Object[] row : found) {
            titles.computeIfAbsent(key((Long) row[0], (Long) row[1]), k -> new ArrayList<>()).add((String) row[2]);
        }
        return titles;
    }

    private static String key(Long marketId, Long creatorId) {
        return marketId + ":" + creatorId;
    }
}
