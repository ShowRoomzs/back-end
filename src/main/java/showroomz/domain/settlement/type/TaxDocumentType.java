package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 증빙 문서 유형(44 어드민 설계서 0-9 · 5-1) — 라벨 · 발행 방향을 enum 이 든다. */
@Getter
@RequiredArgsConstructor
public enum TaxDocumentType {
    WITHHOLDING_RECEIPT("원천징수영수증", "플랫폼 → 인플루언서"),
    CREATOR_TAX_INVOICE("인플루언서 세금계산서", "인플루언서 → 브랜드"),
    /** 간이과세자(발급 불가) 지출증빙용 현금영수증(2026-12-10 2-2) — 브랜드 사업자번호 앞 · 확인 주체 = 브랜드 · 2영업일 자동 확인. */
    CREATOR_CASH_RECEIPT("인플루언서 현금영수증", "인플루언서 → 브랜드"),
    /** 플랫폼 수수료 · 결제 수수료의 세금계산서(AI-6) — 코드 값은 그대로 두고 이름만 바꿨다. 파트너센터 라벨은 「SHOWROOMZ 세금계산서」. */
    BRAND_TAX_INVOICE("수수료 세금계산서", "플랫폼 → 브랜드"),
    BRAND_TAX_INVOICE_CREDIT("수정세금계산서(차감)", "플랫폼 → 브랜드");

    private final String label;
    private final String direction;

    /** 인플루언서가 파일을 올리는 증빙 — 세금계산서 · 현금영수증. */
    public boolean isCreatorEvidence() {
        return this == CREATOR_TAX_INVOICE || this == CREATOR_CASH_RECEIPT;
    }

    public boolean isBrandInvoice() {
        return this == BRAND_TAX_INVOICE || this == BRAND_TAX_INVOICE_CREDIT;
    }
}
