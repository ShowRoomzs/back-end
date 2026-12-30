package showroomz.api.admin.market.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 브랜드 입점 반려 사유 6종 — 이름은 신청자 메일에 그대로 나가므로 어드민 반려 창과 같게 둔다(AF-19). */
@Getter
@AllArgsConstructor
public enum RejectionReasonType {
    INSUFFICIENT_DOCUMENTS("첨부 서류 불량·누락"),
    BUSINESS_REG_NUMBER_MISMATCH("사업자등록번호 불일치"),
    MAIL_ORDER_REPORT_INCOMPLETE("통신판매업 신고 미완료"),
    BANK_ACCOUNT_ERROR("계좌 정보 오류"),
    DUPLICATE_APPLICATION("중복 신청"),
    OTHER("기타");

    private final String description;
}
