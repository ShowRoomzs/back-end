package showroomz.api.admin.metrics.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.metrics.service.MetricsSource.Followers;
import showroomz.api.admin.metrics.service.MetricsSource.Result;
import showroomz.api.admin.metrics.service.MetricsSource.Task;
import showroomz.api.admin.metrics.type.MetricsTaskKind;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.service.ContractUnitRewards;
import showroomz.domain.metrics.repository.MetricsQueryRepository;
import showroomz.domain.metrics.repository.MetricsQueryRepository.ClaimLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Event;
import showroomz.domain.metrics.repository.MetricsQueryRepository.GroupBuyLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.PaidLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.TaskSource;
import showroomz.domain.metrics.repository.MetricsQueryRepository.VariantSold;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 운영 지표 원천 읽기(68 계획 3-12) — 구간 하나를 한 트랜잭션에서 읽는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MetricsSourceLoader {

    /** 이 이상 걸리면 WARN 으로 단계별 소요를 남긴다(58 계획 1-1). */
    static final long SLOW_LOG_MILLIS = 3_000;

    private final MetricsQueryRepository repository;
    private final BusinessCalendar businessCalendar;
    private final AdminDuePolicy duePolicy;

    @Transactional(readOnly = true)
    public MetricsSource load(LocalDateTime from, LocalDateTime to) {
        Map<String, Long> elapsed = new LinkedHashMap<>();
        List<PaidLine> lines = timed(elapsed, "paid", () -> repository.paidLines(from, to));
        List<Event> deliveries = timed(elapsed, "deliveries", () -> repository.deliveries(from, to));
        List<ClaimLine> claims = timed(elapsed, "claims", () -> repository.claims(from, to));
        Set<Long> touched = new HashSet<>();
        lines.forEach(l -> touched.add(l.groupBuyId()));
        deliveries.forEach(d -> touched.add(d.id()));
        claims.forEach(c -> touched.add(c.groupBuyId()));
        Map<Long, GroupBuyLine> groupBuys = timed(elapsed, "groupBuys", () -> repository.groupBuys(from, to, touched)).stream()
                .collect(Collectors.toMap(GroupBuyLine::id, g -> g, (a, b) -> a, LinkedHashMap::new));
        Set<Long> creators = lines.stream().map(PaidLine::creatorId).collect(Collectors.toSet());
        Set<Long> buyers = lines.stream().map(PaidLine::userId).collect(Collectors.toSet());
        Map<Long, List<LocalDateTime>> openedAt = timed(elapsed, "opened", () -> times(repository.openedTimes(to)));
        Map<Long, List<LocalDateTime>> establishedAt = timed(elapsed, "contracts",
                () -> times(repository.establishedContracts(to)));
        Map<Long, List<LocalDateTime>> paidAt = timed(elapsed, "buyers", () -> times(repository.paidTimes(buyers, to)));
        Map<String, LocalDateTime> follows = timed(elapsed, "follows", () -> repository.firstFollows(creators, buyers));
        List<Task> tasks = timed(elapsed, "tasks", () -> tasks(from, to));
        Map<Long, Result> results = timed(elapsed, "results",
                () -> results(groupBuys.values().stream().filter(g -> g.endedDuring(from, to)).toList()));

        Map<Long, String> brandNames = new HashMap<>(repository.marketNames(establishedAt.keySet()));
        Map<Long, String> creatorNames = new HashMap<>();
        groupBuys.values().forEach(g -> {
            brandNames.putIfAbsent(g.marketId(), g.brandName());
            creatorNames.putIfAbsent(g.creatorId(), g.creatorName());
        });
        MetricsSource source = new MetricsSource(from, to, lines, deliveries, claims, groupBuys, openedAt, establishedAt,
                paidAt, follows, repository.signups(from, to), repository.approvedOnboarding(from, to), tasks, results,
                brandNames, creatorNames, new Followers(repository::followersAt));

        long total = elapsed.values().stream().mapToLong(Long::longValue).sum();
        if (total >= SLOW_LOG_MILLIS) {
            log.warn("[운영 지표] 원천 읽기 지연 {}ms · 기간 {} ~ {} · 단계 {}", total, from, to, elapsed);
        } else {
            log.debug("[운영 지표] 원천 읽기 {}ms · 기간 {} ~ {} · 단계 {}", total, from, to, elapsed);
        }
        return source;
    }

    private static <T> T timed(Map<String, Long> elapsed, String step, Supplier<T> body) {
        long started = System.nanoTime();
        T value = body.get();
        elapsed.put(step, (System.nanoTime() - started) / 1_000_000);
        return value;
    }

    private static Map<Long, List<LocalDateTime>> times(List<Event> events) {
        return events.stream().collect(Collectors.groupingBy(Event::id, Collectors.mapping(Event::at, Collectors.toList())));
    }

    // ------------------------------------------------------------------ 기한 안에 처리

    private List<Task> tasks(LocalDateTime from, LocalDateTime to) {
        List<Task> tasks = new ArrayList<>();
        for (MetricsTaskKind kind : MetricsTaskKind.values()) {
            for (TaskSource source : kind.getSources()) {
                for (Object[] row : repository.handledTasks(source, from, to)) {
                    LocalDateTime receivedAt = (LocalDateTime) row[0];
                    LocalDateTime handledAt = (LocalDateTime) row[1];
                    if (receivedAt == null) {
                        continue; // 접수 시각이 남지 않은 옛 자료는 기한을 잴 수 없다
                    }
                    tasks.add(new Task(kind, receivedAt, handledAt,
                            AdminDuePolicy.isOverdue(dueAt(source, receivedAt, row[2]), handledAt),
                            businessCalendar.businessDaysBetween(KstDates.toKstDate(receivedAt), KstDates.toKstDate(handledAt))));
                }
            }
        }
        return tasks;
    }

    private LocalDateTime dueAt(TaskSource source, LocalDateTime receivedAt, Object extra) {
        return switch (source) {
            case INQUIRY -> duePolicy.inquiryDueAt(receivedAt, extra != null);
            case CONTRACT_TERMINATION -> duePolicy.terminationDueAt(receivedAt, (LocalDateTime) extra);
            default -> duePolicy.reviewDueAt(receivedAt);
        };
    }

    // ------------------------------------------------------------------ 종료된 공구의 결과

    private Map<Long, Result> results(List<GroupBuyLine> ended) {
        List<Long> ids = ended.stream().map(GroupBuyLine::id).toList();
        Map<Long, Long> sold = repository.soldQuantityByGroupBuy(ids);
        Map<Long, Long> gross = repository.grossByGroupBuy(ids);
        Map<Long, List<ContractItem>> items = repository.contractItemsByGroupBuy(ids);
        Map<Long, Long> rewards = repository.rewardByGroupBuy(ids);
        Map<Long, List<VariantSold>> soldByVariant = repository.soldByVariant(ids.stream().filter(id -> !rewards.containsKey(id)).toList());
        Map<Long, Result> results = new HashMap<>();
        for (GroupBuyLine g : ended) {
            List<ContractItem> contractItems = items.getOrDefault(g.id(), List.of());
            long amount = gross.getOrDefault(g.id(), 0L);
            long reward = rewards.containsKey(g.id()) ? rewards.get(g.id())
                    : estimatedReward(contractItems, soldByVariant.getOrDefault(g.id(), List.of()));
            long cost = reward + g.fixedFee();
            results.put(g.id(), new Result(minQuantity(contractItems), sold.getOrDefault(g.id(), 0L), amount, reward,
                    g.fixedFee(), cost > 0 ? (double) amount / cost : null));
        }
        return results;
    }

    private static Integer minQuantity(List<ContractItem> items) {
        if (items.isEmpty() || items.stream().anyMatch(i -> i.getMinQuantity() == null)) {
            return null;
        }
        return items.stream().mapToInt(ContractItem::getMinQuantity).sum();
    }

    /** 정산 전 리워드 추정 — 1개당 리워드 × 판매 수량(취소 제외). 1개당 리워드는 정산과 같은 곳에서 찾는다. */
    private static long estimatedReward(List<ContractItem> items, List<VariantSold> sold) {
        ContractUnitRewards rewards = ContractUnitRewards.of(items);
        return sold.stream().mapToLong(line -> {
            Long unit = rewards.unitReward(line.productId(), line.variantId(), line.unitPrice());
            return unit == null ? 0 : unit * line.quantity();
        }).sum();
    }
}
