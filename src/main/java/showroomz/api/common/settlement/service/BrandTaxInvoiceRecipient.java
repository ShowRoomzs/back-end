package showroomz.api.common.settlement.service;

import showroomz.domain.market.entity.Market;
import showroomz.domain.member.seller.entity.Seller;

/**
 * 사업자 인플루언서 세금계산서의 공급받는자 = 해당 공구 브랜드(리워드 세무 구조 2026-12-08 · 개편정리 2026-12-09 2-1). 브랜드 가입 정보
 * (사업자등록증) 현재 값을 읽는다 — 상호 · 대표자 · 사업자등록번호 · 사업장 주소 · 업태 · 세금계산서 수신 이메일. 빈 값은 null.
 * 스튜디오 「세금계산서 발행 정보」와 어드민 확인 화면이 같은 값을 쓴다.
 */
public record BrandTaxInvoiceRecipient(String name, String representative, String registrationNumber, String address,
                                       String businessCondition, String taxEmail) {

    /** 세금계산서 품목 — 「공동구매 리워드 (공동구매명)」. */
    public static String itemName(String groupBuyTitle) {
        return "공동구매 리워드 (%s)".formatted(groupBuyTitle == null ? "" : groupBuyTitle.trim());
    }

    public static BrandTaxInvoiceRecipient of(Market market) {
        Seller seller = market == null ? null : market.getSeller();
        if (seller == null) {
            return new BrandTaxInvoiceRecipient(market == null ? null : blankToNull(market.getMarketName()), null, null,
                    null, null, null);
        }
        String name = blankToNull(seller.getCompanyName());
        return new BrandTaxInvoiceRecipient(name != null ? name : blankToNull(market.getMarketName()),
                blankToNull(seller.getRepresentativeName()), blankToNull(seller.getBusinessRegistrationNumber()),
                address(seller.getBusinessAddress(), seller.getDetailAddress()),
                blankToNull(seller.getBusinessCondition()), blankToNull(seller.getTaxEmail()));
    }

    private static String address(String base, String detail) {
        String b = blankToNull(base);
        String d = blankToNull(detail);
        if (b == null) {
            return d;
        }
        return d == null ? b : b + " " + d;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
