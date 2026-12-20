package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.creator.type.CreatorTaxType;

/**
 * 정산 1건의 인플루언서 증빙 유형(개편정리 업데이트 2026-12-10 2-2). 정산 확정일 시점의 승인된 사업자 여부 · 과세유형으로 정하고, 이후 값이
 * 바뀌어도 그 정산은 그대로다({@code settlement.evidence_type} 스냅샷).
 */
@Getter
@RequiredArgsConstructor
public enum SettlementEvidenceType {
    /** 비사업자 — 원천징수(소득세 3% · 지방소득세 0.3%) · 원천징수영수증. */
    WITHHOLDING("원천징수"),
    /** 일반과세자 · 간이과세자(발급 가능) — 브랜드 앞 세금계산서 · 운영팀 확인. */
    TAX_INVOICE("세금계산서"),
    /** 간이과세자(발급 불가) — 리워드 전액 지급 + 브랜드 사업자번호 앞 지출증빙용 현금영수증 · 브랜드 확인(2영업일 자동 확인). */
    CASH_RECEIPT("현금영수증");

    private final String label;

    /** 과세유형이 없는 사업자(12.10 이전 가입)는 일반과세자로 본다 — 지금까지처럼 세금계산서. */
    public static SettlementEvidenceType of(CreatorBusinessType businessType, CreatorTaxType taxType) {
        if (businessType != CreatorBusinessType.BUSINESS) {
            return WITHHOLDING;
        }
        return taxType == null || taxType.isIssuesTaxInvoice() ? TAX_INVOICE : CASH_RECEIPT;
    }

    public boolean isBusiness() {
        return this != WITHHOLDING;
    }
}
