package showroomz.domain.member.creator.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 사업자 인플루언서 과세유형(개편정리 업데이트 2026-12-10 2-1) — 인플루언서가 직접 고르고 운영팀이 홈택스로 확인한다. 국세청 사업자 상태조회
 * API 는 쓰지 않는다. 면세사업자는 받지 않는다. 비사업자는 값이 없다(null).
 *
 * <p>정산 증빙은 이 값으로 정한다 — 세금계산서를 발급할 수 있으면 세금계산서, 발급할 수 없는 간이과세자는 브랜드 사업자번호 앞 지출증빙용
 * 현금영수증(리워드 전액 지급).
 */
@Getter
@RequiredArgsConstructor
public enum CreatorTaxType {
    GENERAL("일반과세자", true),
    SIMPLIFIED_INVOICE("간이과세자(세금계산서 발급 가능)", true),
    SIMPLIFIED_RECEIPT("간이과세자(세금계산서 발급 불가)", false);

    private final String description;
    private final boolean issuesTaxInvoice;

    /** 저장된 코드의 표시 이름 — 값이 없으면(12.10 이전 사업자) 「미등록」, 모르는 코드는 그대로. */
    public static String labelOf(String code) {
        if (code == null || code.isBlank()) {
            return "미등록";
        }
        for (CreatorTaxType type : values()) {
            if (type.name().equals(code)) {
                return type.description;
            }
        }
        return code;
    }
}
