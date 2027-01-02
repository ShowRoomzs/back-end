package showroomz.domain.contract.service;

import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.entity.ContractItemOption;
import showroomz.global.utils.RewardCalculator;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * 판매 한 줄의 1개당 리워드(71 계획 3-9) — 정산 생성 · 진행 중 판매 · 성과 · 운영 지표가 모두 여기서 찾는다. 따로 계산하면 화면과 정산이 달라진다.
 *
 * <p>%로 서명한 계약은 서명한 조건 그대로 ⌊주문 단가 × 리워드율⌋이고, 금액으로 적은 계약은 주문한 옵션에 적은 금액이다.
 */
public final class ContractUnitRewards {

    private final Map<Long, ContractItem> itemsByProduct = new HashMap<>();
    private final Map<Long, Long> amountsByVariant = new HashMap<>();

    private ContractUnitRewards(Collection<ContractItem> items) {
        for (ContractItem item : items) {
            if (item.getProductId() == null) {
                continue;
            }
            itemsByProduct.put(item.getProductId(), item);
            if (item.getRewardRate() == null) {
                for (ContractItemOption option : item.getOptions()) {
                    if (option.getVariantId() != null && option.unitReward() != null) {
                        amountsByVariant.put(option.getVariantId(), option.unitReward());
                    }
                }
            }
        }
    }

    public static ContractUnitRewards of(Collection<ContractItem> items) {
        return new ContractUnitRewards(items);
    }

    /** %로 서명한 계약의 리워드율 — 금액 계약이거나 계약에 없는 상품이면 null. */
    public BigDecimal rewardRate(Long productId) {
        ContractItem item = itemsByProduct.get(productId);
        return item == null ? null : item.getRewardRate();
    }

    /**
     * 1개당 리워드 — 계약에서 찾지 못하면 null. 0원으로 보지 않고 부르는 쪽이 정한다.
     *
     * @param variantId 주문한 옵션 — 모르면 null(옵션의 금액이 모두 같은 상품만 찾는다)
     * @param unitPrice 주문 단가(공구가 + 옵션가) — 모르면 null(계약 공구가로 본다)
     */
    public Long unitReward(Long productId, Long variantId, Integer unitPrice) {
        ContractItem item = itemsByProduct.get(productId);
        if (item == null) {
            return null;
        }
        if (item.getRewardRate() != null) {
            return RewardCalculator.calcUnitReward(unitPrice == null ? item.getGroupBuyPrice() : unitPrice, item.getRewardRate());
        }
        return variantId == null ? item.unitReward() : amountsByVariant.get(variantId);
    }
}
