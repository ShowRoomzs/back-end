package showroomz.global.ratelimit;

import org.springframework.stereotype.Component;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 로그인 없이 부르는 API 의 되풀이 요청 막기 — 1분 고정 구간. 메모리에만 두고 지나간 구간은 버린다(IP 를 저장하지 않는다).
 * 앱 컨테이너가 하나라 이걸로 충분하다. 서버를 늘리면 대수만큼 느슨해지므로 공용 저장소로 바꿔야 한다.
 */
@Component
public class RequestRateLimiter {

    private static final long WINDOW_MILLIS = 60_000;
    /** 이보다 많이 쌓이면 지나간 구간을 치운다. */
    private static final int SWEEP_THRESHOLD = 10_000;

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    public RequestRateLimiter() {
        this(System::currentTimeMillis);
    }

    RequestRateLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    private record Window(long index, int count) {
    }

    /** 이번 요청을 세고, 1분 한도를 넘었으면 429 {@code TOO_MANY_REQUESTS}. */
    public void check(String action, String clientIp, int limitPerMinute) {
        long index = clock.getAsLong() / WINDOW_MILLIS;
        if (windows.size() > SWEEP_THRESHOLD) {
            windows.values().removeIf(w -> w.index() != index);
        }
        Window window = windows.compute(action + "|" + clientIp,
                (key, w) -> w == null || w.index() != index ? new Window(index, 1) : new Window(index, w.count() + 1));
        if (window.count() > limitPerMinute) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }
}
