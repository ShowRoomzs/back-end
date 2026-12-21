package showroomz.domain.proposal.service;

import showroomz.domain.product.entity.Product;
import showroomz.domain.product.type.ProductDisplayStatus;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 제안서 상품 행 판정(61 설계서 3-2 · 3-4) — 저장 검증과 보내기 검사(저장 뒤 상품이 바뀐 경우)가 같이 쓴다. 식은 계약 작성
 * {@code ContractValidator} 의 H1(정가 이하) · H2(10원 단위) · H3(리워드율 0 ~ 90) · 진열 판정과 같다.
 */
public final class ProposalItemRules {

    public static final String NOT_FOUND = "PRODUCT_NOT_FOUND";
    public static final String NOT_OWNED = "PRODUCT_NOT_OWNED";
    public static final String NOT_DISPLAYED = "NOT_DISPLAYED";
    public static final String PRICE_REQUIRED = "PRICE_REQUIRED";
    public static final String PRICE_UNIT = "PRICE_UNIT";
    public static final String PRICE_ABOVE_REGULAR = "PRICE_ABOVE_REGULAR";
    public static final String RATE_REQUIRED = "RATE_REQUIRED";
    public static final String RATE_OUT_OF_RANGE = "RATE_OUT_OF_RANGE";

    private static final Map<String, String> MESSAGES = Map.of(
            NOT_FOUND, "없는 상품이에요.",
            NOT_OWNED, "내 브랜드 상품만 담을 수 있어요.",
            NOT_DISPLAYED, "진열 중인 상품만 담을 수 있어요.",
            PRICE_REQUIRED, "공구가를 적어 주세요.",
            PRICE_UNIT, "공구가는 10원 단위로 적어 주세요.",
            PRICE_ABOVE_REGULAR, "공구가는 정가 이하여야 해요.",
            RATE_REQUIRED, "리워드율을 적어 주세요.",
            RATE_OUT_OF_RANGE, "리워드율은 0.0 ~ 90.0%예요.");

    private ProposalItemRules() {
    }

    public static String messageOf(String code) {
        return MESSAGES.getOrDefault(code, code);
    }

    /** 상품 자체(없음 · 남의 것 · 진열 아님). 괜찮으면 null. */
    public static String productProblem(Product product, Long marketId) {
        if (product == null) {
            return NOT_FOUND;
        }
        if (product.getMarket() == null || !product.getMarket().getId().equals(marketId)) {
            return NOT_OWNED;
        }
        if (product.getDisplayStatus() != ProductDisplayStatus.DISPLAY) {
            return NOT_DISPLAYED;
        }
        return null;
    }

    /** 공구가 — 현재 정가를 본다(그 사이 정가를 내렸을 수 있다). */
    public static String priceProblem(Integer groupBuyPrice, Integer regularPrice) {
        if (groupBuyPrice == null || groupBuyPrice <= 0) {
            return PRICE_REQUIRED;
        }
        if (groupBuyPrice % 10 != 0) {
            return PRICE_UNIT;
        }
        if (regularPrice != null && groupBuyPrice > regularPrice) {
            return PRICE_ABOVE_REGULAR;
        }
        return null;
    }

    public static String rewardRateProblem(BigDecimal rate) {
        if (rate == null) {
            return RATE_REQUIRED;
        }
        if (rate.compareTo(BigDecimal.ZERO) < 0 || rate.compareTo(BigDecimal.valueOf(90)) > 0
                || !ProposalValidator.rewardRateHasOneDecimal(rate)) {
            return RATE_OUT_OF_RANGE;
        }
        return null;
    }
}
