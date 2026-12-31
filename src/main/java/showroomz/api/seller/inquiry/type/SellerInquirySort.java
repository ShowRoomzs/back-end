package showroomz.api.seller.inquiry.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 목록 정렬 (§23-2) — 기본은 답변 기한 순(답변 대기 먼저 · 기한이 빠른 것부터)이다. */
@Getter
@AllArgsConstructor
public enum SellerInquirySort {

    WAITING_FIRST("답변 기한 순"),
    CREATED_AT("등록일순");

    private final String description;
}
