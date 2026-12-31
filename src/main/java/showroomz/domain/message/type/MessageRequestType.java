package showroomz.domain.message.type;

import lombok.Getter;

import java.util.Set;

/**
 * 운영팀 채널로 보내는 요청의 이름(68 계획 3-17 · AJ-51) — 화면이 붙이고 사람이 고르지 않는다. 대상은 없어도 되지만 보내면 그 요청에 맞는
 * 종류여야 한다.
 */
@Getter
public enum MessageRequestType {
    PRODUCT_RELIST("상품 다시 진열 요청", MessageTargetType.PRODUCT),
    PRODUCT_STOP_SALE("상품 판매 중지 요청", MessageTargetType.PRODUCT),
    PRODUCT_INQUIRY_RESTORE("상품 문의 되돌리기 요청", MessageTargetType.PRODUCT_INQUIRY),
    CONTRACT_INQUIRY("계약 문의", MessageTargetType.CONTRACT),
    POST_REPORT("게시물 신고", MessageTargetType.GROUP_BUY),
    POST_HIDE_INQUIRY("노출 중지 문의", MessageTargetType.GROUP_BUY, MessageTargetType.POST),
    GROUP_BUY_SUSPENSION_OPINION("공구 중단 의견", MessageTargetType.GROUP_BUY),
    RETURN_INSPECTION_INQUIRY("반품 검수 문의", MessageTargetType.CLAIM),
    SANCTION_APPEAL("이용 정지 이의 신청"),
    WITHDRAWAL_INQUIRY("탈퇴 문의"),
    PHONE_CHANGE("휴대폰 번호 변경 요청"),
    NAME_CHANGE("이름 변경 요청"),
    BUSINESS_INFO_CHANGE("사업자 정보 변경 요청"),
    ERROR_REPORT("오류 문의"),
    /** 계약 관리의 [서명 안내 다시 받기] 카드 — 서버만 붙인다. 화면이 보내는 메시지에는 쓸 수 없다. */
    SIGN_RESEND("서명 안내 다시 받기 요청", MessageTargetType.CONTRACT);

    private final String label;
    private final Set<MessageTargetType> targetTypes;

    MessageRequestType(String label, MessageTargetType... targetTypes) {
        this.label = label;
        this.targetTypes = Set.of(targetTypes);
    }

    public boolean isServerOnly() {
        return this == SIGN_RESEND;
    }
}
