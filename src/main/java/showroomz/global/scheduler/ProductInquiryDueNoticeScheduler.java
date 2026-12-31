package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.inquiry.service.ProductInquiryDueNoticeService;

import java.time.LocalDateTime;

/** 상품 문의 답변 기한 알림(68 계획 3-14 · AK-45) — 매일 10시(KST). 기한은 늘 영업일이라 쉬는 날에는 보낼 것이 없다. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "admin", name = "product-inquiry-due-notice-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class ProductInquiryDueNoticeScheduler {

    private final ProductInquiryDueNoticeService dueNoticeService;

    @Scheduled(cron = "0 0 10 * * *", zone = "Asia/Seoul")
    public void tick() {
        int markets = dueNoticeService.notifyDueToday(LocalDateTime.now());
        if (markets > 0) {
            log.info("상품 문의 답변 기한 알림 - 브랜드 {}곳", markets);
        }
    }
}
