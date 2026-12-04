package showroomz.domain.order.type;

/** 거절 보류 상품의 보관 단계(35 설계서 1-9) — 저장하지 않는 파생값이다. */
public enum StoragePhase {
    /** 고지 2회 미만 — 보관 기한 미정. */
    NOTICE_PENDING,
    /** 보관 중. */
    STORING,
    /** 기한 경과 — 브랜드가 폐기를 기록할 수 있다(12-03_1 수정요청 C-2 · 파트너센터 {@code POST /v1/seller/claims/{id}/dispose}). 자동 종결은 없다. */
    EXPIRED
}
