package showroomz.domain.contract.type;

/** 파트너 목록 정렬(설계서 4-1). */
public enum ContractSortType {
    /** 기본 — 최근 작성순. */
    CREATED_DESC,
    /** 공구 시작일순. */
    START_AT_ASC,
    /** 기한순(1226 AK-21) — 「다음 할 일」의 기한이 가까운 순 · 기한이 없는 계약은 뒤로. 고정 지급비 기한이 영업일 계산이라 서비스에서 정렬한다. */
    DEADLINE_ASC
}
