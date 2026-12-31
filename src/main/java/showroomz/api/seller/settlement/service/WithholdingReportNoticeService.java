package showroomz.api.seller.settlement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 원천세 신고 안내(68 계획 3-3 · 요청서 AI-32 ④) — 다음 달 1일 10:00 에 한 번, 지난달 원천징수액이 있는 브랜드에게만.
 * 제목 「{N}월에 지급한 리워드의 원천세를 신고해 주세요」, 둘째 줄 「{기한}까지 · 낼 세금 {금액}원」. 같은 달 두 번 보내지 않게 dedupKey 를 둔다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WithholdingReportNoticeService {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M.d");

    private final SettlementRepository settlementRepository;
    private final SellerWithholdingReportService reports;
    private final NotificationPublisher publisher;

    /** {@code today} 가 속한 달의 지난달 분을 보낸다. 보낸 브랜드 수. */
    @Transactional(readOnly = true)
    public int notifyFor(LocalDate today) {
        YearMonth month = YearMonth.from(today).minusMonths(1);
        Map<Long, Long> taxByMarket = new LinkedHashMap<>();
        for (Object[] target : settlementRepository.findWithholdingTargets(KstDates.startOfDay(month.atDay(1)),
                KstDates.startOfDay(month.plusMonths(1).atDay(1)))) {
            Settlement s = (Settlement) target[0];
            if (s.getWithholdingAmount() > 0) {
                taxByMarket.merge(s.getMarketId(), s.getWithholdingAmount(), Long::sum);
            }
        }
        LocalDate due = reports.dueDate(month);
        taxByMarket.forEach((marketId, tax) -> publisher.publish(
                NotificationCommand.toSeller(marketId, NotificationType.WITHHOLDING_REPORT_DUE)
                        .actorType(NotificationActorType.PLATFORM)
                        .title("%d월에 지급한 리워드의 원천세를 신고해 주세요".formatted(month.getMonthValue()))
                        .body("%s까지 · 낼 세금 %,d원".formatted(due.format(MD), tax))
                        .targetType(NotificationTargetType.SETTLEMENT).targetSub(month.toString())
                        .dedupKey("WITHHOLDING_REPORT_DUE:" + marketId + ":" + month).build()));
        if (!taxByMarket.isEmpty()) {
            log.info("원천세 신고 안내 — {} · 브랜드 {}곳", month, taxByMarket.size());
        }
        return taxByMarket.size();
    }
}
