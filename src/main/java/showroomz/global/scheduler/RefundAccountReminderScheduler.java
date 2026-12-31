package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.order.service.RefundAccountRequestService;

import java.time.LocalDateTime;

/**
 * 환불계좌 재알림(68 계획 3-9 · AH-32 ②) — 송금 대기인데 계좌를 받지 못한 환불에 처음 요청 뒤 7일마다 다시 알린다(처음 것을 더해 모두 3번).
 * 아직 한 번도 알리지 않은 송금 행은 여기서 처음 요청을 보낸다. 행마다 별도 트랜잭션 · 한 건 실패는 로그 후 다음 건.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "order", name = "refund-account-reminder-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class RefundAccountReminderScheduler {

    private static final int MAX_PER_RUN = 200;

    private final RefundAccountRequestService accountRequestService;

    /** 매일 10시(KST). */
    @Scheduled(cron = "0 0 10 * * *", zone = "Asia/Seoul")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        int sent = 0;
        for (Long refundTaskId : accountRequestService.findReminderTargets(now, MAX_PER_RUN)) {
            try {
                if (accountRequestService.remind(refundTaskId, now)) {
                    sent++;
                }
            } catch (Exception e) {
                log.error("환불계좌 재알림 실패 - refundTaskId: {}", refundTaskId, e);
            }
        }
        if (sent > 0) {
            log.info("환불계좌 재알림 - {}건", sent);
        }
    }
}
