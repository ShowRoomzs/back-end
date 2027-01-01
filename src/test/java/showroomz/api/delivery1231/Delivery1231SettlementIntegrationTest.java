package showroomz.api.delivery1231;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementItem;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** 개발전달 1231 3단계(71 계획 3-7 · 3-8) — 정산의 리워드와 결제 수수료. */
@DisplayName("개발전달 1231 — 정산은 옵션에 적은 1개당 금액으로, %로 서명한 계약은 그 %로 계산한다")
class Delivery1231SettlementIntegrationTest extends SettlementTestSupport {

    private static final LocalDateTime GENERATED_AT = LocalDateTime.of(2026, 10, 2, 15, 0);

    @Test
    @DisplayName("AK-117 · AK-103 — 리워드 = 옵션의 1개당 금액 × 확정 수량 · 명세의 리워드율은 비어 있음 · 결제 수수료 3.52%")
    void settlesByAmountOfEachOption() {
        amountContract(creamVariant, 3_010);
        amountContract(serumVariant, 2_550);
        confirmedGroup(creamVariant, 2);
        confirmedGroup(serumVariant, 1);
        endGroupBuy();

        Settlement s = generate(GENERATED_AT);

        assertThat(s.getRewardAmount()).isEqualTo(2 * 3_010 + 2_550);
        assertThat(s.getPgFeeAmount()).isEqualTo(s.getConfirmedSalesAmount() * 352 / 10_000);
        assertThat(itemsOf(s)).extracting(SettlementItem::getUnitReward, SettlementItem::getRewardAmount, SettlementItem::getRewardRate)
                .containsExactlyInAnyOrder(tuple(3_010L, 6_020L, null), tuple(2_550L, 2_550L, null));
    }

    @Test
    @DisplayName("이미 서명한 % 계약은 ⌊주문 단가 × 리워드율⌋ 그대로다")
    void keepsPercentContract() {
        jdbc.update("UPDATE contract_item_option SET unit_reward = NULL WHERE variant_id = ?", creamVariant.getVariantId());
        setRate(creamVariant, "12.5");
        confirmedGroup(creamVariant, 2);
        endGroupBuy();

        SettlementItem item = itemsOf(generate(GENERATED_AT)).get(0);

        assertThat(item.getRewardRate()).isEqualByComparingTo("12.5");
        assertThat(item.getUnitReward()).isEqualTo(item.getUnitPrice() * 125 / 1_000);
        assertThat(item.getRewardAmount()).isEqualTo(item.getUnitReward() * 2);
    }

    @Test
    @DisplayName("금액 계약에서 주문한 옵션의 금액을 찾지 못하면 0원으로 정산하지 않고 생성을 멈춘다")
    void stopsWhenOptionAmountIsMissing() {
        amountContract(creamVariant, null);
        confirmedGroup(creamVariant, 1);
        endGroupBuy();

        assertThatThrownBy(() -> generationService.generate(groupBuy.getId(), GENERATED_AT))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SETTLEMENT_GENERATION_INCONSISTENT));
        assertThat(settlementRepository.findByGroupBuyId(groupBuy.getId())).isEmpty();
    }

    private void amountContract(ProductVariant variant, Integer unitReward) {
        setRate(variant, null);
        assertThat(jdbc.update("UPDATE contract_item_option SET unit_reward = ? WHERE variant_id = ?",
                unitReward, variant.getVariantId())).isPositive();
    }

    private void setRate(ProductVariant variant, String rate) {
        assertThat(jdbc.update("UPDATE contract_item SET reward_rate = ? WHERE contract_item_id IN "
                + "(SELECT contract_item_id FROM contract_item_option WHERE variant_id = ?)", rate, variant.getVariantId())).isPositive();
    }
}
