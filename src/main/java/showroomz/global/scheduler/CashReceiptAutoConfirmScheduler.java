package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.settlement.service.SettlementTaxDocumentService;

import java.time.LocalDateTime;

/**
 * 현금영수증 자동 확인 배치(개편정리 업데이트 2026-12-10 2-2) — 간이과세자(세금계산서 발급 불가)가 올린 현금영수증을 브랜드가 제출일 + 2영업일
 * 끝까지 반려하지 않으면 확인 처리하고 인플루언서 몫 보류를 푼다. 영업일은 주말 · 공휴일을 뺀다(공용 영업일 달력).
 *
 * <p>브랜드 확인 · 반려와 겹치면 문서 조건부 UPDATE 가 승자를 고른다 — 행마다 별도 트랜잭션 · 한 건 실패는 로그 후 다음 건.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "settlement", name = "cash-receipt-auto-confirm-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class CashReceiptAutoConfirmScheduler {

    private static final int MAX_PER_RUN = 200;

    private final SettlementTaxDocumentService taxDocumentService;

    @Scheduled(cron = "0 5/10 * * * *", zone = "Asia/Seoul")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        int confirmed = 0;
        for (Long documentId : taxDocumentService.findCashReceiptIdsToAutoConfirm(now, MAX_PER_RUN)) {
            try {
                if (taxDocumentService.autoConfirmCashReceipt(documentId, now)) {
                    confirmed++;
                }
            } catch (Exception e) {
                log.error("현금영수증 자동 확인 실패 - documentId: {}", documentId, e);
            }
        }
        if (confirmed > 0) {
            log.info("현금영수증 자동 확인 완료 - {}건", confirmed);
        }
    }
}
