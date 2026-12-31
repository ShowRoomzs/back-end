package showroomz.global.utils;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * 버튼을 두 번 누른 것처럼 같은 요청이 겹쳐 교착 · 유니크 충돌로 한쪽이 롤백됐을 때 처음부터 다시 한다 — 다시 읽으면 먼저 끝난 쪽의 결과가 보인다.
 * 트랜잭션 <b>바깥</b>(컨트롤러)에서 부른다. 여러 번 해도 결과가 같은 일에만 쓴다.
 */
public final class LockConflictRetry {

    private static final int ATTEMPTS = 4;
    private static final int BACKOFF_MILLIS = 40;

    private LockConflictRetry() {
    }

    public static void run(Runnable transactionalWork) {
        call(() -> {
            transactionalWork.run();
            return null;
        });
    }

    public static <T> T call(Supplier<T> transactionalWork) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transactionalWork.get();
            } catch (PessimisticLockingFailureException | DataIntegrityViolationException e) {
                if (attempt == ATTEMPTS) {
                    throw e;
                }
                pause(attempt);
            }
        }
    }

    private static void pause(int attempt) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(BACKOFF_MILLIS) + (long) BACKOFF_MILLIS * (attempt - 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
