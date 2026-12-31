package showroomz.api.admin.common;

/**
 * 브랜드 · 인플루언서 목록 정렬 6가지(1226 AF-31 · 40) — 기본은 「확인할 일 먼저」. 탈퇴한 회원은 어떤 정렬에서도 맨 아래(최근 탈퇴 순)이고, 값이
 * 같으면 최근 가입 순 · 번호 큰 순이다. 순서는 {@link AdminMemberListPager}가 정한다.
 */
public enum AdminMemberListSort {
    /** 확인할 일 먼저 — 기한 있는 운영팀 할 일(기한 이른 순) → 지급 실패 → 기한 없는 운영팀 할 일 → 회원이 할 일 → 없음 */
    TODO_FIRST,
    /** 진행 중 공구 많은 순 */
    ACTIVE_GROUP_BUYS,
    /** 미정산액(인플루언서는 지급 전 리워드) 많은 순 */
    UNSETTLED_AMOUNT,
    /** 오래 미접속 순 — 접속 기록이 없으면 가입일로 센다 */
    LEAST_RECENT_LOGIN,
    /** 최근 가입 순 */
    RECENT_JOINED,
    /** 이름 순 — 한글 먼저 · 숫자와 영문은 뒤 */
    NAME,
    /** @deprecated 회원번호 순 — 새 화면에는 없다. 이미 보내는 클라이언트를 위해 받는다. */
    @Deprecated
    MEMBER_NO,
    /** @deprecated {@link #MEMBER_NO}와 같다. */
    @Deprecated
    BRAND_NO
}
