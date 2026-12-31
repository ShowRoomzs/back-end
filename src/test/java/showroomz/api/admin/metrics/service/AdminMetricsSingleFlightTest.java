package showroomz.api.admin.metrics.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.api.admin.metrics.dto.AdminMetricsDto;
import showroomz.api.admin.metrics.service.AdminMetricsQueryService.PeriodQuery;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.global.config.properties.AdminProperties;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 같은 구간은 한 번만 읽는다(58 계획 1-1) — 화면이 숫자 · 그래프 · 표를 같이 부르면 캐시가 빈 동안 같은 읽기가 겹쳐 커넥션을 잡았다(10-26 개발
 * 서버 무응답). 요청이 겹쳐도 읽기는 구간마다 1회다.
 */
@DisplayName("AdminMetricsQueryService — 같은 구간 동시 요청은 읽기 1회")
class AdminMetricsSingleFlightTest {

    private static final PeriodQuery THIS_MONTH = new PeriodQuery(null, null, null, null);

    private final MetricsSourceLoader loader = mock(MetricsSourceLoader.class);
    private final AtomicInteger loads = new AtomicInteger();
    private final AdminProperties properties = new AdminProperties();
    private final AdminMetricsQueryService service =
            new AdminMetricsQueryService(new MetricsPeriodResolver(properties), loader, properties);

    private static MetricsSource empty(LocalDateTime from, LocalDateTime to) {
        return new MetricsSource(from, to, List.of(), List.of(), List.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                List.of(), List.of(), List.of(), Map.of(), Map.of(), Map.of(), new MetricsSource.Followers(at -> Map.of()));
    }

    @Test
    @DisplayName("숫자 · 그래프를 동시에 불러도 이번 · 앞 기간 읽기는 각 1회 — 늦게 온 요청은 먼저 온 결과를 받는다")
    void concurrentRequestsShareOneLoad() throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(loader.load(any(), any())).thenAnswer(invocation -> {
            loads.incrementAndGet();
            firstStarted.countDown();
            release.await(5, TimeUnit.SECONDS);
            return empty(invocation.getArgument(0), invocation.getArgument(1));
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<AdminMetricsDto.Response> metrics = pool.submit(() -> service.getMetrics(THIS_MONTH));
            assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();
            Future<AdminMetricsDto.Chart> chart = pool.submit(() -> service.getChart(MetricKey.GMV, THIS_MONTH, null));
            // 두 번째 요청이 읽는 중인 이번 기간을 기다리는 자리에 들어갈 시간
            Thread.sleep(200);
            release.countDown();

            assertThat(metrics.get(5, TimeUnit.SECONDS).metrics()).hasSize(18);
            assertThat(chart.get(5, TimeUnit.SECONDS).points()).isNotEmpty();
        } finally {
            pool.shutdownNow();
        }
        assertThat(loads.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("다 읽었으면 캐시 — 숫자를 바꿔 눌러도 다시 읽지 않는다")
    void cachedAfterLoad() {
        when(loader.load(any(), any())).thenAnswer(invocation -> {
            loads.incrementAndGet();
            return empty(invocation.getArgument(0), invocation.getArgument(1));
        });
        service.getMetrics(THIS_MONTH);
        for (MetricKey key : MetricKey.values()) {
            service.getChart(key, THIS_MONTH, null);
            service.getTable(key, THIS_MONTH, null, null, null);
        }
        assertThat(loads.get()).isEqualTo(2);
    }
}
