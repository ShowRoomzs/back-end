package showroomz.domain.inquiry.type;

/** 브랜드의 답 없이 끝난 까닭 — 카드 아래 안내가 갈린다. */
public enum InquiryBrandCheckCloseReason {
    /** 「운영팀이 소비자에게 답변했어요. 답변하지 않아도 돼요.」 */
    CONSUMER_ANSWERED,
    INQUIRY_DELETED
}
