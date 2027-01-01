package showroomz.domain.notification.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 알림 유형 — 한 곳에서만 늘린다(1017 설계서 1-2 · 1-3 · 1-4 · 1-5). 유형이 화면 분류(category) · 광고성 여부를 든다.
 *
 * <p><b>광고성</b> 4종(팔로우 쇼룸 새 공구 · 새 게시물 · 공구 마감 임박 · 혜택)만 수신 동의가 있어야 행이 생기고, 푸시는 제목 앞
 * 「(광고)」 · 야간(21~08시) 미발송 · 새 게시물은 하루 묶음이다. 그 밖은 거래 · 서비스 알림이라 끌 수 없다.
 */
@Getter
@RequiredArgsConstructor
public enum NotificationType {

    // ── 소비자(C11) ─────────────────────────────────────────────────────────
    ORDER_SHIPPED("주문", false),
    ORDER_DELIVERED("주문", false),
    ORDER_CONFIRM_D1("주문", false),
    CANCEL_REQUEST_APPROVED("주문", false),
    CANCEL_REQUEST_REJECTED("주문", false),
    /** 배송 추적 정지 — 재발송 · 환불 선택이 열렸다(통합 요청 C5 · 1021 기-15). 할 일 기한 = 선택 기한(배송완료 미확인 자동 구매확정). */
    ORDER_STALL_CHOICE_OPENED("주문", false),
    CLAIM_COLLECT_INVOICE_NEEDED("반품·교환", false),
    /** 회수 송장 미등록 — 등록 기한이 지나 반품 · 교환 신청이 자동 취소됐다(통합 요청 C6). */
    CLAIM_INVOICE_EXPIRED("반품·교환", false),
    CLAIM_RESHIP_FEE_NEEDED("반품·교환", false),
    /** 반려 상품 재발송비 미결제 고지(12-03_1 수정요청 C · 약관 제24조③) — 회차마다 1건. 「마지막 고지일부터 3개월이 지나면 폐기될 수 있음」. */
    CLAIM_STORAGE_NOTICE("반품·교환", false),
    CLAIM_INSPECTION_PASSED("반품·교환", false),
    CLAIM_INSPECTION_REJECTED("반품·교환", false),
    /** 운임 환급 초과분 계좌 송금 완료(1021 설계서 4-5) — 「계좌로 N원을 송금했어요」. */
    CLAIM_REFUND_TRANSFERRED("반품·교환", false),
    /** 환불계좌 등록 요청(68 계획 · AH-32) — 처음 요청 · 다시 요청(사유) · 7일마다 재알림(모두 3번). */
    REFUND_ACCOUNT_REQUESTED("반품·교환", false),
    REFUND_COMPLETED("주문", false),
    INQUIRY_ANSWERED("문의", false),
    /** 1:1 문의 처리 경과 통지 — 접수 + 3영업일 미답변(소비자 불만 · 분쟁 처리 기한 · 수정요청 C). */
    INQUIRY_IN_PROGRESS("문의", false),
    FOLLOW_GROUP_BUY_OPENED("쇼룸", true),
    FOLLOW_POST_PUBLISHED("쇼룸", true),
    GROUP_BUY_ENDING_D1("쇼룸", true),
    /** 혜택 · 이벤트 — 발송 수단(어드민 공지 푸시)이 아직 없다. 유형만 예약(12절 Q4). */
    BENEFIT("혜택", true),
    USER_ACCOUNT_SUSPENDED("계정", false),
    USER_ACCOUNT_RELEASED("계정", false),
    MARKETING_CONSENT_CHANGED("계정", false),
    /** 마케팅 수신 동의 2년 재확인 통지(정보통신망법 시행령 제62조의3 · 수정요청 C). */
    MARKETING_CONSENT_RECONFIRM("계정", false),
    /** 신고가 닫힘(68 계획 · AJ-15) — 「신고하신 게시물의 검토를 마쳤어요」. 조치 내용은 적지 않는다. */
    POST_REPORT_REVIEWED("서비스", false),
    TERMS_CHANGED("서비스", false),
    /** 알렸던 개정의 등록 취소(68 계획 · AJ-9) — 「… 변경이 취소됐어요 / 지금 약관이 그대로 이어져요」 */
    TERMS_CHANGE_CANCELED("서비스", false),

    // ── 파트너센터 · 쇼룸 스튜디오(16 알림 표 · 14 H1a) ─────────────────────────
    PRODUCT_UNLISTED_BY_ADMIN("상품", false),
    PRODUCT_RELISTED_BY_ADMIN("상품", false),

