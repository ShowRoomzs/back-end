package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.order.service.ClaimStorageNoticeService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 반려 상품 재발송비 미결제 고지 배치(12-03_1 수정요청 C · 약관 제24조) — 매일 10시(KST). 결제 기한이 지난 반려 보류 건에 다음 회차
 * 고지(앱 알림 + 이메일)를 보내고 기록한다. 낮 시간에 보내 고지가 읽히게 한다. 박스 한 건의 실패가 나머지를 막지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "order.claim", name = "storage-notice-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class ClaimStorageNoticeScheduler {

    private static final int MAX_PER_RUN = 500;

    private final ClaimStorageNoticeService noticeService;

    @Scheduled(cron = "0 0 10 * * *", zone = "Asia/Seoul")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        List<Long> collectionIds = noticeService.findCandidateCollectionIds(now, MAX_PER_RUN);
        int noticed = 0;
        for (Long collectionId : collectionIds) {
            try {
                noticed += noticeService.noticeCollection(collectionId, now);
            } catch (Exception e) {
                log.error("반려 상품 미결제 고지 실패 - collectionId: {}", collectionId, e);
            }
        }
        if (noticed > 0) {
            log.info("반려 상품 미결제 고지 완료 - {}건", noticed);
        }
    }
}
