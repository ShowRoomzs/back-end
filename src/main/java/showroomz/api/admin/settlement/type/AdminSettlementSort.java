package showroomz.api.admin.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import showroomz.domain.settlement.type.SettlementAdminSort;

/** 07a 전체 탭 정렬(44 어드민 설계서 7-1) — 상태 탭은 탭별 고정 정렬이라 이 값을 무시한다. 증빙 탭은 EVIDENCE_TYPE 만 본다. */
@Getter
@RequiredArgsConstructor
public enum AdminSettlementSort {
    /** 일정 최신순(기본). */
    SCHEDULE_DESC(SettlementAdminSort.SCHEDULE_DESC),
    /** 확정 거래액순. */
    SALES_DESC(SettlementAdminSort.SALES_DESC),
    /** 증빙 탭 「항목별」(어-24) — 문서 유형순 → 기한 이른순. 다른 탭에서는 기본(일정 최신순)으로 본다. */
    EVIDENCE_TYPE(null);

    private final SettlementAdminSort domainSort;
}