    CONNECTION_REQUESTED("연결", false),
    CONNECTION_ACCEPTED("연결·소통", false),
    CONNECTION_REJECTED("연결·소통", false),
    /** 스튜디오 — 대화방으로 제안서가 옴(61 설계서 10-1). */
    PROPOSAL_RECEIVED("연결", false),
    /** 스튜디오 — 답을 기다리는 제안서를 브랜드가 고침(71 계획 3-10). 건마다 하루 하나. */
    PROPOSAL_MODIFIED("연결", false),
    /** 브랜드 — 제안 수락 · 거절. */
    PROPOSAL_ACCEPTED("연결·소통", false),
    PROPOSAL_REJECTED("연결·소통", false),
    /** 브랜드 — 공구 전용 링크 제안에서 연락처를 남기고 수락함(69 계획 3-9). */
    PROPOSAL_CONTACT_LEFT("연결·소통", false),
    OPERATOR_CHANNEL_REPLY("연결·소통", false),
    /** 브랜드 — 소비자 문의 확인 요청(68 계획 AK-44). 「운영팀이 답변했어요」 대신 이 알림만 간다. */
    CONSUMER_INQUIRY_CHECK("연결·소통", false),
    /** 브랜드 · 인플루언서 — 운영팀 공지(68 계획 AK-48 ②). 제목은 운영팀이 쓴 그대로 · 이메일 없음. */
    OPERATOR_BROADCAST("연결·소통", false),

    CONTRACT_REVIEW_PASSED("계약", false),
    CONTRACT_REVIEW_REJECTED("계약", false),
    CONTRACT_SIGNATURE_REQUESTED("계약", false),
    CONTRACT_COUNTERPARTY_SIGNED("계약", false),
    CONTRACT_DECLINED("계약", false),
    CONTRACT_CONCLUDED("계약", false),
    CONTRACT_EXPIRED("계약", false),
    CONTRACT_CANCELED_BY_ADMIN("계약", false),
    CONTRACT_RESEND_HANDLED("계약", false),
    CONTRACT_SIGN_DEADLINE_D1("계약", false),
    /** [폐기] 고정 지급비 지급 기록(수정요청 J-6) — 새로 보내지 않는다. 이미 저장된 알림을 읽으려고 남긴다. */
    CONTRACT_FIXED_FEE_PAID("계약", false),
    /** 사전 검수 초안 도착 — 브랜드는 3영업일 안에 회신해야 한다(B-13). */
    CONTRACT_DRAFT_SUBMITTED("계약", false),
    /** 사전 검수 수정 요청 — 인플루언서에게(B-13). */
    CONTRACT_DRAFT_REVISION_REQUESTED("계약", false),
    /** 사전 검수 승인 — 인플루언서에게(1220 Y-22). */
    CONTRACT_DRAFT_APPROVED("계약", false),
    /** 사전 검수 승인 간주 — 양측(B-13). */
    CONTRACT_DRAFT_DEEMED_APPROVED("계약", false),
    /** 양측 서명 완료 · 계약 성립(1021 기-05). */
    CONTRACT_ESTABLISHED("계약", false),
    /** 상대가 해지를 요청했다(1021 설계서 1-4) — 의견은 운영팀 채널. */
    CONTRACT_TERMINATION_REQUESTED("계약", false),
    /** 해지 요청을 운영팀이 반려 — 양측(1220 Y-23). 계약은 그대로. */
    CONTRACT_TERMINATION_REJECTED("계약", false),
    /** 해지 처리됨 — 양측. */
    CONTRACT_TERMINATED("계약", false),

    GROUP_BUY_POST_SUBMITTED("공구", false),
    GROUP_BUY_POST_APPROVED("공구", false),
    GROUP_BUY_POST_REJECTED("공구", false),
    GROUP_BUY_POST_HIDDEN("공구", false),
    GROUP_BUY_POST_UNHIDDEN("공구", false),
    GROUP_BUY_EXTENSION_REQUESTED("공구", false),
    GROUP_BUY_EXTENSION_ACCEPTED("공구", false),
    GROUP_BUY_EXTENSION_REJECTED("공구", false),
    GROUP_BUY_EXTENSION_EXPIRED("공구", false),
    GROUP_BUY_SUSPENSION_REQUESTED("공구", false),
    GROUP_BUY_EARLY_CLOSE_REQUESTED("공구", false),
    GROUP_BUY_REQUEST_APPROVED("공구", false),
    GROUP_BUY_REQUEST_REJECTED("공구", false),
    GROUP_BUY_ADMIN_SUSPENSION_NOTICED("공구", false),
    GROUP_BUY_ADMIN_SUSPENSION_WITHDRAWN("공구", false),
    GROUP_BUY_SUSPENDED_BY_ADMIN("공구", false),
    GROUP_BUY_OPENED("공구", false),
    GROUP_BUY_ENDED("공구", false),

    ORDER_DELIVERED_BY_ADMIN("판매", false),
    ORDER_INVOICE_BY_ADMIN("판매", false),
    ORDER_OPERATOR_REFUND("판매", false),
    CLAIM_OPENED_BY_ADMIN("판매", false),
    /** 추적 정지 소비자 선택(1021 기-15) — 「소비자가 재발송/환불을 선택했어요」. */
    ORDER_STALL_CHOICE_MADE("판매", false),
    /** 폐지(2026-11-10 자동 승인 없음) — 이미 쌓인 알림 행 때문에 남긴다. */
    CANCEL_AUTO_APPROVED("판매", false),
    /** 응답 마감이 지난 취소 요청을 운영팀이 브랜드 확인 후 승인했다(2026-11-10). */
    CANCEL_APPROVED_BY_ADMIN("판매", false),
    /** 반품 검수 기한(돌려받은 날 + 2영업일) 경과로 시스템이 승인했다 — 환불이 진행된다(2026-11-10). */
    CLAIM_INSPECTION_AUTO_APPROVED("판매", false),
    RETURN_DETECTED("판매", false),
    TRACKING_STALLED("판매", false),

