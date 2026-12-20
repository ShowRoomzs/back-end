package showroomz.api.admin.settlement.type;

/**
 * M4 사업자 인플루언서 세금계산서 확인 결과(44 어드민 설계서 7-6 · 개편정리 2026-12-09 2-1) — 운영팀이 올라온 파일을 홈택스
 * 「제3자 전자(세금)계산서 조회」로 확인한 뒤 승인 / 반려(사유 텍스트)한다. 이전 3종 반려 사유(금액 · 공급받는자 불일치 · 조회 불가)는 폐기했다.
 */
public enum AdminTaxInvoiceVerifyResult {
    APPROVE,
    REJECT
}
