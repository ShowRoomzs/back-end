package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.ClaimFeeBearer;
import showroomz.domain.order.type.ClaimType;
import showroomz.global.config.properties.OrderProperties;

/**
 * 클레임 배송비 — 금액이 나오는 곳은 여기 하나다. 전부 <b>결제 시점 스냅샷</b>({@code order_delivery_group})으로 계산하고 지금 설정은 읽지
 * 않는다(기-20 · 요청 W-2).
 *
 * <p><b>고정 금액 주문</b>(요청 W · 기준서 v2.1 8-5) — {@code return_delivery_fee}가 있는 주문. 회수는 사유와 상관없이 착불이다.
 * <ul>
 *   <li>소비자 귀책 반품 — 반품 배송비(편도 고정)를 환불액에서 뺀다. 무료배송 주문이면 최초 배송비도 뺀다.</li>
 *   <li>소비자 귀책 교환 — 교환 배송비(왕복 고정)를 결제한다.</li>
 *   <li>검수 반려 — 왕복을 소비자가 낸다: 착불로 온 회수분 + 재발송분(왕복 − 편도).</li>
 *   <li>제주 · 도서산간 — 가는 길마다 권역 추가비를 한 번 더한다(반품 1회 · 교환 2회).</li>
 *   <li>하위주문이 전부 취소 · 반품되면 처음 결제한 배송비를 돌려준다.</li>
 * </ul>
 *
 * <p><b>그 전 주문</b>(스냅샷 null · 1021 기-18) — 결제 시점 편도 배송비({@code base_delivery_fee})로 계산하고, 소비자 귀책은 선불이라 반송
 * 택배비가 여기에 없다. 배포 전 마지막 주문의 반품 기한이 끝나면 이 갈래를 지운다.
 */
@Component
@RequiredArgsConstructor
public class ClaimFeePolicy {

    private final OrderProperties orderProperties;

    // ------------------------------------------------------------------ 지금 설정값 — 새 주문의 스냅샷 · 안내 화면만 쓴다

    /** 지금 결제하는 주문의 반품 배송비(편도). */
    public int currentReturnFee() {
        return orderProperties.getClaim().getReturnDeliveryFee();
    }

    /** 지금 결제하는 주문의 교환 배송비(왕복). */
    public int currentExchangeFee() {
        return orderProperties.getClaim().getExchangeDeliveryFee();
    }

    // ------------------------------------------------------------------ 주문 스냅샷 계산

    /** 고정 금액 · 전부 착불 주문인가 — 아니면 종전 규칙(소비자 귀책 선불)이다. */
    public static boolean isFixedFee(OrderDeliveryGroup group) {
        return group.getReturnDeliveryFee() != null && group.getExchangeDeliveryFee() != null;
    }

    /**
     * 최초 배송비 차감(1021 설계서 3-3) — 무료배송 주문의 소비자 귀책 반품. 고정 금액 주문도 같다(W-7).
     *
     * @param context 이 요청 뒤 남는 상품액 · 같은 하위주문에서 이미 차감했는가 — {@link ClaimFeeContextReader}
     */
    public int returnDeduction(ClaimType type, ClaimFeeBearer feeBearer, OrderDeliveryGroup group,
                               ReturnContext context) {
        if (type != ClaimType.RETURN || feeBearer != ClaimFeeBearer.CONSUMER || !group.isFreeShippingApplied()) {
            return 0;
        }
        if (context.alreadyDeducted()) {
            return 0;
        }
        Integer threshold = group.getFreeShippingThreshold();
        // 기준을 모르는(옛) 주문은 전처럼 뺀다 — 무료배송으로 나간 사실만으로 판단한다.
        if (threshold != null && context.keptAmountAfter() >= threshold) {
            return 0;
        }
        return group.getBaseDeliveryFee();
    }

