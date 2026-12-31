package showroomz.global.ratelimit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestRateLimiterTest {

    private final AtomicLong clock = new AtomicLong(0);
    private final RequestRateLimiter limiter = new RequestRateLimiter(clock::get);

    @Test
    @DisplayName("1분 한도를 넘으면 429 · 동작과 IP 마다 따로 · 다음 1분에는 다시 된다")
    void limitPerMinute() {
        for (int i = 0; i < 10; i++) {
            limiter.check("answer", "1.1.1.1", 10);
        }
        assertThatThrownBy(() -> limiter.check("answer", "1.1.1.1", 10)).isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
        assertThatCode(() -> limiter.check("read", "1.1.1.1", 10)).doesNotThrowAnyException();
        assertThatCode(() -> limiter.check("answer", "2.2.2.2", 10)).doesNotThrowAnyException();
        clock.set(60_000);
        assertThatCode(() -> limiter.check("answer", "1.1.1.1", 10)).doesNotThrowAnyException();
    }
}
