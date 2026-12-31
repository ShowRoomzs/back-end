package showroomz.domain.inquiry.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.inquiry.entity.ProductInquiry;
import showroomz.domain.inquiry.repository.ProductInquiryRepository;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 상품 문의 답변 기한 알림(68 계획 · AK-45 ③) — 기한 날 10:00에 그날까지인 답변 대기 문의를 브랜드마다 모아 한 번 알린다. 문의마다 기한 날은
 * 한 번뿐이라 이미 지난 문의는 다시 알리지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ProductInquiryDueNoticeService {

    private final ProductInquiryRepository inquiries;
    private final ProductInquiryDuePolicy duePolicy;
    private final NotificationPublisher notificationPublisher;

    /** @return 알림을 보낸 브랜드 수 */
    @Transactional
    public int notifyDueToday(LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        LocalDateTime tomorrow = KstDates.startOfDay(today.plusDays(1));
        LocalDateTime basisBefore = duePolicy.overdueBasisBefore(tomorrow);
        if (basisBefore == null) {
            return 0;
        }
        Map<Long, List<ProductInquiry>> byMarket = inquiries.findWaitingCreatedBefore(basisBefore).stream()
                .filter(inquiry -> today.equals(KstDates.toKstDate(duePolicy.dueAt(inquiry))))
                .collect(Collectors.groupingBy(inquiry -> inquiry.getProduct().getMarket().getId(), TreeMap::new, Collectors.toList()));
        byMarket.forEach((marketId, due) -> notificationPublisher.publish(command(marketId, due, today)));
        return byMarket.size();
    }

    private static NotificationCommand command(Long marketId, List<ProductInquiry> due, LocalDate today) {
        ProductInquiry first = due.get(0);
        boolean single = due.size() == 1;
        return NotificationCommand.toSeller(marketId, NotificationType.PRODUCT_INQUIRY_ANSWER_DUE)
                .actorType(NotificationActorType.SYSTEM)
                .title("오늘까지 답변할 상품 문의가 있어요")
                .body(first.getProduct().getName() + " 문의" + (single ? "" : " 외 " + (due.size() - 1) + "건"))
                // 한 건이면 그 문의로, 여러 건이면 답변 대기 목록으로 간다.
                .targetType(NotificationTargetType.INQUIRY).targetId(single ? first.getId() : null)
                .targetSub(single ? "PRODUCT" : "PRODUCT_WAITING")
                .dedupKey("PRODUCT_INQUIRY_DUE:" + marketId + ":" + today).build();
    }
}
