package showroomz.api.admin.productinquiry.type;

import lombok.AllArgsConstructor;
import lombok.Getter;
import showroomz.domain.inquiry.type.InquiryExposureStatus;
import showroomz.domain.inquiry.type.InquiryStatus;

/** 목록 상태 탭 (§18-2) — 배타적 단일선택. 기본 진입 탭은 전체다. */
@Getter
@AllArgsConstructor
public enum AdminProductInquiryStatusFilter {

    ALL("전체", null, null),
    WAITING("답변 대기", InquiryStatus.WAITING, InquiryExposureStatus.NORMAL),
    /** 답변 대기 가운데 답변 기한이 지난 것(68 계획 · AJ-30 ②). */
    ANSWER_OVERDUE("답변 기한 지남", InquiryStatus.WAITING, InquiryExposureStatus.NORMAL),
    ANSWERED("답변 완료", InquiryStatus.ANSWERED, InquiryExposureStatus.NORMAL),
    /** 처리할 삭제 요청만. */
    DELETE_REQUESTED("삭제 요청", null, InquiryExposureStatus.DELETE_REQUESTED),
    /** 지금까지 들어온 삭제 요청 전부 — 처리한 것 포함(「삭제 요청」 탭 · AJ-32 ②). */
    DELETE_REQUEST_ALL("삭제 요청 전체", null, null),
    DELETED("삭제", null, InquiryExposureStatus.DELETED);

    private final String description;
    private final InquiryStatus status;
    private final InquiryExposureStatus exposureStatus;
}
