package showroomz.api.admin.metrics.service;

import showroomz.api.admin.metrics.dto.AdminMetricsDto.DeltaColumn;
import showroomz.api.admin.metrics.dto.AdminMetricsDto.Row;
import showroomz.api.admin.metrics.service.MetricsSource.Result;
import showroomz.api.admin.metrics.service.MetricsSource.Task;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.admin.metrics.type.MetricsTableBy;
import showroomz.api.admin.metrics.type.MetricsTaskKind;
import showroomz.domain.metrics.repository.MetricsQueryRepository.GroupBuyLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.PaidLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Signup;
import showroomz.global.utils.KstDates;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 숫자마다의 표(68 계획 3-12 · AI-40 ② ③ · 어드민 21 C1 ~ F3) — 줄은 전부 내린다(상위 5개 제한 없음). 브랜드 · 인플루언서 · 쇼룸 · 가입 방법 ·
 * 할 일 표에는 앞 기간 값을 붙이고, 앞 기간에만 있던 줄도 0 으로 넣는다. 공구별 표에는 없다 — 공구는 한 번 열고 종료돼 견줄 앞 기간이 없다.
 */
final class MetricsTableAssembler {

    private static final String NONE = "—";
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");
    private static final List<String> SIGNUP_PROVIDERS = List.of("KAKAO", "NAVER", "APPLE");

    private final MetricKey key;
    private final MetricsSlice current;
    /** 견줄 앞 기간 — 없으면 {@code null}. */
    private final MetricsSlice previous;

    MetricsTableAssembler(MetricKey key, MetricsSlice current, MetricsSlice previous) {
        this.key = key;
        this.current = current;
        this.previous = previous;
    }

    /** 표 내용 — 구간 · 지표 이름은 조회 서비스가 붙인다. */
    record Content(String title, String targetType, List<String> columns, Integer highlight, DeltaColumn deltaColumn,
                   List<Row> rows) {
    }

    Content assemble(MetricsTableBy by) {
        return switch (key) {
            case GMV, ORDERS, RETURN_EXCHANGE_RATE -> sales(by);
            case GMV_MEDIAN -> sales(MetricsTableBy.GROUP_BUY);
            case ACTIVE_BRANDS -> sales(MetricsTableBy.BRAND);
            case ACTIVE_CREATORS -> sales(MetricsTableBy.CREATOR);
            case GROUP_BUYS_RUN -> soldGroupBuys();
            case MIN_QUANTITY_RATE -> achievement();
            case BRAND_ROI -> roi();
            case CREATOR_REGROUPBUY_RATE -> creators();
            case BRAND_RECONTRACT_RATE, CONTRACTS_ESTABLISHED -> brands();
            case NEW_ONBOARDING -> onboarding();
            case BUYERS, FOLLOWER_CONVERSION -> showrooms();
            case NEW_CONSUMERS -> signups();
            case REPURCHASE_RATE -> repurchase();
            case ON_TIME_RATE -> tasks();
        };
    }

    // ------------------------------------------------------------------ 판매 — 공구별 · 브랜드별 · 인플루언서별

    private static final class Sales {
        private final Set<Long> groupBuys = new HashSet<>();
        private final Set<Long> orders = new HashSet<>();
        private long amount;
        private long claims;
        private long delivered;

        private Double claimRate() {
            return MetricsSlice.percent(claims, delivered);
        }
    }

