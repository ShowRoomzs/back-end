package showroomz.domain.proposal.service;

import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.product.type.ProductDisplayStatus;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 제안서 상품 행 판정(61 설계서 3-2 · 3-4) — 저장 검증과 보내기 검사(저장 뒤 상품이 바뀐 경우)가 같이 쓴다. 식은 계약 작성
 * {@code ContractValidator} 의 H1(정가 이하) · H2(10원 단위) · 진열 판정과 같다. 리워드는 옵션마다 1개당 금액이다(71 계획 3-3).
 */
public final class ProposalItemRules {

    public static final String NOT_FOUND = "PRODUCT_NOT_FOUND";
    public static final String NOT_OWNED = "PRODUCT_NOT_OWNED";
    public static final String NOT_DISPLAYED = "NOT_DISPLAYED";
    public static final String PRICE_REQUIRED = "PRICE_REQUIRED";
    public static final String PRICE_UNIT = "PRICE_UNIT";
    public static final String PRICE_ABOVE_REGULAR = "PRICE_ABOVE_REGULAR";
    public static final String REWARD_REQUIRED = "REWARD_REQUIRED";
    public static final String REWARD_UNIT = "REWARD_UNIT";
    public static final String REWARD_OUT_OF_RANGE = "REWARD_OUT_OF_RANGE";

    private static final int MAX_REWARD_PERCENT = 90;

    private static final Map<String, String> MESSAGES = Map.of(
            NOT_FOUND, "없는 상품이에요.",
            NOT_OWNED, "내 브랜드 상품만 담을 수 있어요.",
            NOT_DISPLAYED, "진열 중인 상품만 담을 수 있어요.",
            PRICE_REQUIRED, "공구가를 적어 주세요.",
            PRICE_UNIT, "공구가는 10원 단위로 적어 주세요.",
            PRICE_ABOVE_REGULAR, "공구가는 정가 이하여야 해요.",
            REWARD_REQUIRED, "1개당 리워드를 적어 주세요.",
            REWARD_UNIT, "리워드는 10원 단위로 적어 주세요.",
            REWARD_OUT_OF_RANGE, "공구가의 90% 이하로 적어 주세요.");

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

    /** 상품의 지금 옵션 — 늘 같은 순서(옵션 번호). 옵션이 없는 상품도 한 줄이 있다. */
    public static List<ProductVariant> variantsOf(Product product) {
        return product == null ? List.of() : product.getVariants().stream().filter(v -> v.getVariantId() != null)
                .sorted(Comparator.comparing(ProductVariant::getVariantId)).toList();
    }

    /** 옵션 정가 — 비어 있으면 상품 정가. */
    public static int optionRegularPrice(Product product, ProductVariant variant) {
        Integer price = variant.getRegularPrice() == null ? product.getRegularPrice() : variant.getRegularPrice();
        return price == null ? 0 : price;
    }

    /** 옵션 판매가 = 공구가 + 옵션 추가금(옵션 정가 − 상품 정가). */
    public static int optionSalePrice(Product product, ProductVariant variant, int groupBuyPrice) {
        return groupBuyPrice + optionRegularPrice(product, variant) - (product.getRegularPrice() == null ? 0 : product.getRegularPrice());
    }

    /**
     * 1개당 리워드 — 10원 단위 · 옵션 판매가의 90% 까지. 경계가 반올림에 흔들리지 않게 나누지 않고 견준다.
     *
     * @param salePrice 옵션 판매가 — 공구가가 틀려 계산할 수 없으면 null(범위는 보지 않는다)
     */
    public static String unitRewardProblem(Integer unitReward, Integer salePrice) {
        if (unitReward == null || unitReward <= 0) {
            return REWARD_REQUIRED;
        }
        if (unitReward % 10 != 0) {
            return REWARD_UNIT;
        }
        if (salePrice != null && unitReward * 100L > salePrice * (long) MAX_REWARD_PERCENT) {
            return REWARD_OUT_OF_RANGE;
        }
        return null;
    }
}
