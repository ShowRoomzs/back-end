package showroomz.global.privacy;

/** 누구의 정보를 봤는가 — {@code target_ids} 가 가리키는 값의 종류. */
public enum PrivacyTarget {
    CREATOR, BRAND, USER, CREATOR_APPLICATION, SELLER_APPLICATION, CHANGE_REQUEST, ORDER, CLAIM, REFUND, SETTLEMENT,
    INQUIRY, PRODUCT_INQUIRY,
    /** 게시물 상세 — 신고자 이름이 나온다(68 계획 · AF-42 12.28 범위). */
    POST,
    /** 게시물 신고 목록 · 처리 — 신고자 이름(AF-42). */
    POST_REPORT,
    /** 계약서 글 · 생성본 — 당사자 연락처 · 주소가 나온다(68 계획 · AG-25). */
    CONTRACT,
    /** 운영팀 채널 정보 — 담당자 이름 · 휴대폰(68 계획 · AJ-55). id 는 스레드. */
    OPERATOR_CHANNEL,
    /** 전체 메시지 상세 — 받은 곳의 담당자 이름 · 휴대폰(68 계획 · AJ-52). */
    BROADCAST
}
