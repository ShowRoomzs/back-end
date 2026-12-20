package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.history.service.LoginHistoryRetentionService;

import java.time.LocalDateTime;

/** 로그인 기록 3개월 삭제 배치(12-03new 수정요청 I-1) — 매일 04:50. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "member.login-history", name = "purge-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class LoginHistoryRetentionScheduler {

    private final LoginHistoryRetentionService retentionService;

    @Scheduled(cron = "0 50 4 * * *", zone = "Asia/Seoul")
    public void tick() {
        try {
            int deleted = retentionService.purge(LocalDateTime.now());
            if (deleted > 0) {
                log.info("로그인 기록 보관 기간 정리 - {}건", deleted);
            }
        } catch (Exception e) {
            log.error("로그인 기록 보관 기간 정리 실패", e);
        }
    }
}