    SETTLEMENT_CREATED("정산", false),
    /** 확인 기간 중 환불 재계산(1021 기-13) — 금액이 바뀌고 확인 기간이 다시 시작됐다. */
    SETTLEMENT_RECALCULATED("정산", false),
    SETTLEMENT_CONFIRMED("정산", false),
    SETTLEMENT_PAID("정산", false),
    /** 내 몫 지급 실패(브랜드 1220 Y-23 · 인플루언서 AI-3) — 정산 계좌를 확인할 차례. */
    SETTLEMENT_PAYOUT_FAILED("정산", false),
    REWARD_PAID("정산", false),
    CLAWBACK_APPLIED("정산", false),
    TAX_INVOICE_NEEDED("정산", false),
    TAX_INVOICE_VERIFIED("정산", false),
    TAX_INVOICE_REJECTED("정산", false),
    /** 간이과세자(발급 불가) 현금영수증(2026-12-10 2-2) — 인플루언서 제출 요청 · 브랜드 확인 요청 · 확인 · 반려. */
    CASH_RECEIPT_NEEDED("정산", false),
    /** 지난달 원천징수액이 있는 브랜드에게 매월 1일 10:00 — 원천세 신고 · 납부 안내(68 계획 3-3 · AI-32 ④). target = 정산 관리 · sub = YYYY-MM. */
    WITHHOLDING_REPORT_DUE("정산", false),
    CASH_RECEIPT_SUBMITTED("정산", false),
    CASH_RECEIPT_CONFIRMED("정산", false),
    /** 현금영수증이 2영업일 지나 자동으로 확인됐다 — 브랜드에게(1220 Y-23). */
    CASH_RECEIPT_AUTO_CONFIRMED("정산", false),
    CASH_RECEIPT_REJECTED("정산", false),
    ADJUSTMENT_REQUESTED("정산", false),
    ADJUSTMENT_COUNTERED("정산", false),
    ADJUSTMENT_REJECTED("정산", false),
    ADJUSTMENT_AGREED("정산", false),
    ADJUSTMENT_DEADLINE_D1("정산", false),
    ADJUSTMENT_EXPIRED("정산", false),
    /** 상대가 조정 요청을 철회했다(1021 기-14). */
    ADJUSTMENT_WITHDRAWN("정산", false),

    INQUIRY_DELETE_APPROVED("문의", false),
    INQUIRY_DELETE_REJECTED("문의", false),
    /** 오늘까지 답변할 상품 문의 — 기한 날 10:00 브랜드마다 한 번(68 계획 · AK-45). */
    PRODUCT_INQUIRY_ANSWER_DUE("문의", false),

    CHANGE_REQUEST_APPROVED("기본정보", false),
    CHANGE_REQUEST_REJECTED("기본정보", false),
    WITHDRAWAL_APPROVED("기본정보", false),
    WITHDRAWAL_REJECTED("기본정보", false),
    ACCOUNT_VERIFICATION_FAILED("기본정보", false),
    BUSINESS_TYPE_CHANGE_APPROVED("기본정보", false),
    BUSINESS_TYPE_CHANGE_REJECTED("기본정보", false),
    /** 과세유형 변경 요청 승인 · 반려 · 온보딩 과세유형을 운영팀이 바꿈(1226 AF-46 · 확인 · 반려 알림은 없앴고 예전 행만 읽는다). */
    TAX_TYPE_CHANGE_APPROVED("기본정보", false),
    TAX_TYPE_CHANGE_REJECTED("기본정보", false),
    TAX_TYPE_CORRECTED("기본정보", false),
    TAX_TYPE_VERIFIED("기본정보", false),
    TAX_TYPE_REJECTED("기본정보", false),
    /** 정산 계좌 변경 요청 승인 · 반려(1021 기-22). */
    ACCOUNT_CHANGE_APPROVED("기본정보", false),
    ACCOUNT_CHANGE_REJECTED("기본정보", false),

    ACCOUNT_SUSPENDED("계정", false),
    ACCOUNT_RELEASED("계정", false),
    /** 상대 정지로 체결 · 오픈이 보류 · 재개(8-7) — 정지 사실 · 사유는 문장에 넣지 않는다. */
    COUNTERPARTY_HOLD_STARTED("계약", false),
    COUNTERPARTY_HOLD_RESUMED("계약", false);

    /** 화면 분류 태그 — 스튜디오 「계약 · 공구 · 연결 · 정산」 · 소비자 아이콘 분기. */
    private final String category;
    /** 광고성 — 수신 동의 필요 · (광고) 표기 · 야간 미발송. */
    private final boolean advertising;
}
