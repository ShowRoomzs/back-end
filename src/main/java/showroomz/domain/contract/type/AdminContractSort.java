package showroomz.domain.contract.type;

/**
 * 어드민 계약 목록 정렬. {@code RECENT_DESC}(68 계획 · AG-24) = 성립 · 종료 시각이 늦은 순 — 계약 성립 · 종료 탭의 기본이다.
 */
public enum AdminContractSort { REVIEW_REQUESTED_ASC, CREATED_DESC, START_AT_ASC, RECENT_DESC }
