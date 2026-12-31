package showroomz.api.admin.metrics.service;

import showroomz.api.admin.metrics.service.MetricsSource.Result;
import showroomz.api.admin.metrics.service.MetricsSource.Task;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.domain.metrics.repository.MetricsQueryRepository.ClaimLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Event;
import showroomz.domain.metrics.repository.MetricsQueryRepository.GroupBuyLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Onboarding;
import showroomz.domain.metrics.repository.MetricsQueryRepository.PaidLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Signup;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 원천에서 자른 한 구간 [from, to) — 숫자 18개를 센다(68 계획 3-12). 기간 전체 · 막대 하나가 같은 셈을 쓴다.
 *
 * <p>재공구율 · 재계약률 · 재구매율은 「기간 시작 전에도 했는가」가 아니라 <b>구간의 마지막 날까지 두 번 이상 했는가</b>다(AI-15 · AI-39 ③).
 */
final class MetricsSlice {

    final MetricsSource source;
    final LocalDateTime from;
    final LocalDateTime to;
    final List<PaidLine> lines;

    MetricsSlice(MetricsSource source, LocalDateTime from, LocalDateTime to) {
        this.source = source;
        this.from = from;
        this.to = to;
        this.lines = source.lines().stream().filter(l -> in(l.paidAt())).toList();
    }

    Value value(MetricKey key) {
        return switch (key) {
            case GMV -> Value.of(lines.stream().mapToLong(PaidLine::amount).sum());
            case ORDERS -> Value.of(distinct(lines, PaidLine::orderId));
            case GMV_MEDIAN -> Value.nullable(median(lines.stream()
                    .collect(Collectors.groupingBy(PaidLine::groupBuyId, Collectors.summingLong(PaidLine::amount)))
                    .values().stream().map(Long::doubleValue).toList()));
            case RETURN_EXCHANGE_RATE -> Value.rate(claims().size(), deliveries().size());
            case GROUP_BUYS_RUN -> Value.of(sellingGroupBuys().size());
            case MIN_QUANTITY_RATE -> {
                List<Result> judged = endedGroupBuys().stream().map(this::result).filter(Result::judged).toList();
                yield Value.rate(judged.stream().filter(Result::achieved).count(), judged.size());
            }
            case BRAND_ROI -> Value.nullable(round1(median(endedGroupBuys().stream().map(this::result).map(Result::roi)
                    .filter(r -> r != null).toList())));
            case ACTIVE_CREATORS -> Value.of(distinct(lines, PaidLine::creatorId));
            case ACTIVE_BRANDS -> Value.of(distinct(lines, PaidLine::marketId));
            case CREATOR_REGROUPBUY_RATE -> repeated(ids(PaidLine::creatorId), source.openedAt());
            case BRAND_RECONTRACT_RATE -> repeated(establishedBrands().keySet(), source.establishedAt());
            case CONTRACTS_ESTABLISHED -> Value.of(establishedBrands().values().stream().mapToLong(Long::longValue).sum());
            case NEW_ONBOARDING -> Value.of(onboarding().size());
            case BUYERS -> Value.of(distinct(lines, PaidLine::userId));
            case NEW_CONSUMERS -> Value.of(signups().size());
            case REPURCHASE_RATE -> repeated(ids(PaidLine::userId), source.paidAt());
            case FOLLOWER_CONVERSION -> {
                Set<Long> followed = new HashSet<>();
                convertedByCreator().values().forEach(followed::addAll);
                Map<Long, Long> followers = followers();
                yield Value.rate(followed.size(), ids(PaidLine::creatorId).stream()
                        .mapToLong(id -> followers.getOrDefault(id, 0L)).sum());
            }
            case ON_TIME_RATE -> {
                List<Task> tasks = tasks();
                yield Value.rate(tasks.stream().filter(t -> !t.late()).count(), tasks.size());
            }
        };
    }

    // ------------------------------------------------------------------ 표 · 숫자가 같이 쓰는 줄

    List<Event> deliveries() {
        return source.deliveries().stream().filter(d -> in(d.at())).toList();
    }

    List<ClaimLine> claims() {
        return source.claims().stream().filter(c -> in(c.requestedAt())).toList();
    }

