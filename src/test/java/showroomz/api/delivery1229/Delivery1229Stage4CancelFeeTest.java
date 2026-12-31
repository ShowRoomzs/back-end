package showroomz.api.delivery1229;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.service.ClaimFeePolicy;
import showroomz.global.config.properties.OrderProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 68 계획 4단계 · AH-23 — 일부 취소의 최초 배송비 차감. */
@DisplayName("[단위] 68 4단계 — 일부 취소 배송비(AH-23)")
class Delivery1229Stage4CancelFeeTest {

    private final ClaimFeePolicy policy = new ClaimFeePolicy(new OrderProperties());

    private static OrderDeliveryGroup group(boolean freeShipping, Integer threshold) {
        OrderDeliveryGroup group = mock(OrderDeliveryGroup.class);
        when(group.isFreeShippingApplied()).thenReturn(freeShipping);
        when(group.getFreeShippingThreshold()).thenReturn(threshold);
        when(group.getBaseDeliveryFee()).thenReturn(3_000);
        return group;
    }

    @Test
    @DisplayName("무료배송 결제 · 남는 상품액이 기준보다 작아지면 기본 배송비를 뺀다")
    void deductsWhenBelowThreshold() {
        assertThat(policy.partialCancelDeduction(group(true, 50_000), 30_000, false)).isEqualTo(3_000);
    }

    @Test
    @DisplayName("기준 이상이 남거나 · 이미 뺐거나 · 전부 취소거나 · 유료배송이거나 · 기준을 모르면 0")
    void zeroOtherwise() {
        assertThat(policy.partialCancelDeduction(group(true, 50_000), 50_000, false)).isZero();
        assertThat(policy.partialCancelDeduction(group(true, 50_000), 30_000, true)).isZero();
        assertThat(policy.partialCancelDeduction(group(true, 50_000), 0, false)).isZero();
        assertThat(policy.partialCancelDeduction(group(false, 50_000), 30_000, false)).isZero();
        assertThat(policy.partialCancelDeduction(group(true, null), 30_000, false)).isZero();
    }
}
