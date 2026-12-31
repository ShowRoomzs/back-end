package showroomz.global.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LockConflictRetryTest {

    private final AtomicInteger calls = new AtomicInteger();

    @Test
    @DisplayName("교착 · 유니크 충돌이면 다시 한다")
    void retriesConflicts() {
        String result = LockConflictRetry.call(() -> switch (calls.incrementAndGet()) {
            case 1 -> throw new CannotAcquireLockException("deadlock");
            case 2 -> throw new DataIntegrityViolationException("duplicate");
            default -> "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(calls).hasValue(3);
    }

    @Test
    @DisplayName("계속 부딪히면 그대로 던지고 · 다른 오류는 다시 하지 않는다")
    void givesUp() {
        assertThatThrownBy(() -> LockConflictRetry.run(() -> {
            calls.incrementAndGet();
            throw new CannotAcquireLockException("deadlock");
        })).isInstanceOf(CannotAcquireLockException.class);
        assertThat(calls).hasValue(4);
        calls.set(0);
        assertThatThrownBy(() -> LockConflictRetry.run(() -> {
            calls.incrementAndGet();
            throw new IllegalStateException();
        })).isInstanceOf(IllegalStateException.class);
        assertThat(calls).hasValue(1);
    }
}
