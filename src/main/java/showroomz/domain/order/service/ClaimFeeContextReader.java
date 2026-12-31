package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderClaimCollectionRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.OrderProductStatus;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 일부 반품 재판정의 재료(1021 설계서 3-3) — 하위주문에 남아 있는 상품액과 「이미 최초 배송비를 뺐는가」.
 *
 * <p>남는 상품액 = 취소 · 전량 반품되지 않은 항목의 판매가 × (수량 − 반품된 수량 − 진행 중 클레임 수량). 부분 취소로 기준 아래가 되는 경우의
 * 재부과는 하지 않는다(시안이 반품만 정했다 · Q12).
 */
@Component
@RequiredArgsConstructor
public class ClaimFeeContextReader {

    private final OrderProductRepository orderProductRepository;
    private final OrderClaimRepository claimRepository;
    private final OrderClaimCollectionRepository collectionRepository;

    /** 지금 남아 있는 상품액(이번 요청 전). */
    public long keptAmount(OrderDeliveryGroup group) {
        Map<Long, Long> occupied = new HashMap<>();
        for (Object[] row : claimRepository.sumOccupiedQuantityByDeliveryGroup(group.getId())) {
            occupied.put((Long) row[0], ((Number) row[1]).longValue());
        }
        long kept = 0;
        List<OrderProduct> products = orderProductRepository.findByDeliveryGroupIds(List.of(group.getId()));
        for (OrderProduct product : products) {
            if (product.getStatus() == OrderProductStatus.CANCELLED || product.getStatus() == OrderProductStatus.RETURNED) {
                continue;
            }
            long remaining = product.getQuantity() - product.getReturnedQuantity()
                    - occupied.getOrDefault(product.getId(), 0L);
            kept += (long) product.getPrice() * Math.max(0, remaining);
        }
        return kept;
    }

    /** 최초 배송비를 이미 뺐는가 — 반품 차감 또는 일부 취소 차감(AH-23 · 하위주문당 한 번). */
    public boolean alreadyDeducted(OrderDeliveryGroup group) {
        return group.isShippingFeeDeductedByCancel() || collectionRepository.existsInitialFeeDeducted(group.getId());
    }

    /**
     * 돌려줄 최초 결제 배송비(기준서 8-5 「전부 취소 · 반품 → 최초 결제한 배송비를 환불」) — 고정 금액 주문의 항목이 전부 취소 · 반품됐을 때
     * 하위주문당 한 번. 귀책과 상관없다(소비자가 지는 것은 반품 비용뿐이다).
     *
     * @param returningProductId 지금 반품으로 확정하려는(아직 반품 수량에 올리지 않은) 항목 — 이미 다 올렸으면 null
     */
    public int paidFeeRefundIfAllReturned(OrderDeliveryGroup group, Long returningProductId, int returningQuantity) {
        return paidFeeRefundIfAllReturned(group,
                returningProductId == null ? Map.of() : Map.of(returningProductId, returningQuantity));
    }

    /**
     * 판정 전 예정액에 더할 최초 결제 배송비 — 이 박스에서 아직 판정받지 않은 반품이 전부 통과한다고 보고 센다. 통과한 건은 이미 반품 수량에
     * 올라가 있어 빼고, 반려된 건이 있으면 상품이 남으므로 0이다.
     */
    public int expectedPaidFeeRefund(OrderDeliveryGroup group, List<OrderClaim> boxClaims) {
        Map<Long, Integer> returning = new HashMap<>();
        for (OrderClaim claim : boxClaims) {
            if (claim.getType() == ClaimType.RETURN && OrderClaimService.AWAITING_JUDGEMENT.contains(claim.getStatus())) {
                returning.merge(claim.getOrderProduct().getId(), claim.getQuantity(), Integer::sum);
            }
        }
        return returning.isEmpty() ? 0 : paidFeeRefundIfAllReturned(group, returning);
    }

    private int paidFeeRefundIfAllReturned(OrderDeliveryGroup group, Map<Long, Integer> returningByProduct) {
        int paidFee = group.getDeliveryFee() == null ? 0 : group.getDeliveryFee();
        if (paidFee <= 0 || !ClaimFeePolicy.isFixedFee(group) || collectionRepository.existsPaidFeeRefunded(group.getId())) {
            return 0;
        }
        for (OrderProduct product : orderProductRepository.findByDeliveryGroupIds(List.of(group.getId()))) {
            if (product.getStatus() == OrderProductStatus.CANCELLED || product.getStatus() == OrderProductStatus.RETURNED) {
                continue;
            }
            int returned = product.getReturnedQuantity() + returningByProduct.getOrDefault(product.getId(), 0);
            if (returned < product.getQuantity()) {
                return 0;
            }
        }
        return paidFee;
    }

    public ClaimFeePolicy.ReturnContext contextFor(OrderDeliveryGroup group, long returningAmount) {
        return new ClaimFeePolicy.ReturnContext(keptAmount(group) - returningAmount, alreadyDeducted(group));
    }
}
