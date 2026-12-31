package showroomz.domain.contract.type;

/** 어드민 계약 첫 화면의 글자 줄 4개(68 계획 · AG-23) — 한 계약은 한 묶음에만 있다. */
public enum AdminContractBoardGroup {
    /** 운영팀이 할 일 — 숫자가 왼쪽 메뉴와 같다 */
    TODO,
    /** 운영팀이 할 일이 아닌 진행 중 계약 — 서명 기한이 하루 넘게 남음 · 검토 반려 · 이용 정지로 멈춤 */
    WAITING,
    /** 계약 성립 */
    CONCLUDED,
    /** 거절 · 만료 · 취소 · 해지 */
    CLOSED
}
