package showroomz.domain.member.common.type;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 어드민 회원 목록 · 상세의 할 일(1226 AF-30 · 33 · 39 · 48). 조건은 각 업무 화면의 큐와 같다 — 여기서 줄면 거기서도 준다.
 *
 * <p>선언 순서가 표시 순서다 — 운영팀이 할 일 먼저, 기한이 없는 두 가지(지급 실패 · 채널 안 읽음)는 운영팀 할 일의 맨 뒤이고 그 안에서는
 * 지급 실패가 앞선다.
 */
@Getter
public enum MemberTodoType {

    // 운영팀이 할 일
    WITHDRAWAL_REVIEW("탈퇴 승인", true, "MEMBER"),
    GROUP_BUY_OPEN_REVIEW("공구 오픈 승인", true, "GROUP_BUYS", "queue", "OPEN_REVIEW"),
    GROUP_BUY_SUSPEND_REQUEST("공구 중단 요청", true, "GROUP_BUYS", "queue", "SUSPEND_REQUEST"),
    GROUP_BUY_EARLY_CLOSE_REQUEST("공구 조기 마감 요청", true, "GROUP_BUYS", "queue", "EARLY_CLOSE_REQUEST"),
    GROUP_BUY_APPEAL_REVIEW("공구 소명 검토", true, "GROUP_BUYS", "queue", "APPEAL_REVIEW"),
    GROUP_BUY_POST_FIX_REVIEW("공구 게시물 수정 확인", true, "GROUP_BUYS", "queue", "POST_FIX_REVIEW"),
    POST_REPORT_REVIEW("게시물 신고 검토", true, "POSTS", "tab", "REPORTED"),
    POST_APPEAL_REVIEW("게시물 이의 신청 심사", true, "POSTS", "tab", "UNDER_REVIEW"),
    CONTRACT_REVIEW("계약 검토", true, "CONTRACTS", "queue", "REVIEW"),
    CONTRACT_SIGNATURE_CHECK("계약 서명 확인", true, "CONTRACTS", "queue", "SIGNATURE"),
    CONTRACT_TERMINATION_REVIEW("계약 해지 요청", true, "CONTRACTS", "queue", "TERMINATION"),
    BUSINESS_INFO_CHANGE("사업자 정보 변경 요청", true, "CHANGE_REQUESTS", "status", "PENDING", "type", "BUSINESS_INFO"),
    /** 개인사업자로 · 비사업자로 — 두 유형이라 유형으로 거르지 않는다. */
    BUSINESS_TYPE_CHANGE("사업자 구분 변경 요청", true, "CHANGE_REQUESTS", "status", "PENDING"),
    TAX_TYPE_CHANGE("과세유형 변경 요청", true, "CHANGE_REQUESTS", "status", "PENDING", "type", "CREATOR_TAX_TYPE"),
    SETTLEMENT_ACCOUNT_CHANGE("정산 계좌 변경 요청", true, "CHANGE_REQUESTS", "status", "PENDING"),
    PRODUCT_REVIEW("상품 재검토", true, "PRODUCTS", "displayStatus", "PENDING_REVIEW"),
    PRODUCT_INQUIRY_DELETE("상품 문의 삭제 요청", true, "PRODUCT_INQUIRIES", "status", "DELETE_REQUESTED"),
    /** SHOWROOMZ 가 브랜드에 발행한다 — 옛 이름 「세금계산서 발행 대기」. */
    BRAND_TAX_INVOICE_PENDING("수수료 세금계산서 발행", true, "SETTLEMENTS", "tab", "EVIDENCE"),
    TAX_INVOICE_VERIFY("세금계산서 확인", true, "SETTLEMENTS", "tab", "EVIDENCE"),
    TAX_TYPE_CHECK("과세유형 확인", true, "MEMBER"),
    /** 정지 소명 — 소비자의 이의 신청. */
    SANCTION_APPEAL_REVIEW("이의 신청 검토", true, "INQUIRIES", "status", "WAITING"),
    INQUIRY_ANSWER("1:1 문의 답변", true, "INQUIRIES", "status", "WAITING"),
    REFUND_RETRY("환불 실패 재시도", true, "REFUNDS", "tab", "FAILED"),
    PAYOUT_FAILED("지급 실패", true, "SETTLEMENTS", "tab", "PAYOUT_FAILED"),
    OPERATOR_THREAD_UNREAD("운영팀 채널 안 읽음", true, "THREAD"),

    // 브랜드가 할 일
    CANCEL_RESPONSE_PENDING("취소 요청 응답 대기", false, "ORDERS", "tab", "CANCEL", "cancelRequested", "true"),
    SHIP_OVERDUE("발송 기한 경과", false, "ORDERS", "shipOverdue", "true"),
    INSPECTION_PENDING("검수 대기", false, "CLAIMS", "tab", "INSPECTION"),
    RESHIP_PENDING("재발송 대기", false, "CLAIMS", "tab", "RESHIP"),
    SETTLEMENT_ADJUSTING("조정 협의", false, "SETTLEMENTS", "tab", "ADJUSTING"),
    PRODUCT_INQUIRY_UNANSWERED("상품 문의 미답변", false, "PRODUCT_INQUIRIES", "status", "WAITING"),

    // 인플루언서가 할 일
    CONTRACT_SIGN("계약 서명", false, "CONTRACTS", "tab", "SIGNING"),
    GROUP_BUY_POST_WRITE("공구 게시물 작성", false, "GROUP_BUYS", "tab", "PREPARING"),
    GROUP_BUY_POST_RESUBMIT("공구 게시물 다시 올리기", false, "GROUP_BUYS", "tab", "PREPARING"),
    GROUP_BUY_POST_HIDDEN_FIX("노출 중지된 공구 게시물 고치기", false, "GROUP_BUYS"),
    POST_HIDDEN_FIX("노출 중지된 일반 게시물 고치기", false, "POSTS", "tab", "SUSPENDED"),
    EXTENSION_RESPOND("기간 연장 답하기", false, "GROUP_BUYS", "tab", "IN_PROGRESS"),
    ADJUSTMENT_RESPOND("정산 조정 답하기", false, "SETTLEMENTS", "tab", "ADJUSTING"),
    TAX_INVOICE_ISSUE("세금계산서 발행", false, "SETTLEMENTS", "tab", "EVIDENCE");

    private final String label;
    /** true = 운영팀이 할 일, false = 회원이 할 일 */
    private final boolean operator;
    /** 이동할 어드민 화면 */
    private final String target;
    /** 그 화면 목록에 붙일 조건 — 회원 조건은 읽는 쪽이 더한다. */
    private final Map<String, String> query;

    MemberTodoType(String label, boolean operator, String target, String... pairs) {
        this.label = label;
        this.operator = operator;
        this.target = target;
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        this.query = java.util.Collections.unmodifiableMap(map);
    }

    public String getTone() {
        return operator || this == SHIP_OVERDUE ? "WARNING" : "NEUTRAL";
    }
}
