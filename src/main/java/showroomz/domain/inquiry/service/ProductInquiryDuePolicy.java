package showroomz.domain.inquiry.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.inquiry.entity.ProductInquiry;
import showroomz.domain.inquiry.type.InquiryExposureStatus;
import showroomz.domain.order.service.BusinessDayCalculator;
import showroomz.global.config.properties.AdminProperties;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 상품 문의의 브랜드 답변 기한(68 계획 3-14 · AJ-30) — 문의한 날 + 3영업일 23:59:59. 삭제 요청이 반려됐으면 반려한 날부터, 이 기능을 켜기
 * 전에 들어온 문의는 켠 날부터 센다. 저장하지 않고 계산한다. 답변 대기가 아니거나 삭제 요청을 검토하는 동안에는 기한이 없다. 넘겨도 답변할
 * 수 있고 자동 제재는 없다.
 */
@Component
@RequiredArgsConstructor
public class ProductInquiryDuePolicy {

    public static final int ANSWER_BUSINESS_DAYS = 3;

    private final BusinessDayCalculator businessDays;
    private final BusinessCalendar calendar;
    private final AdminProperties properties;

    /** @return 답변 기한 — 답변 대기 · 정상 노출이 아니면 null */
    public LocalDateTime dueAt(ProductInquiry inquiry) {
        if (inquiry.isAnswered() || inquiry.getExposureStatus() != InquiryExposureStatus.NORMAL || inquiry.getCreatedAt() == null) {
            return null;
        }
        LocalDateTime basis = later(later(inquiry.getCreatedAt(), inquiry.getDeleteReviewedAt()), startAt());
        return businessDays.dueAt(basis, ANSWER_BUSINESS_DAYS);
    }

    /** 기한이 지난 영업일 수 — 안 지났으면 null. 금요일이 기한이면 토요일부터 월요일까지 1. */
    public Integer overdueBusinessDays(LocalDateTime dueAt, LocalDateTime now) {
        if (!AdminDuePolicy.isOverdue(dueAt, now)) {
            return null;
        }
        LocalDate today = KstDates.today(now);
        int days = 0;
        for (LocalDate day = KstDates.toKstDate(dueAt).plusDays(1); !day.isAfter(today); day = day.plusDays(1)) {
            if (calendar.isBusinessDay(day)) {
                days++;
            }
        }
        return Math.max(1, days);
    }

    /** 기한이 다음 영업일 안인가(지난 것은 아니다) — 파트너센터의 주황 표시. */
    public boolean isDueSoon(LocalDateTime dueAt, LocalDateTime now) {
        return dueAt != null && !AdminDuePolicy.isOverdue(dueAt, now)
                && !KstDates.toKstDate(dueAt).isAfter(calendar.addBusinessDays(KstDates.today(now), 1));
    }

    /**
     * 기산 시각(문의 · 반려)이 모두 이 시각보다 앞이면 {@code now}에 기한이 지났다 — 목록 필터가 쓴다. 켠 날부터 센 기한도 아직 안 지났으면
     * null(지난 문의가 하나도 없다).
     */
    public LocalDateTime overdueBasisBefore(LocalDateTime now) {
        LocalDate day = KstDates.today(now);
        while (!businessDays.dueAt(KstDates.startOfDay(day), ANSWER_BUSINESS_DAYS).isBefore(now)) {
            day = day.minusDays(1);
        }
        LocalDateTime cutoff = KstDates.startOfDay(day.plusDays(1));
        LocalDateTime startAt = startAt();
        return startAt == null || startAt.isBefore(cutoff) ? cutoff : null;
    }

    private LocalDateTime startAt() {
        LocalDate start = properties.getProductInquiryDueStartDate();
        return start == null ? null : KstDates.startOfDay(start);
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
        return b == null || a.isAfter(b) ? a : b;
    }
}
