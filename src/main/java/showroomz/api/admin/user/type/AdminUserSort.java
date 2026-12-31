package showroomz.api.admin.user.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 소비자 목록 정렬 5종(1226 AF-48). 탈퇴한 소비자는 어떤 정렬에서도 맨 아래고, 값이 같으면 최근 가입 순이다. */
@Getter
@AllArgsConstructor
public enum AdminUserSort {

    /** 기본값 — 기한 있는 운영팀 할 일(기한 이른 순) → 브랜드가 할 일만 → 할 일 없음 */
    TODO_FIRST("확인할 일 먼저"),

    /** 누적 주문 많은 순 */
    ORDER_COUNT_DESC("누적 주문 많은 순"),

    /** 반품 · 교환이 접수된 주문이 많은 순 */
    CLAIM_COUNT_DESC("반품 · 교환 많은 순"),

    /** 마지막 결제가 늦은 순 — 주문이 없으면 맨 뒤 */
    RECENT_ORDER("최근 주문 순"),

    /** 가입일이 늦은 순 */
    RECENT_JOINED("최근 가입 순"),

    /** @deprecated 회원번호순 — 새 화면에는 없다. 이미 보내는 클라이언트를 위해 받는다. */
    @Deprecated
    MEMBER_NO("회원번호순");

    private final String description;
}
