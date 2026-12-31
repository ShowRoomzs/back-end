package showroomz.api.seller.contract.type;

/** 파트너 계약 목록 「다음 할 일」 표시 종류(1226 AK-21) — 문구는 화면이 고른다. */
public enum ContractNextActionType {
    /** 작성중 — 「이어 작성」. */
    CONTINUE_DRAFT,
    /** 검토 대기 — 「운영팀 검토 중」. */
    WAIT_REVIEW,
    /** 검토 반려 — 「수정 후 다시 요청」. */
    FIX_AND_RESUBMIT,
    /** 서명 진행중 · 내 서명 전 — 「서명 MM.dd HH:mm」. */
    SIGN,
    /** 서명 진행중 · 내 서명 완료 — 「내 서명 완료」. */
    MY_SIGNED,
    /** 공구 생성 대기 — 「양측 서명 완료」. */
    BOTH_SIGNED,
    /** 체결완료 · 고정 지급비 기한이 남음 — 「고정 지급비 MM.dd까지」. */
    FIXED_FEE_DUE,
    /** 체결완료 — 「서명 완료」. */
    SIGNED,
    /** 만료 — 「기한 경과」. */
    PASSED,
    /** 거절 · 취소 — 「—」. */
    NONE
}
