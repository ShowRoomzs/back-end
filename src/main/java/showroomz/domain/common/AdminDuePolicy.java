package showroomz.domain.common;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.order.service.BusinessDayCalculator;
import showroomz.global.config.properties.AdminProperties;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 운영자가 처리할 일의 기한(1226 수정계획 3-7 · AF-3 · AJ-1 · AG-2) — 목록 · 상세 · 홈 할 일 · 운영 지표가 모두 이 규칙 하나를 쓴다.
 *
 * <p>기한은 저장하지 않고 접수 시각에서 계산한다. 규칙이 같아 「기한이 가까운 순」은 곧 「접수가 오래된 순」이다. 넘겨도 자동 승인 ·
 * 자동 반려는 없다 — 표시만 한다.
 */
@Component
@RequiredArgsConstructor
public class AdminDuePolicy {

    /** 심사 · 검토 기한(영업일) — 그날 23:59:59. */
    public static final int REVIEW_BUSINESS_DAYS = 3;
    /** 상품 재검토 기한(달력 날짜) — 브랜드가 마지막으로 고친 날부터. */
    public static final int PRODUCT_REVIEW_DAYS = 7;

    private final BusinessDayCalculator businessDays;
    private final AdminProperties adminProperties;

    /** 입점 심사 · 변경 요청 · 탈퇴 · 계약 검토 · 중단 · 조기 마감 · 세금계산서 확인 · 신고 · 삭제 요청 · 게시물 수정 확인 — 접수 + 3영업일. */
    public LocalDateTime reviewDueAt(LocalDateTime receivedAt) {
        return receivedAt == null ? null : businessDays.dueAt(receivedAt, REVIEW_BUSINESS_DAYS);
    }

    /** 계약 해지 요청 — 접수 + 3영업일과 공구 시작 시각 중 이른 쪽. */
    public LocalDateTime terminationDueAt(LocalDateTime requestedAt, LocalDateTime groupBuyStartAt) {
        LocalDateTime due = reviewDueAt(requestedAt);
        return due == null || groupBuyStartAt == null || due.isBefore(groupBuyStartAt) ? due : groupBuyStartAt;
    }

    /** 1:1 문의 답변 — 보통 문의는 영업일 24시간, 반려 이의 · 정지 소명 · 브랜드에 확인을 부탁한 문의(AJ-28)는 접수 + 3영업일. */
    public LocalDateTime inquiryDueAt(OneToOneInquiry inquiry) {
        return inquiryDueAt(inquiry.getCreatedAt(), inquiry.getClaimId() != null || inquiry.getSanctionId() != null
                || inquiry.getBrandCheckRequestedAt() != null);
    }

    /** @param extended 반려 이의(claimId) · 정지 소명(sanctionId) · 브랜드 확인 요청(brandCheckRequestedAt) — 접수 + 3영업일 */
    public LocalDateTime inquiryDueAt(LocalDateTime createdAt, boolean extended) {
        if (createdAt == null) {
            return null;
        }
        return extended ? reviewDueAt(createdAt)
                : businessDays.plusBusinessSeconds(createdAt, adminProperties.getInquirySlaHours() * 3600L);
    }

    /** 상품 재검토 — 브랜드가 마지막으로 고친 날 + 7일(그날 23:59:59). */
    public LocalDateTime productReviewDueAt(Instant brandEditedAt) {
        return brandEditedAt == null ? null : BusinessDayCalculator.endOfDayAfter(
                LocalDateTime.ofInstant(brandEditedAt, ZoneId.systemDefault()), PRODUCT_REVIEW_DAYS);
    }

    /**
     * 환불 기한(68 계획 · AH-31 · AH-5) — 환불 대기로 만든 날 + 3영업일. 교환을 환불로 바꾼 건은 바꾼 날, 결제액을 넘는 계좌 송금은 환불계좌를
     * 등록한 날이 기산점이다(호출자가 넘긴다).
     */
    public LocalDateTime refundDueAt(LocalDateTime basis) {
        return reviewDueAt(basis);
    }

    /** 지연배상 연 이율(전자상거래법 시행령 제21조의3 — 연 15%). */
    public static final java.math.BigDecimal DELAY_COMPENSATION_RATE = new java.math.BigDecimal("0.15");

    /**
     * 지연배상금(AH-5) — 환불액 × 연 15% × 늦은 날수 ÷ 365, 원 미만 올림. 늦은 날수 = 기한 다음 날부터 환불한 날(아직이면 오늘)까지.
     * 기한 안이면 0.
     */
    public static long delayCompensation(long amount, LocalDateTime dueAt, LocalDateTime refundedAtOrNow) {
        if (amount <= 0 || dueAt == null || refundedAtOrNow == null || !refundedAtOrNow.isAfter(dueAt)) {
            return 0;
        }
        long days = Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(dueAt.toLocalDate(), refundedAtOrNow.toLocalDate()));
        return java.math.BigDecimal.valueOf(amount).multiply(DELAY_COMPENSATION_RATE).multiply(java.math.BigDecimal.valueOf(days))
                .divide(java.math.BigDecimal.valueOf(365), 0, java.math.RoundingMode.CEILING).longValue();
    }

    /** 기한이 지났는가 — 기한이 없으면 false. */
    public static boolean isOverdue(LocalDateTime dueAt, LocalDateTime now) {
        return dueAt != null && dueAt.isBefore(now);
    }
}