    /**
     * 일부 취소의 최초 배송비 차감(68 계획 · AH-23) — 반품과 같은 규칙: 무료배송으로 결제했고 취소 뒤 남는 상품액이 결제 시점 기준보다 작아지면
     * 결제 시점 기본 배송비를 뺀다. 하위주문당 한 번(반품 차감과 합쳐서). 남는 상품이 없으면(전부 취소) 0 — 배송비까지 돌려준다.
     */
    public int partialCancelDeduction(OrderDeliveryGroup group, long keptAmountAfter, boolean alreadyDeducted) {
        if (!group.isFreeShippingApplied() || alreadyDeducted || keptAmountAfter <= 0) {
            return 0;
        }
        Integer threshold = group.getFreeShippingThreshold();
        if (threshold == null || keptAmountAfter >= threshold) {
            return 0; // 기준을 모르는 옛 주문은 빼지 않는다 — 취소는 반품과 달리 이 규칙이 새로 생겼다
        }
        return group.getBaseDeliveryFee() == null ? 0 : group.getBaseDeliveryFee();
    }

    /**
     * 신청 화면 미리보기 — 전량 반품 기준의 최대 차감액(선택 수량에 따라 0이 될 수 있다는 판단은 {@link ReturnContext}로 한다).
     */
    public int returnDeductionForFullReturn(ClaimType type, ClaimFeeBearer feeBearer, OrderDeliveryGroup group,
                                            boolean alreadyDeducted) {
        return returnDeduction(type, feeBearer, group, new ReturnContext(0, alreadyDeducted));
    }

    /**
     * 반품 배송비 차감 — 소비자 귀책 반품이면 박스마다 한 번(브랜드가 착불로 낸 회수 운임이다). 고정 금액 도입 전 주문은 소비자가 택배사에
     * 직접 내므로 0.
     */
    public int returnFeeDeduction(ClaimType type, ClaimFeeBearer feeBearer, OrderDeliveryGroup group) {
        return type == ClaimType.RETURN && feeBearer == ClaimFeeBearer.CONSUMER && isFixedFee(group)
                ? collectFreight(group) : 0;
    }

    /** 교환을 요청할 때 결제하는 배송비 — 소비자 귀책만. 고정 금액 주문은 왕복, 그 전 주문은 재발송 편도. */
    public int exchangeReshipFee(ClaimFeeBearer feeBearer, OrderDeliveryGroup group) {
        if (feeBearer != ClaimFeeBearer.CONSUMER) {
            return 0;
        }
        return isFixedFee(group) ? collectFreight(group) + reshipFee(group) : reshipFee(group);
    }

    /** 검수 반려 상품을 다시 받는 배송비(편도) — 착불로 온 회수분은 {@link #collectFreight}를 따로 더한다. */
    public int rejectReshipFee(OrderDeliveryGroup group) {
        return reshipFee(group);
    }

    /** 재발송 편도 + 권역 추가비 — 고정 금액 주문의 편도는 「교환(왕복) − 반품(편도)」이다. */
    public int reshipFee(OrderDeliveryGroup group) {
        int oneWay = isFixedFee(group) ? group.getExchangeDeliveryFee() - group.getReturnDeliveryFee()
                : group.getBaseDeliveryFee();
        return oneWay + surchargeOf(group);
    }

    /**
     * 착불 회수 운임(정액) — 브랜드가 택배사에 낸 돈으로 본다. 고정 금액 주문은 반품 배송비 + 권역 추가비, 그 전 주문은 기본 배송비(기-93 보완).
     * 다른 택배사로 보내 실제 운임이 더 나왔으면 초과분은 브랜드 부담이라 여기 없다(W-7).
     */
    public int collectFreight(OrderDeliveryGroup group) {
        return isFixedFee(group) ? group.getReturnDeliveryFee() + surchargeOf(group) : group.getBaseDeliveryFee();
    }

    /** 귀책이 브랜드로 바뀔 때 돌려줄 선불 운임 — 고정 금액 주문은 소비자가 선불로 보내지 않으므로 0. */
    public int prepaidFreight(OrderDeliveryGroup group) {
        return isFixedFee(group) ? 0 : group.getBaseDeliveryFee();
    }

    private static int surchargeOf(OrderDeliveryGroup group) {
        return group.getRegionSurcharge() == null ? 0 : group.getRegionSurcharge();
    }

    /**
     * @param keptAmountAfter 이 요청 뒤에도 남는 상품액(판매가 × 수량 — 취소 · 반품 · 진행 중 클레임 제외)
     * @param alreadyDeducted 같은 하위주문의 다른 반품에서 이미 최초 배송비를 뺐는가
     */
    public record ReturnContext(long keptAmountAfter, boolean alreadyDeducted) {
    }
}
