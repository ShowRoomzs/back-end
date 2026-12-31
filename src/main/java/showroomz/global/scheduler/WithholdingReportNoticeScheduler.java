package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.api.seller.settlement.service.WithholdingReportNoticeService;
import showroomz.global.utils.KstDates;

/**
 * 원천세 신고 안내 배치(68 계획 3-3 · 요청서 AI-32 ④) — 매월 1일 10:00(KST). 지난달 원천징수액이 있는 브랜드에게 한 번.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "settlement", name = "withholding-report-notice-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class WithholdingReportNoticeScheduler {

    private final WithholdingReportNoticeService noticeService;

    @Scheduled(cron = "0 0 10 1 * *", zone = "Asia/Seoul")
    public void tick() {
        try {
            noticeService.notifyFor(KstDates.today());
        } catch (Exception e) {
            log.error("원천세 신고 안내 실패", e);
        }
    }
}
