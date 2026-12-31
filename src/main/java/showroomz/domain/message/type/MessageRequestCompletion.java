package showroomz.domain.message.type;

/** 요청이 완료된 까닭(68 계획 3-17 · AJ-51 ④) — 이 세 가지로만 「답할 것」에서 빠진다. */
public enum MessageRequestCompletion {
    /** 운영자가 그 요청에 답함. */
    REPLIED,
    /** 계약 · 공구 · 상품 같은 관리 화면에서 처리함. */
    HANDLED,
    /** [확인 완료]. */
    CONFIRMED
}
