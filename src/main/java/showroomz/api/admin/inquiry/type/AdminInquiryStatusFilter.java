package showroomz.api.admin.inquiry.type;

import lombok.AllArgsConstructor;
import lombok.Getter;
import showroomz.domain.inquiry.type.InquiryStatus;

/** 목록 상태 탭 (§17-2) — 기본 진입 탭은 전체다. */
@Getter
@AllArgsConstructor
public enum AdminInquiryStatusFilter {

    ALL("전체", null),
    /** 답변할 문의(68 계획 · AJ-26) — 접수이면서 반품·교환 이의(claimId)가 아닌 문의 · 답변 기한이 빠른 순. 메뉴 숫자와 같은 조건. */
    TO_ANSWER("답변할 문의", InquiryStatus.WAITING),
    WAITING("접수", InquiryStatus.WAITING),
    ANSWERED("답변 완료", InquiryStatus.ANSWERED);

    private final String description;
    private final InquiryStatus status;
}