    private Content sales(MetricsTableBy by) {
        boolean rate = key == MetricKey.RETURN_EXCHANGE_RATE;
        Map<Long, Sales> now = salesBy(current, by, rate);
        boolean compared = by != MetricsTableBy.GROUP_BUY && previous != null;
        Map<Long, Sales> before = compared ? salesBy(previous, by, rate) : Map.of();
        Function<Sales, Double> measure = rate ? Sales::claimRate
                : key == MetricKey.ORDERS ? s -> (double) s.orders.size() : s -> (double) s.amount;
        Comparator<Map.Entry<Long, Sales>> order = Comparator.comparing(
                (Map.Entry<Long, Sales> e) -> rate ? nz(e.getValue().claimRate()) : measure.apply(e.getValue())).reversed();
        if (rate) {
            order = order.thenComparing(e -> -e.getValue().claims);
        }
        Set<Long> ids = new HashSet<>(now.keySet());
        ids.addAll(before.keySet());
        List<Row> rows = ids.stream().map(id -> Map.entry(id, now.getOrDefault(id, new Sales())))
                .sorted(order.thenComparing(Map.Entry::getKey))
                .map(e -> {
                    Sales s = e.getValue();
                    List<String> cells = new ArrayList<>(by == MetricsTableBy.GROUP_BUY ? groupBuyCells(e.getKey())
                            : List.of(by == MetricsTableBy.BRAND ? brandName(e.getKey()) : creatorName(e.getKey()),
                            number(s.groupBuys.size())));
                    cells.addAll(List.of(number(s.orders.size()), number(s.amount), number(s.claims), percent(s.claimRate())));
                    return compared ? row(e.getKey(), cells, measure.apply(s),
                            measure.apply(before.getOrDefault(e.getKey(), new Sales()))) : row(e.getKey(), cells);
                })
                .toList();
        List<String> columns = switch (by) {
            case GROUP_BUY -> List.of("공구", "브랜드 × 인플루언서", "주문", "거래액", "반품·교환", "비율");
            case BRAND -> List.of("브랜드", "공구", "주문", "거래액", "반품·교환", "비율");
            case CREATOR -> List.of("인플루언서", "공구", "주문", "거래액", "반품·교환", "비율");
        };
        return new Content(by.getLabel(), by.name(), columns, rate ? 5 : key == MetricKey.ORDERS ? 2 : 3,
                compared ? delta("증감", rate ? "RATE" : key == MetricKey.ORDERS ? "COUNT" : "AMOUNT", rate ? "%p" : "") : null,
                rows);
    }

    /** @param withReturns 결제가 없어도 배송완료 · 반품·교환이 있으면 줄을 만든다 — 줄의 합이 반품·교환율의 분자 · 분모와 맞는다 */
    private static Map<Long, Sales> salesBy(MetricsSlice slice, MetricsTableBy by, boolean withReturns) {
        Map<Long, Sales> rows = new HashMap<>();
        for (PaidLine line : slice.lines) {
            Sales s = rows.computeIfAbsent(switch (by) {
                case GROUP_BUY -> line.groupBuyId();
                case BRAND -> line.marketId();
                case CREATOR -> line.creatorId();
            }, k -> new Sales());
            s.groupBuys.add(line.groupBuyId());
            s.orders.add(line.orderId());
            s.amount += line.amount();
        }
        slice.deliveries().forEach(d -> {
            Sales s = salesOf(rows, slice, d.id(), by, withReturns);
            if (s != null) {
                s.delivered++;
            }
        });
        slice.claims().forEach(c -> {
            Sales s = salesOf(rows, slice, c.groupBuyId(), by, withReturns);
            if (s != null) {
                s.claims++;
            }
        });
        return rows;
    }

    private static Sales salesOf(Map<Long, Sales> rows, MetricsSlice slice, Long groupBuyId, MetricsTableBy by, boolean create) {
        GroupBuyLine g = slice.source.groupBuys().get(groupBuyId);
        if (g == null) {
            return null;
        }
        Long id = switch (by) {
            case GROUP_BUY -> g.id();
            case BRAND -> g.marketId();
            case CREATOR -> g.creatorId();
        };
        return create ? rows.computeIfAbsent(id, k -> new Sales()) : rows.get(id);
    }

    // ------------------------------------------------------------------ 공구

    private Content soldGroupBuys() {
        Map<Long, Long> amounts = current.lines.stream()
                .collect(Collectors.groupingBy(PaidLine::groupBuyId, Collectors.summingLong(PaidLine::amount)));
        return groupBuyTable("판매한 공구", List.of("판매 기간", "상태", "거래액"), null, current.sellingGroupBuys().stream()
                .sorted(Comparator.comparing(GroupBuyLine::startAt).reversed().thenComparing(GroupBuyLine::id)).toList(),
                g -> List.of(day(g.startAt()) + " ~ " + day(g.endAt()),
                        g.suspended() ? "중단" : g.terminal() ? "종료" : "판매 중", number(amounts.getOrDefault(g.id(), 0L))));
    }

    private Content achievement() {
        Function<GroupBuyLine, Double> rate = g -> current.result(g).sold() * 100.0 / current.result(g).minQuantity();
        return groupBuyTable("종료된 공구", List.of("최소 물량", "판매 수량", "달성률"), 4, current.endedGroupBuys().stream()
                .filter(g -> current.result(g).judged())
                .sorted(Comparator.comparing(rate).thenComparing(GroupBuyLine::id)).toList(), g -> {
            Result r = current.result(g);
            return List.of(number(r.minQuantity()), number(r.sold()), Math.round(rate.apply(g)) + "%");
        });
    }

