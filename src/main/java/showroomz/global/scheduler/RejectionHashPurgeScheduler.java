package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.member.common.service.RejectionHashPurgeService;

import java.time.LocalDateTime;

/** 입점 반려 해시 삭제 배치(12-03 수정요청 A-3) — 매일 04:20. 반려 + 1년이 지난 연락처 · 사업자등록번호 해시를 지운다. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "member.rejection-hash", name = "purge-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class RejectionHashPurgeScheduler {

    private final RejectionHashPurgeService purgeService;

    @Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
    public void tick() {
        try {
            RejectionHashPurgeService.Result result = purgeService.purge(LocalDateTime.now());
            if (result.total() > 0) {
                log.info("입점 반려 해시 삭제 - 인플루언서 신청 {}건 · 브랜드 신청 {}건 · 브랜드 계정 {}건",
                        result.creatorApplications(), result.sellerApplications(), result.sellers());
            }
        } catch (Exception e) {
            log.error("입점 반려 해시 삭제 실패", e);
        }
    }
}
