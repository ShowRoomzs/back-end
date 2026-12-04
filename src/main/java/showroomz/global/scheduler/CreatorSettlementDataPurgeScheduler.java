package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.member.creator.service.CreatorSettlementDataPurgeService;

import java.time.LocalDateTime;

/** 인플루언서 정산 정보 파기 배치(2026-11-29 수정 요청 4) — 매일 04:20. 탈퇴 + 5년이 지난 주민번호 · 정산 계좌 · 통장 사본을 지운다. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "member.creator-settlement-purge", name = "scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class CreatorSettlementDataPurgeScheduler {

    private static final int MAX_PER_RUN = 500;

    private final CreatorSettlementDataPurgeService purgeService;

    @Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        int purged = 0;
        for (Long id : purgeService.findIdsToPurge(now, MAX_PER_RUN)) {
            try {
                if (purgeService.purge(id, now)) {
                    purged++;
                }
            } catch (Exception e) {
                log.error("인플루언서 정산 정보 파기 실패 - creatorId: {}", id, e);
            }
        }
        if (purged > 0) {
            log.info("인플루언서 정산 정보 파기 - {}건", purged);
        }
    }
}