    List<GroupBuyLine> sellingGroupBuys() {
        return source.groupBuys().values().stream().filter(g -> g.sellingDuring(from, to)).toList();
    }

    List<GroupBuyLine> endedGroupBuys() {
        return source.groupBuys().values().stream().filter(g -> g.endedDuring(from, to)).toList();
    }

    Result result(GroupBuyLine groupBuy) {
        return source.results().get(groupBuy.id());
    }

    /** 구간에 계약을 성립시킨 브랜드 → 그 건수. */
    Map<Long, Long> establishedBrands() {
        Map<Long, Long> counts = new HashMap<>();
        source.establishedAt().forEach((brand, times) -> {
            long count = times.stream().filter(this::in).count();
            if (count > 0) {
                counts.put(brand, count);
            }
        });
        return counts;
    }

    List<Onboarding> onboarding() {
        return source.onboarding().stream().filter(o -> in(o.approvedAt()))
                .sorted(Comparator.comparing(Onboarding::approvedAt).reversed()).toList();
    }

    List<Signup> signups() {
        return source.signups().stream().filter(s -> in(s.at())).toList();
    }

    List<Task> tasks() {
        return source.tasks().stream().filter(t -> in(t.handledAt())).toList();
    }

    /** 구간 끝 시점의 팔로워 수 — 인플루언서별. */
    Map<Long, Long> followers() {
        return source.followers().at(to);
    }

    /** 쇼룸 → 결제하기 전에 그 쇼룸을 팔로우한 소비자. */
    Map<Long, Set<Long>> convertedByCreator() {
        Map<Long, Map<Long, LocalDateTime>> firstPaid = new HashMap<>();
        lines.forEach(l -> firstPaid.computeIfAbsent(l.creatorId(), k -> new HashMap<>())
                .merge(l.userId(), l.paidAt(), (a, b) -> a.isBefore(b) ? a : b));
        Map<Long, Set<Long>> converted = new HashMap<>();
        firstPaid.forEach((creator, users) -> users.forEach((user, paidAt) -> {
            LocalDateTime followedAt = source.firstFollows().get(creator + ":" + user);
            if (followedAt != null && followedAt.isBefore(paidAt)) {
                converted.computeIfAbsent(creator, k -> new HashSet<>()).add(user);
            }
        }));
        return converted;
    }

    Set<Long> ids(Function<PaidLine, Long> of) {
        return lines.stream().map(of).collect(Collectors.toSet());
    }

    /** 이 시각들 중 구간 끝까지의 횟수. */
    long countUntilEnd(List<LocalDateTime> times) {
        return times == null ? 0 : times.stream().filter(t -> t.isBefore(to)).count();
    }

    boolean in(LocalDateTime at) {
        return at != null && !at.isBefore(from) && at.isBefore(to);
    }

    private Value repeated(Collection<Long> ids, Map<Long, List<LocalDateTime>> times) {
        return Value.rate(ids.stream().filter(id -> countUntilEnd(times.get(id)) >= 2).count(), ids.size());
    }

    private static long distinct(List<PaidLine> lines, Function<PaidLine, Long> of) {
        return lines.stream().map(of).distinct().count();
    }

    // ------------------------------------------------------------------ 셈

    static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Double> sorted = values.stream().sorted().toList();
        int mid = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(mid) : (sorted.get(mid - 1) + sorted.get(mid)) / 2.0;
    }

    static Double round1(Double value) {
        return value == null ? null : Math.round(value * 10) / 10.0;
    }

    /** 비율(%) — 소수 첫째 자리 · 분모가 0 이면 {@code null}. */
    static Double percent(long numerator, long denominator) {
        return denominator == 0 ? null : round1(numerator * 100.0 / denominator);
    }

    /**
     * 숫자 하나 — {@code value == null} 이면 계산할 수 없다(분모 0 · 대상 없음).
     *
     * @param numerator   비율의 분자(「1,652건 중 38건」의 38)
     * @param denominator 비율의 분모
     */
    record Value(Double value, Long numerator, Long denominator) {

        static Value of(long value) {
            return new Value((double) value, null, null);
        }

        static Value nullable(Double value) {
            return new Value(value, null, null);
        }

        static Value rate(long numerator, long denominator) {
            return new Value(percent(numerator, denominator), numerator, denominator);
        }
    }
}
