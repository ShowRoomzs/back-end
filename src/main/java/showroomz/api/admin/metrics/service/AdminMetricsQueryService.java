package showroomz.api.admin.metrics.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import showroomz.api.admin.metrics.dto.AdminMetricsDto;
import showroomz.api.admin.metrics.dto.AdminMetricsDto.Detail;
import showroomz.api.admin.metrics.dto.AdminMetricsDto.Figure;
import showroomz.api.admin.metrics.service.MetricsPeriodResolver.Bucket;
import showroomz.api.admin.metrics.service.MetricsPeriodResolver.Period;
import showroomz.api.admin.metrics.service.MetricsPeriodResolver.Resolved;
import showroomz.api.admin.metrics.service.MetricsSlice.Value;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.admin.metrics.type.MetricKey.BetterWhen;
import showroomz.api.admin.metrics.type.MetricKey.ValueType;
import showroomz.api.admin.metrics.type.MetricsPeriodType;
import showroomz.api.admin.metrics.type.MetricsTableBy;
import showroomz.api.admin.metrics.type.MetricsUnit;
import showroomz.domain.metrics.repository.MetricsQueryRepository.ClaimLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Onboarding;
import showroomz.global.config.properties.AdminProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 어드민 운영 지표(1017 설계서 7절 · 68 계획 3-12) — <b>집계 전용 · 저장 없음</b>. 숫자 18개는 한 번에, 그래프와 표는 숫자 하나씩 따로 내린다.
 * 같은 구간의 원천은 10분 캐시한다(인메모리 · 단일 인스턴스 전제) — 숫자를 바꿔 누르거나 막대를 눌러도 다시 읽지 않는다.
 *
 * <p>트랜잭션은 원천 읽기({@link MetricsSourceLoader#load})에만 둔다 — 여기에 두면 같은 구간을 기다리는 요청도 커넥션을 잡는다.
 */
@Service
@RequiredArgsConstructor
public class AdminMetricsQueryService {

    static final Duration CACHE_TTL = Duration.ofMinutes(10);
    /** 같은 구간 읽기를 기다리거나 자리를 기다리는 상한 — 넘으면 503 {@code METRICS_BUSY}. */
    static final Duration WAIT_LIMIT = Duration.ofSeconds(30);
    /** 서로 다른 구간을 동시에 읽는 수. */
    static final int MAX_CONCURRENT_LOADS = 2;
    /** 빨강 기준(AI-39 ④) — 금액 · 건수 · ROI 는 5% 이상, 비율은 1%p 이상 나빠졌을 때, 대상이 10건 이상일 때만. */
    static final double WORSE_PERCENT = 5;
    static final double WORSE_POINTS = 1;
    static final long MIN_SAMPLE = 10;
    /** 이보다 크게 늘면 % 를 적지 않는다(10배). */
    static final double MAX_PERCENT = 1000;
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    private final MetricsPeriodResolver periodResolver;
    private final MetricsSourceLoader loader;
    private final AdminProperties adminProperties;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<MetricsSource>> inFlight = new ConcurrentHashMap<>();
    private final Semaphore loadSlots = new Semaphore(MAX_CONCURRENT_LOADS);

    /** 고른 기간 — 숫자 · 그래프 · 표가 같은 값을 받는다. */
    public record PeriodQuery(MetricsPeriodType periodType, LocalDate date, LocalDate from, LocalDate to) {
    }

    // ------------------------------------------------------------------ 숫자 18개

    public AdminMetricsDto.Response getMetrics(PeriodQuery query) {
        LocalDateTime now = LocalDateTime.now();
        Resolved period = resolve(query, now);
        MetricsSlice current = currentSlice(period, now);
        MetricsSlice previous = previousSlice(period, now);
        return new AdminMetricsDto.Response(period.type().name(), periodDto(period.current()), periodDto(period.compare()),
                period.yesterday(), period.serviceOpenDate(),
                Arrays.stream(MetricKey.values()).map(key -> metric(key, current, previous)).toList(), now);
    }

    private AdminMetricsDto.Metric metric(MetricKey key, MetricsSlice current, MetricsSlice previous) {
        Value cur = current.value(key);
        Value prev = previous == null ? null : previous.value(key);
        Double delta = delta(cur, prev);
        return new AdminMetricsDto.Metric(key.getGroup().name(), key.getGroup().getLabel(), key.name(), key.getLabel(),
                key.getDefinition(), key.getValueType().name(), key.getUnit(), figure(key, current, cur),
                previous == null ? null : figure(key, previous, prev), delta, deltaPercent(key, prev, delta),
                deltaKind(key, cur, prev));
    }

    static Double delta(Value current, Value previous) {
        return previous == null || current.value() == null || previous.value() == null ? null
                : MetricsSlice.round1(current.value() - previous.value());
    }

    /** 차이(%) — 앞 기간이 10 미만이거나 10배 넘게 늘면 적지 않는다. */
    static Double deltaPercent(MetricKey key, Value previous, Double delta) {
        if (!key.hasDeltaPercent() || delta == null || delta == 0 || previous.value() < MIN_SAMPLE) {
            return null;
        }
        double percent = Math.round(Math.abs(delta) / previous.value() * 1000) / 10.0;
        return percent >= MAX_PERCENT ? null : Math.copySign(percent, delta);
    }

    /** 나쁜 쪽으로 움직였고 우연으로 보기 어려울 때만 BAD — 좋은 쪽은 GOOD, 그 밖은 NEUTRAL. */
    static String deltaKind(MetricKey key, Value current, Value previous) {
        Double delta = delta(current, previous);
        if (delta == null || delta == 0 || key.getBetterWhen() == BetterWhen.NONE) {
            return "NEUTRAL";
        }
        if (delta > 0 == (key.getBetterWhen() == BetterWhen.UP)) {
            return "GOOD";
        }
        boolean certain;
        if (key.getValueType() == ValueType.RATE) {
            certain = Math.abs(delta) >= WORSE_POINTS
                    && Math.min(current.denominator(), previous.denominator()) >= MIN_SAMPLE;
        } else {
            boolean enough = key.getValueType() != ValueType.COUNT
                    || Math.max(current.value(), previous.value()) >= MIN_SAMPLE;
            certain = enough && (previous.value() == 0 || Math.abs(delta) / previous.value() * 100 >= WORSE_PERCENT);
        }
        return certain ? "BAD" : "NEUTRAL";
    }

    private Figure figure(MetricKey key, MetricsSlice slice, Value value) {
        return new Figure(value.value(), value.numerator(), value.denominator(), detail(key, slice, value));
    }

    private Detail detail(MetricKey key, MetricsSlice slice, Value value) {
        return switch (key) {
            case GMV -> new Detail(BigDecimal.valueOf(value.value().longValue())
                    .multiply(adminProperties.getMetrics().getStandardFeeRate()).longValue(), null, null, null, null, null);
            case RETURN_EXCHANGE_RATE -> new Detail(null, slice.claims().stream().filter(ClaimLine::brandFaultReturn).count(),
                    null, null, null, null);
            case GROUP_BUYS_RUN -> {
                long ended = slice.endedGroupBuys().size();
                yield new Detail(null, null, value.value().longValue() - ended, ended, null, null);
            }
            case NEW_ONBOARDING -> {
                long brands = slice.onboarding().stream().filter(Onboarding::brand).count();
                yield new Detail(null, null, null, null, brands, value.value().longValue() - brands);
            }
            default -> null;
        };
    }

    // ------------------------------------------------------------------ 그래프

    public AdminMetricsDto.Chart getChart(MetricKey key, PeriodQuery query, MetricsUnit unit) {
        LocalDateTime now = LocalDateTime.now();
        Resolved period = resolve(query, now);
        List<MetricsUnit> units = MetricsPeriodResolver.units(period, key);
        MetricsUnit target = unit(units, unit);
        List<AdminMetricsDto.Point> points = points(key, period, target, MetricsPeriodResolver.buckets(period, target),
                bucketSource(period, target, now), period.yesterday());
        List<Bucket> compareBuckets = MetricsPeriodResolver.compareBuckets(period, target);
        List<AdminMetricsDto.Point> previous = compareBuckets.isEmpty() ? List.of()
                : points(key, period, target, compareBuckets, previousSource(period, now), period.yesterday());
        return new AdminMetricsDto.Chart(key.name(), target.name(),
                units.stream().map(u -> new AdminMetricsDto.UnitOption(u.name(), u.getLabel())).toList(),
                periodDto(period.current()), periodDto(period.compare()), points, previous);
    }

    private List<AdminMetricsDto.Point> points(MetricKey key, Resolved period, MetricsUnit unit, List<Bucket> buckets,
                                               MetricsSource source, LocalDate yesterday) {
        List<AdminMetricsDto.Point> points = new ArrayList<>();
        double sum = 0;
        for (Bucket bucket : buckets) {
            if (bucket == null) {
                points.add(null);
                continue;
            }
            MetricsSlice slice = slice(source, bucket, period);
            Figure figure = slice == null ? null : figure(key, slice, slice.value(key));
            if (figure != null && unit == MetricsUnit.CUMULATIVE) {
                sum += figure.value();
                figure = new Figure(sum, null, null, null);
            }
            points.add(new AdminMetricsDto.Point(bucket.from(), bucket.to(), label(bucket, unit), figure,
                    figure != null && bucket.to().isAfter(yesterday), unit != MetricsUnit.RECENT_WEEKS
                    || !bucket.to().isBefore(period.current().start()) && !bucket.from().isAfter(period.current().fullEnd())));
        }
        return points;
    }

    private static String label(Bucket bucket, MetricsUnit unit) {
        if (unit == MetricsUnit.MONTH) {
            return bucket.from().getMonthValue() + "월";
        }
        String from = bucket.from().format(MD);
        if (bucket.from().equals(bucket.to())) {
            return from;
        }
        String to = bucket.to().format(MD);
        return from + " ~ " + (bucket.from().getMonthValue() == bucket.to().getMonthValue() ? to.substring(3) : to);
    }

    // ------------------------------------------------------------------ 표

    /**
     * 표 — 기간 전체, 또는 막대 하나({@code bucket} = 그 막대의 첫날). 막대를 눌렀을 때는 앞 기간 같은 자리의 막대와 견주고, 최근 8주면 바로 앞
     * 주와 견준다.
     */
    public AdminMetricsDto.Table getTable(MetricKey key, PeriodQuery query, MetricsTableBy by, MetricsUnit unit,
                                          LocalDate bucket) {
        LocalDateTime now = LocalDateTime.now();
        Resolved period = resolve(query, now);
        MetricsSlice current;
        MetricsSlice previous;
        if (bucket == null) {
            current = currentSlice(period, now);
            previous = previousSlice(period, now);
        } else {
            MetricsUnit target = unit(MetricsPeriodResolver.units(period, key), unit);
            List<Bucket> buckets = MetricsPeriodResolver.buckets(period, target);
            int index = buckets.stream().map(Bucket::from).toList().indexOf(bucket);
            MetricsSource source = bucketSource(period, target, now);
            current = target == MetricsUnit.CUMULATIVE || index < 0 ? null : slice(source, buckets.get(index), period);
            if (current == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "표로 볼 수 없는 막대입니다.");
            }
            if (target == MetricsUnit.RECENT_WEEKS) {
                previous = index == 0 ? null : slice(source, buckets.get(index - 1), period);
            } else {
                List<Bucket> compared = MetricsPeriodResolver.compareBuckets(period, target);
                previous = index >= compared.size() || compared.get(index) == null ? null
                        : slice(previousSource(period, now), compared.get(index), period);
            }
        }
        MetricsTableBy rowBy = !key.hasTableChoice() ? null : by == null ? MetricsTableBy.GROUP_BUY : by;
        MetricsTableAssembler.Content table = new MetricsTableAssembler(key, current, previous).assemble(rowBy);
        return new AdminMetricsDto.Table(key.name(), rowBy == null ? null : rowBy.name(), table.title(),
                KstDates.toKstDate(current.from), KstDates.toKstDate(current.to).minusDays(1), table.targetType(),
                table.columns(), table.highlight(), table.deltaColumn(), table.rows());
    }

    // ------------------------------------------------------------------ 구간

    private Resolved resolve(PeriodQuery query, LocalDateTime now) {
        return periodResolver.resolve(query.periodType(), query.date(), query.from(), query.to(), now);
    }

    private static MetricsUnit unit(List<MetricsUnit> units, MetricsUnit unit) {
        if (unit != null && !units.contains(unit)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "이 기간에서 고를 수 없는 막대 단위입니다.");
        }
        return unit == null ? units.get(0) : unit;
    }

    private MetricsSlice currentSlice(Resolved period, LocalDateTime now) {
        Period p = period.current();
        return slice(source(p.start(), p.end(), now), new Bucket(p.start(), p.end()), period);
    }

    private MetricsSlice previousSlice(Resolved period, LocalDateTime now) {
        Period p = period.compare();
        return p == null ? null : slice(previousSource(period, now), new Bucket(p.start(), p.end()), period);
    }

    /** 앞 기간은 끝까지 읽는다 — 회색 선이 끝까지 가고, 견주는 구간은 그 안에서 자른다. */
    private MetricsSource previousSource(Resolved period, LocalDateTime now) {
        return source(period.compare().start(), period.compare().fullEnd(), now);
    }

    private MetricsSource bucketSource(Resolved period, MetricsUnit unit, LocalDateTime now) {
        if (unit != MetricsUnit.RECENT_WEEKS) {
            return source(period.current().start(), period.current().end(), now);
        }
        List<Bucket> weeks = MetricsPeriodResolver.buckets(period, unit);
        LocalDate last = weeks.get(weeks.size() - 1).to();
        return source(weeks.get(0).from(), last.isAfter(period.yesterday()) ? period.yesterday() : last, now);
    }

    /** 원천에서 자른 구간 — 어제까지 · 서비스를 연 날부터로 좁힌다. 남는 날이 없으면 {@code null}. */
    private static MetricsSlice slice(MetricsSource source, Bucket bucket, Resolved period) {
        LocalDate from = period.serviceOpenDate() != null && bucket.from().isBefore(period.serviceOpenDate())
                ? period.serviceOpenDate() : bucket.from();
        LocalDate to = bucket.to().isAfter(period.yesterday()) ? period.yesterday() : bucket.to();
        return to.isBefore(from) ? null
                : new MetricsSlice(source, KstDates.startOfDay(from), KstDates.startOfDay(to.plusDays(1)));
    }

    private static AdminMetricsDto.Period periodDto(Period period) {
        return period == null ? null : new AdminMetricsDto.Period(period.start(), period.end(), period.fullEnd(),
                period.inProgress(), period.label());
    }

    // ------------------------------------------------------------------ 원천 캐시

    /**
     * 같은 구간은 한 번만 읽는다(58 계획 1-1) — 화면이 숫자 · 그래프 · 표를 같이 부르면 캐시가 빈 동안 같은 읽기가 겹친다. 먼저 온 요청이 읽고
     * 나머지는 그 결과를 기다린다. 서로 다른 구간도 동시에 {@link #MAX_CONCURRENT_LOADS} 개까지만 읽는다 — 읽기 하나가 커넥션을 끝까지 잡아서,
     * 겹치면 다른 API 가 커넥션을 못 얻는다(10-26 개발 서버 무응답).
     */
    private MetricsSource source(LocalDate from, LocalDate to, LocalDateTime now) {
        String key = from + "|" + to;
        MetricsSource cached = cached(key, now);
        if (cached != null) {
            return cached;
        }
        CompletableFuture<MetricsSource> mine = new CompletableFuture<>();
        CompletableFuture<MetricsSource> running = inFlight.putIfAbsent(key, mine);
        if (running != null) {
            return await(running);
        }
        try {
            MetricsSource source = cached(key, now);
            if (source == null) {
                source = load(KstDates.startOfDay(from), KstDates.startOfDay(to.plusDays(1)));
                cache.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
                cache.put(key, new Cached(source, now.plus(CACHE_TTL)));
            }
            mine.complete(source);
            return source;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(key, mine);
        }
    }

    private MetricsSource cached(String key, LocalDateTime now) {
        Cached cached = cache.get(key);
        return cached != null && cached.expiresAt().isAfter(now) ? cached.source() : null;
    }

    private MetricsSource load(LocalDateTime from, LocalDateTime to) {
        try {
            if (!loadSlots.tryAcquire(WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new BusinessException(ErrorCode.METRICS_BUSY);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.METRICS_BUSY);
        }
        try {
            return loader.load(from, to);
        } finally {
            loadSlots.release();
        }
    }

    /** 다른 요청이 읽는 중인 같은 구간 — 상한까지만 기다린다. 넘어도 그 읽기는 계속되고 끝나면 캐시에 남는다. */
    private static MetricsSource await(CompletableFuture<MetricsSource> running) {
        try {
            return running.get(WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new BusinessException(ErrorCode.METRICS_BUSY);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.METRICS_BUSY);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    private record Cached(MetricsSource source, LocalDateTime expiresAt) {
    }
}
