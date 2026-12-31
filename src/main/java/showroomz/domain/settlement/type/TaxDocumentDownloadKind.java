package showroomz.domain.settlement.type;

/** 주민등록번호가 든 파일 다운로드 기록의 종류(68 계획 3-3 · AI-32 ② · AI-35). */
public enum TaxDocumentDownloadKind {
    /** 원천징수영수증 PDF — 대상 = 정산 id. */
    WITHHOLDING_RECEIPT,
    /** 원천세 신고 자료 엑셀 — 대상 = 지급 월(YYYY-MM). */
    WITHHOLDING_REPORT
}
