package showroomz.domain.post.type;

/** 어드민 게시물 목록 거르기 (§54-2 · 68 계획 AJ-38 · 39) — 「이의 신청」이 {@link #UNDER_REVIEW}, 「삭제됨」이 {@link #CLOSED}다 */
public enum PostMonitoringTab {
    ALL, REPORTED, SUSPENDED, UNDER_REVIEW, CLOSED,
    /** 게시 중 — 대기 신고 없음 */
    PUBLISHED,
    /** 종료 — 끝난 공구의 게시물 */
    ENDED,
    /** 비공개 — 탈퇴한 인플루언서의 게시물 */
    PRIVATE,
    /** 처리할 게시물 — 신고 접수 + 이의 신청 심사 중(왼쪽 메뉴 숫자와 같다) · 기한순 */
    TODO,
    /** 처리한 게시물 — 신고나 이의가 있었고 지금은 처리할 것이 없는 게시물 · 최근 처리한 순 */
    HANDLED
}