    private Content roi() {
        return groupBuyTable("종료된 공구", List.of("거래액", "리워드", "원고료(고정 지급)", "ROI"), 5, current.endedGroupBuys().stream()
                .sorted(Comparator.comparing((GroupBuyLine g) -> nz(current.result(g).roi())).reversed()
                        .thenComparing(GroupBuyLine::id)).toList(), g -> {
            Result r = current.result(g);
            return List.of(number(r.gross()), number(r.reward()), number(r.fixedFee()),
                    r.roi() == null ? NONE : MetricsSlice.round1(r.roi()) + "배");
        });
    }

    private Content groupBuyTable(String title, List<String> columns, Integer highlight, List<GroupBuyLine> groupBuys,
                                  Function<GroupBuyLine, List<String>> cells) {
        List<String> all = new ArrayList<>(List.of("공구", "브랜드 × 인플루언서"));
        all.addAll(columns);
        return new Content(title, "GROUP_BUY", all, highlight, null, groupBuys.stream().map(g -> {
            List<String> line = new ArrayList<>(groupBuyCells(g.id()));
            line.addAll(cells.apply(g));
            return row(g.id(), line);
        }).toList());
    }

    // ------------------------------------------------------------------ 브랜드 · 인플루언서

    private Content creators() {
        Map<Long, Long> now = groupBuysByCreator(current);
        Map<Long, Long> before = previous == null ? Map.of() : groupBuysByCreator(previous);
        return partners("인플루언서별", "CREATOR", List.of("인플루언서", "이 기간 공구", "지금까지 연 공구"), 2, "공구 증감", now, before,
                id -> current.countUntilEnd(current.source.openedAt().get(id)), this::creatorName);
    }

    private Content brands() {
        boolean recontract = key == MetricKey.BRAND_RECONTRACT_RATE;
        return partners("브랜드별", "BRAND", List.of("브랜드", "이 기간 계약", "지금까지 계약"), recontract ? 2 : 1, "계약 증감",
                current.establishedBrands(), previous == null ? Map.of() : previous.establishedBrands(),
                id -> current.countUntilEnd(current.source.establishedAt().get(id)), this::brandName);
    }

    private Content partners(String title, String targetType, List<String> columns, int highlight, String deltaLabel,
                             Map<Long, Long> now, Map<Long, Long> before, Function<Long, Long> total,
                             Function<Long, String> name) {
        Set<Long> ids = new HashSet<>(now.keySet());
        ids.addAll(before.keySet());
        Function<Long, Long> count = id -> now.getOrDefault(id, 0L);
        Function<Long, Long> sortBy = highlight == 2 ? total : count;
        List<Row> rows = ids.stream()
                .sorted(Comparator.comparing(sortBy).thenComparing(count).reversed().thenComparing(Comparator.naturalOrder()))
                .map(id -> comparable(id, List.of(name.apply(id), count.apply(id) + "건", total.apply(id) + "건"),
                        (double) count.apply(id), (double) before.getOrDefault(id, 0L)))
                .toList();
        return new Content(title, targetType, columns, highlight, previous == null ? null : delta(deltaLabel, "COUNT", "건"), rows);
    }

