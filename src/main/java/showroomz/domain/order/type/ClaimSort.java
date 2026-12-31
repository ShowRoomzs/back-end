package showroomz.domain.order.type;

/** 반품·교환 목록 정렬 셀렉트(어드민 06b · 38 설계서 7절 #3) — 없으면 탭의 기본 정렬. */
public enum ClaimSort {
    REQUESTED_DESC,
    REQUESTED_ASC,
    ELAPSED_ASC,
    /** 그 단계의 기한이 가까운 순(68 계획 · AH-28 ②) — 지난 것이 맨 위, 기한이 없거나 멈춘 것이 맨 아래. */
    DUE_ASC
}
