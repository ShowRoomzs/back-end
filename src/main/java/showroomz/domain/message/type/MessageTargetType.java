package showroomz.domain.message.type;

/** 운영팀 채널 요청의 대상(68 계획 3-17 · AJ-51) — 어드민 화면이 그 상세로 가는 링크를 만든다. */
public enum MessageTargetType {
    PRODUCT,
    /** 상품 문의 1건. */
    PRODUCT_INQUIRY,
    CONTRACT,
    GROUP_BUY,
    /** 일반 게시물. */
    POST,
    /** 반품 · 교환 1건. */
    CLAIM
}