    private static Map<Long, Long> groupBuysByCreator(MetricsSlice slice) {
        Map<Long, Set<Long>> ids = new HashMap<>();
        slice.lines.forEach(l -> ids.computeIfAbsent(l.creatorId(), k -> new HashSet<>()).add(l.groupBuyId()));
        return ids.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> (long) e.getValue().size()));
    }

    private Content onboarding() {
        return new Content("입점 승인", null, List.of("승인일", "이름", "구분"), 1, null, current.onboarding().stream()
                .map(o -> row(o.targetId(), List.of(day(o.approvedAt()), o.name() == null ? NONE : o.name(),
                        o.brand() ? "브랜드" : "인플루언서")))
                .toList());
    }

    // ------------------------------------------------------------------ 소비자

    private Content showrooms() {
        boolean rate = key == MetricKey.FOLLOWER_CONVERSION;
        Map<Long, Long> buyers = buyersByCreator(current);
        Map<Long, Set<Long>> converted = current.convertedByCreator();
        Map<Long, Long> followers = current.followers();
        Map<Long, Double> now = rate ? conversion(current) : asDouble(buyers);
        Map<Long, Double> before = previous == null ? Map.of() : rate ? conversion(previous) : asDouble(buyersByCreator(previous));
        Set<Long> ids = new HashSet<>(buyers.keySet());
        if (previous != null) {
            ids.addAll(buyersByCreator(previous).keySet());
        }
        Function<Long, Double> measure = id -> buyers.containsKey(id) || !rate ? now.getOrDefault(id, rate ? null : 0.0)
                : followers.getOrDefault(id, 0L) == 0 ? null : Double.valueOf(0.0);
        List<Row> rows = ids.stream()
                .sorted(Comparator.comparing((Long id) -> nz(measure.apply(id))).reversed().thenComparing(Comparator.naturalOrder()))
                .map(id -> {
                    long followerCount = followers.getOrDefault(id, 0L);
                    long followed = converted.getOrDefault(id, Set.of()).size();
                    return comparable(id, List.of(creatorName(id), number(followerCount), number(buyers.getOrDefault(id, 0L)),
                                    number(followed), percent(MetricsSlice.percent(followed, followerCount))),
                            measure.apply(id), before.getOrDefault(id, rate ? null : 0.0));
                })
                .toList();
        return new Content("쇼룸별", "CREATOR", List.of("쇼룸", "팔로워", "구매 소비자", "그중 팔로워", "팔로워 구매율"), rate ? 4 : 2,
                previous == null ? null : delta("증감", rate ? "RATE" : "COUNT", rate ? "%p" : "명"), rows);
    }

    private static Map<Long, Long> buyersByCreator(MetricsSlice slice) {
        Map<Long, Set<Long>> buyers = new HashMap<>();
        slice.lines.forEach(l -> buyers.computeIfAbsent(l.creatorId(), k -> new HashSet<>()).add(l.userId()));
        return buyers.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> (long) e.getValue().size()));
    }

    private static Map<Long, Double> conversion(MetricsSlice slice) {
        Map<Long, Set<Long>> converted = slice.convertedByCreator();
        Map<Long, Long> followers = slice.followers();
        Map<Long, Double> rates = new HashMap<>();
        slice.ids(PaidLine::creatorId).forEach(id -> rates.put(id,
                MetricsSlice.percent(converted.getOrDefault(id, Set.of()).size(), followers.getOrDefault(id, 0L))));
        return rates;
    }

    /** 「그 외」는 앞뒤 기간 모두 0 이면 숨긴다(AI-16). */
    private Content signups() {
        List<Signup> now = current.signups();
        List<Signup> before = previous == null ? List.of() : previous.signups();
        List<Row> rows = new ArrayList<>();
        if (!now.isEmpty() || !before.isEmpty()) {
            for (String provider : List.of("KAKAO", "NAVER", "APPLE", "OTHER")) {
                long count = countSignups(now, provider);
                long earlier = countSignups(before, provider);
                if ("OTHER".equals(provider) && count == 0 && earlier == 0) {
                    continue;
                }
                rows.add(comparable(null, List.of(providerLabel(provider), count + "명",
                        percent(MetricsSlice.percent(count, now.size()))), (double) count, (double) earlier));
            }
        }
        return new Content("가입 방법별", null, List.of("가입 방법", "가입", "비율"), 1,
                previous == null ? null : delta("증감", "COUNT", "명"), rows);
    }

    private static long countSignups(List<Signup> signups, String provider) {
        return signups.stream().filter(s -> "OTHER".equals(provider) ? !SIGNUP_PROVIDERS.contains(s.provider())
                : provider.equals(s.provider())).count();
    }

    private static String providerLabel(String provider) {
        return switch (provider) {
            case "KAKAO" -> "카카오";
            case "NAVER" -> "네이버";
            case "APPLE" -> "Apple";
            default -> "그 외";
        };
    }

    private Content repurchase() {
        MetricsSlice.Value now = current.value(MetricKey.REPURCHASE_RATE);
        MetricsSlice.Value before = previous == null ? MetricsSlice.Value.rate(0, 0) : previous.value(MetricKey.REPURCHASE_RATE);
        List<Row> rows = new ArrayList<>();
        if (now.denominator() > 0 || before.denominator() > 0) {
            long once = now.denominator() - now.numerator();
            rows.add(comparable(null, List.of("한 번 구매", number(once) + "명"), (double) once,
                    (double) (before.denominator() - before.numerator())));
            rows.add(comparable(null, List.of("두 번 이상 구매", number(now.numerator()) + "명"), (double) now.numerator(),
                    (double) before.numerator()));
        }
        return new Content("구매 소비자", null, List.of("구분", "구매 소비자"), 1,
                previous == null ? null : delta("증감", "COUNT", "명"), rows);
    }

    // ------------------------------------------------------------------ 운영

    /** 할 일별 — 이번 · 앞 기간 어느 쪽에도 처리한 것이 없는 할 일은 넣지 않는다. 증감은 「기한 지나 처리」 건수의 차이다. */
    private Content tasks() {
        Map<MetricsTaskKind, List<Task>> now = byKind(current);
        Map<MetricsTaskKind, List<Task>> before = previous == null ? Map.of() : byKind(previous);
        List<Row> rows = new ArrayList<>();
        for (MetricsTaskKind kind : MetricsTaskKind.values()) {
            List<Task> tasks = now.getOrDefault(kind, List.of());
            List<Task> earlier = before.getOrDefault(kind, List.of());
            if (tasks.isEmpty() && earlier.isEmpty()) {
                continue;
            }
            long late = tasks.stream().filter(Task::late).count();
            rows.add(comparable(null, List.of(kind.getLabel(), number(tasks.size()), averageTime(kind, tasks),
                    late == 0 ? "없음" : late + "건"), (double) late, (double) earlier.stream().filter(Task::late).count()));
        }
        return new Content("처리할 일별", null, List.of("처리할 일", "처리", "평균 걸린 시간", "기한 지나 처리"), null,
                previous == null ? null : delta("증감", "COUNT", "건"), rows);
    }

    private static Map<MetricsTaskKind, List<Task>> byKind(MetricsSlice slice) {
        return slice.tasks().stream().collect(Collectors.groupingBy(Task::kind));
    }

    private static String averageTime(MetricsTaskKind kind, List<Task> tasks) {
        if (tasks.isEmpty()) {
            return NONE;
        }
        return kind.inHours()
                ? MetricsSlice.round1(tasks.stream().mapToLong(t -> Duration.between(t.receivedAt(), t.handledAt()).toMinutes())
                .average().orElse(0) / 60.0) + "시간"
                : MetricsSlice.round1(tasks.stream().mapToInt(Task::businessDays).average().orElse(0)) + "영업일";
    }

    // ------------------------------------------------------------------ 줄 · 글자

    private static DeltaColumn delta(String label, String valueType, String unit) {
        return new DeltaColumn(label, valueType, unit);
    }

    private static Row row(Long id, List<String> cells) {
        return new Row(id, List.copyOf(cells), null, null);
    }

    private static Row row(Long id, List<String> cells, Double value, Double before) {
        return new Row(id, List.copyOf(cells), before, value == null || before == null ? null : MetricsSlice.round1(value - before));
    }

    /** 견줄 앞 기간이 있을 때만 차이를 붙인다. */
    private Row comparable(Long id, List<String> cells, Double value, Double before) {
        return previous == null ? row(id, cells) : row(id, cells, value, before);
    }

    private List<String> groupBuyCells(Long id) {
        GroupBuyLine g = current.source.groupBuys().get(id);
        return g == null ? List.of("#" + id, "") : List.of(g.name(), g.brandName() + " × " + g.creatorName());
    }

    private String brandName(Long id) {
        return name(id, MetricsSource::brandNames);
    }

    private String creatorName(Long id) {
        return name(id, MetricsSource::creatorNames);
    }

    private String name(Long id, Function<MetricsSource, Map<Long, String>> names) {
        String name = names.apply(current.source).get(id);
        if (name == null && previous != null) {
            name = names.apply(previous.source).get(id);
        }
        return name == null ? "#" + id : name;
    }

    private static Map<Long, Double> asDouble(Map<Long, Long> counts) {
        return counts.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().doubleValue()));
    }

    private static double nz(Double value) {
        return value == null ? 0 : value;
    }

    private static String number(long value) {
        return String.format("%,d", value);
    }

    private static String percent(Double value) {
        return value == null ? NONE : value + "%";
    }

    private static String day(LocalDateTime at) {
        return KstDates.toKstDate(at).format(MD);
    }
}
