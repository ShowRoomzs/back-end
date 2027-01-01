package showroomz.domain.inquiry.type;

/** 브랜드 확인의 지금 상태(68 계획 · AJ-28 · AK-44). */
public enum InquiryBrandCheckState {
    /** 브랜드의 답을 기다린다 — 「브랜드 확인 중」. */
    REQUESTED,
    /** 「브랜드 답변 도착」. */
    ANSWERED,
    /** 브랜드의 답 없이 끝났다 — 운영팀이 먼저 소비자에게 답했거나 소비자가 문의를 지웠다. */
    CLOSED
}
