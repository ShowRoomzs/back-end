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

    /** 1:1 문의 답변 — 보통 문의는 영업일 24시간, 반려 이의 · 정지 소명은 접수 + 3영업일. */
    public LocalDateTime inquiryDueAt(OneToOneInquiry inquiry) {
        return inquiryDueAt(inquiry.getCreatedAt(), inquiry.getClaimId() != null || inquiry.getSanctionId() != null);
    }

    /** @param appeal 반려 이의(claimId) 또는 정지 소명(sanctionId) */
    public LocalDateTime inquiryDueAt(LocalDateTime createdAt, boolean appeal) {
        if (createdAt == null) {
            return null;
        }
        return appeal ? reviewDueAt(createdAt)
                : businessDays.plusBusinessSeconds(createdAt, adminProperties.getInquirySlaHours() * 3600L);
    }

    /** 상품 재검토 — 브랜드가 마지막으로 고친 날 + 7일(그날 23:59:59). */
    public LocalDateTime productReviewDueAt(Instant brandEditedAt) {
        return brandEditedAt == null ? null : BusinessDayCalculator.endOfDayAfter(
                LocalDateTime.ofInstant(brandEditedAt, ZoneId.systemDefault()), PRODUCT_REVIEW_DAYS);
    }

    /** 기한이 지났는가 — 기한이 없으면 false. */
    public static boolean isOverdue(LocalDateTime dueAt, LocalDateTime now) {
        return dueAt != null && dueAt.isBefore(now);
    }
}
