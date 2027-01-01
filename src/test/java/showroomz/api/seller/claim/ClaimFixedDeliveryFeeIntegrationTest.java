package showroomz.api.seller.claim;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.order.entity.OrderClaimCharge;
import showroomz.domain.order.entity.OrderClaimCollection;
import showroomz.domain.order.entity.OrderClaimFreightAdjustment;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderClaimChargeRepository;
import showroomz.domain.order.repository.OrderClaimFreightAdjustmentRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.OrderClaimService;
import showroomz.domain.order.type.ClaimChargeStatus;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.FreightAdjustmentTrigger;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.settlement.entity.Settlement;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 반품 · 교환 배송비 고정 금액 · 전부 착불(1220 수정계획 4-4 · 요청 W · 기준서 v2.1 8-5) — 지금 결제하는 주문의 규칙. 반품 3,000(편도) ·
 * 교환 6,000(왕복) · 무료배송 기준 50,000 · 크림 27,200 · 세럼 24,000. 도입 전 주문의 규칙은 {@code Design1021P3 · P4} 가 지킨다.
 */
@DisplayName("1220 4-4 — 반품 · 교환 배송비 고정 금액")
class ClaimFixedDeliveryFeeIntegrationTest extends SettlementTestSupport {

    private static final int JEJU_SURCHARGE = 4_000;
    private static final String EVIDENCE = "https://cdn.example.com/claims/evidence-1.jpg";
    private static final LocalDateTime GENERATED_AT = LocalDateTime.of(2026, 10, 2, 15, 0);

    @Autowired private OrderClaimRepository claimRepository;
    @Autowired private OrderClaimChargeRepository chargeRepository;
    @Autowired private OrderClaimFreightAdjustmentRepository freightRepository;

    // ------------------------------------------------------------------ 반품

    @Test
    @DisplayName("무료배송 전량 반품(변심) — 최초 배송비 + 반품 배송비를 환불액에서 빼고, 둘 다 브랜드 정산에 남는다")
    void freeShippingReturn() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group());   // 54,400
        assertThat(group.getReturnDeliveryFee()).isEqualTo(RETURN_FEE);
        assertThat(group.getExchangeDeliveryFee()).isEqualTo(EXCHANGE_FEE);
        form(group, "RETURN").andExpect(status().isOk())
                .andExpect(jsonPath("$.fees.returnFee").value(RETURN_FEE))
                .andExpect(jsonPath("$.fees.consumerFault").value(DELIVERY_FEE + RETURN_FEE))
                .andExpect(jsonPath("$.fees.sellerFault").value(0))
                .andExpect(jsonPath("$.courierPayment.consumerFault").value("COLLECT"))
                .andExpect(jsonPath("$.courierPayment.sellerFault").value("COLLECT"));

        Long claimId = returnClaim(group, itemsOf(group).get(0), 2, ClaimReason.CHANGE_OF_MIND);
        passClaim(claimId);

        assertThat(returnRefunds(group)).containsExactly(CREAM_PRICE * 2 - DELIVERY_FEE - RETURN_FEE);
        appClaim(claimId).andExpect(jsonPath("$.refund.returnFeeDeduction").value(RETURN_FEE));

        confirmedGroup(serumVariant, 1);
        endGroupBuy();
        Settlement s = generate(GENERATED_AT);
        assertThat(s.getReturnDeductionFeeAmount()).isEqualTo(DELIVERY_FEE + RETURN_FEE);
        assertThat(s.getReturnDeductionCount()).isEqualTo(1);
        assertThat(s.getConsumerDeliveryFeeAmount()).isEqualTo(DELIVERY_FEE);   // 세럼 주문분만
        assertPayoutAddsUp(s);
    }

    @Test
    @DisplayName("일부 반품 — 남는 금액이 기준 이상이면 반품 배송비만 뺀다 · 박스마다 한 번")
    void partialReturnPaysReturnFeePerBox() {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 3).group());   // 81,600
        OrderProduct cream = itemsOf(group).get(0);

        Long first = returnClaim(group, cream, 1, ClaimReason.CHANGE_OF_MIND);
        assertThat(collectionOf(first).getReturnDeduction()).isZero();
        assertThat(collectionOf(first).getReturnFeeDeduction()).isEqualTo(RETURN_FEE);
        Long second = returnClaim(group, cream, 1, ClaimReason.CHANGE_OF_MIND);
        assertThat(collectionOf(second).getReturnDeduction()).isEqualTo(DELIVERY_FEE);
        assertThat(collectionOf(second).getReturnFeeDeduction()).isEqualTo(RETURN_FEE);

        passClaim(first);
        passClaim(second);
        assertThat(returnRefunds(group)).containsExactly(CREAM_PRICE - RETURN_FEE,
                CREAM_PRICE - DELIVERY_FEE - RETURN_FEE);
    }

    @Test
    @DisplayName("유료배송 전부 반품 — 처음 결제한 배송비를 돌려준다 · 변심은 반품 배송비를 빼고, 브랜드 귀책은 전액 · 정산 배송비에서 빠진다")
    void paidShippingFullReturn() {
        OrderDeliveryGroup mind = deliveredFrom(purchase(creamVariant, 1).group());   // 27,200 + 3,000
        OrderDeliveryGroup defect = deliveredFrom(purchase(creamVariant, 1).group());
        assertThat(mind.getDeliveryFee()).isEqualTo(DELIVERY_FEE);

        passClaim(returnClaim(mind, itemsOf(mind).get(0), 1, ClaimReason.CHANGE_OF_MIND));
        passClaim(returnClaim(defect, itemsOf(defect).get(0), 1, ClaimReason.DAMAGED_OR_DEFECTIVE));

        assertThat(returnRefunds(mind)).containsExactly(CREAM_PRICE + DELIVERY_FEE - RETURN_FEE);
        assertThat(returnRefunds(defect)).containsExactly(CREAM_PRICE + DELIVERY_FEE);

        confirmedGroup(serumVariant, 1);
        endGroupBuy();
        Settlement s = generate(GENERATED_AT);
        assertThat(s.getConsumerDeliveryFeeAmount()).isEqualTo(DELIVERY_FEE);   // 세럼 주문분만 남는다
        assertThat(s.getReturnDeductionFeeAmount()).isEqualTo(RETURN_FEE);
        assertPayoutAddsUp(s);
    }

    @Test
    @DisplayName("유료배송 일부 반품 — 상품이 남아 있으면 배송비를 돌려주지 않고, 마지막 반품에서 한 번만 돌려준다")
    void paidShippingRefundedOnceOnLastReturn() throws Exception {
        jdbc.update("UPDATE market SET free_shipping_threshold = 100000 WHERE market_id = ?", brand.marketId());
        // 첫 반품이 끝나도 구매확정되지 않게 방금 배송완료로 둔다.
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group(), LocalDateTime.now().minusHours(1));
        OrderProduct cream = itemsOf(group).get(0);

        Long first = returnClaim(group, cream, 1, ClaimReason.CHANGE_OF_MIND);
        assertExpectedRefund(first, 0, CREAM_PRICE - RETURN_FEE);
        passClaim(first);
        Long last = returnClaim(group, cream, 1, ClaimReason.CHANGE_OF_MIND);
        assertExpectedRefund(last, DELIVERY_FEE, CREAM_PRICE + DELIVERY_FEE - RETURN_FEE);
        passClaim(last);
        assertExpectedRefund(last, DELIVERY_FEE, CREAM_PRICE + DELIVERY_FEE - RETURN_FEE);

        assertThat(returnRefunds(group)).containsExactly(CREAM_PRICE - RETURN_FEE,
                CREAM_PRICE + DELIVERY_FEE - RETURN_FEE);
    }

    @Test
    @DisplayName("제주 — 권역 추가비를 반품은 한 번, 교환은 두 번 더한다")
    void surchargePerTrip() throws Exception {
        jdbc.update("UPDATE market SET jeju_surcharge = ? WHERE market_id = ?", JEJU_SURCHARGE, brand.marketId());
        jdbc.update("UPDATE delivery_address SET zip_code = '63100' WHERE address_id = ?", address.getId());
        OrderDeliveryGroup returned = deliveredFrom(purchase(creamVariant, 1).group());
        OrderDeliveryGroup exchanged = deliveredFrom(purchase(creamVariant, 1).group());

        Long returnId = returnClaim(returned, itemsOf(returned).get(0), 1, ClaimReason.CHANGE_OF_MIND);
        assertThat(collectionOf(returnId).getReturnFeeDeduction()).isEqualTo(RETURN_FEE + JEJU_SURCHARGE);

        Long exchangeId = exchangeClaim(exchanged, ClaimReason.CHANGE_OF_MIND);
        assertThat(onlyCharge(exchangeId).getAmount()).isEqualTo(EXCHANGE_FEE + JEJU_SURCHARGE * 2);
    }

    // ------------------------------------------------------------------ 귀책 변경

    @Test
    @DisplayName("통과 + 브랜드 귀책 — 배송비 차감이 없어지고, 소비자가 선불로 낸 적이 없어 따로 돌려줄 운임도 없다")
    void passWithSellerFault() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group());
        Long claimId = returnClaim(group, itemsOf(group).get(0), 2, ClaimReason.CHANGE_OF_MIND);
        receive(claimId);
        sellerPost("/v1/seller/claims/" + claimId + "/inspection/pass", Map.of("faultToSeller", true))
                .andExpect(status().isOk());

        assertThat(returnRefunds(group)).containsExactly(CREAM_PRICE * 2);
        assertThat(refundTasks(group)).extracting(RefundTask::source).doesNotContain("FREIGHT_REFUND");
    }

    @Test
    @DisplayName("반품 사유 번복 — 착불 운임(3,000)과 최초 배송비를 한 번씩만 뺀다")
    void returnOverturned() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group());
        Long claimId = returnClaim(group, itemsOf(group).get(0), 2, ClaimReason.DAMAGED_OR_DEFECTIVE);
        receive(claimId);
        overturn(claimId);

        assertThat(returnRefunds(group)).containsExactly(CREAM_PRICE * 2 - DELIVERY_FEE - RETURN_FEE);

        confirmedGroup(serumVariant, 1);
        endGroupBuy();
        Settlement s = generate(GENERATED_AT);
        assertThat(s.getReturnDeductionFeeAmount() + s.getFreightAdjustmentAmount())
                .isEqualTo(DELIVERY_FEE + RETURN_FEE);
        assertPayoutAddsUp(s);
    }

    @Test
    @DisplayName("교환 사유 번복 — 왕복 6,000 을 결제해야 다시 보낸다")
    void exchangeOverturned() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 1).group());
        Long claimId = exchangeClaim(group, ClaimReason.DAMAGED_OR_DEFECTIVE);
        assertThat(charges(claimId)).isEmpty();
        receive(claimId);
        overturn(claimId);

        assertThat(onlyCharge(claimId).getAmount()).isEqualTo(EXCHANGE_FEE);
        assertThat(onlyCharge(claimId).getStatus()).isEqualTo(ClaimChargeStatus.PENDING);

        // 고정 금액은 재발송 편도가 아니라 왕복 교환 배송비다 — 할 일 문구도 그렇게 부른다(12-26 요청 2-3)
        String order = mockMvc.perform(get("/v1/user/orders/" + group.getOrder().getId()).header(HttpHeaders.AUTHORIZATION, consumerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(order).contains("교환 배송비 결제 필요").doesNotContain("재발송 배송비 결제 필요");
    }

    // ------------------------------------------------------------------ 검수 반려

    @Test
    @DisplayName("전체 반려 — 착불 회수 3,000 + 재발송 3,000 을 결제한다 · 뺀 배송비가 없으므로 정산에도 남지 않는다")
    void fullyRejected() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group());
        Long claimId = returnClaim(group, itemsOf(group).get(0), 2, ClaimReason.CHANGE_OF_MIND);
        receive(claimId);
        reject(claimId, null, false);

        assertThat(onlyCharge(claimId).getAmount()).isEqualTo(RETURN_FEE + (EXCHANGE_FEE - RETURN_FEE));
        assertThat(onlyCharge(claimId).getStatus()).isEqualTo(ClaimChargeStatus.PENDING);
        assertThat(freightRows(claimId)).singleElement().satisfies(row -> {
            assertThat(row.getTrigger()).isEqualTo(FreightAdjustmentTrigger.REJECT_WITH_COLLECT);
            assertThat(row.getCollectFreight()).isEqualTo(RETURN_FEE);
        });
        assertThat(collectionOf(claimId).totalDeduction()).isZero();
        assertThat(returnRefunds(group)).isEmpty();
    }

    @Test
    @DisplayName("일부 반려 — 통과분 환불액에서 최초 배송비 · 반품 배송비 · 재발송비를 뺀다")
    void partiallyRejected() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group());
        Long claimId = returnClaim(group, itemsOf(group).get(0), 2, ClaimReason.CHANGE_OF_MIND);
        receive(claimId);
        reject(claimId, 1, false);

        assertThat(onlyCharge(claimId).getAmount()).isEqualTo(EXCHANGE_FEE - RETURN_FEE);
        assertThat(onlyCharge(claimId).getStatus()).isEqualTo(ClaimChargeStatus.DEDUCTED);
        assertThat(returnRefunds(group)).containsExactly(CREAM_PRICE - DELIVERY_FEE - RETURN_FEE - 3_000);
    }

    @Test
    @DisplayName("교환 반려 — 요청 때 낸 6,000 으로 충당 · 브랜드 귀책 반려면 6,000 을 돌려준다")
    void exchangeRejected() throws Exception {
        OrderDeliveryGroup covered = deliveredFrom(purchase(creamVariant, 1).group());
        Long coveredId = paidExchange(covered);
        receive(coveredId);
        reject(coveredId, null, false);
        assertThat(charges(coveredId)).extracting(OrderClaimCharge::getStatus)
                .containsExactlyInAnyOrder(ClaimChargeStatus.PAID, ClaimChargeStatus.COVERED);

        OrderDeliveryGroup waived = deliveredFrom(purchase(creamVariant, 1).group());
        Long waivedId = paidExchange(waived);
        receive(waivedId);
        reject(waivedId, null, true);
        assertThat(charges(waivedId)).extracting(OrderClaimCharge::getStatus)
                .containsExactlyInAnyOrder(ClaimChargeStatus.REFUNDED, ClaimChargeStatus.WAIVED);
    }

    @Test
    @DisplayName("일부 반려의 이의 인용 — 반려 상품 대금 + 뺐던 재발송비, 그리고 뺐던 최초 · 반품 배송비까지 전부 돌아온다")
    void disputeRestoresEveryDeduction() throws Exception {
        OrderDeliveryGroup group = deliveredFrom(purchase(creamVariant, 2).group());
        Long claimId = returnClaim(group, itemsOf(group).get(0), 2, ClaimReason.CHANGE_OF_MIND);
        receive(claimId);
        reject(claimId, 1, false);
        Long rejectedId = jdbc.queryForObject("SELECT claim_id FROM order_claim WHERE collection_id = ? "
                + "AND rejected_at IS NOT NULL", Long.class, collectionOf(claimId).getId());

        adminGet("/v1/admin/claims/" + rejectedId).andExpect(status().isOk());
        com.fasterxml.jackson.databind.JsonNode before = json(appClaim(rejectedId)).get("refund");
        assertThat(before.path("disputeRefundAmount").isNumber()).isFalse();
        adminPost("/v1/admin/claims/" + rejectedId + "/dispute-acceptance", Map.of("detail", "배송 시점 오염 확인"))
                .andExpect(status().isOk());

        assertThat(refundTasks(group).stream().mapToInt(RefundTask::amount).sum()).isEqualTo(CREAM_PRICE * 2);
        // 앱 — 처음 환불액은 그대로 두고 이의로 돌려주는 금액을 따로 낸다. 둘을 더하면 실제 환불 총액이다(12-26 요청 2-1)
        com.fasterxml.jackson.databind.JsonNode after = json(appClaim(rejectedId)).get("refund");
        assertThat(after.get("amount").asLong()).isEqualTo(before.get("amount").asLong());
        assertThat(after.get("amount").asLong() + after.get("disputeRefundAmount").asLong()).isEqualTo(CREAM_PRICE * 2);
        assertThat(after.get("disputeRefundConfirmed").isBoolean()).isTrue();
    }

    // ------------------------------------------------------------------ helpers

    /** 지급 검산 — 매출 − 수수료 − 리워드 + 배송비 줄들. */
    private static void assertPayoutAddsUp(Settlement s) {
        assertThat(s.getBrandPayoutAmount() + s.getBrandClawbackAmount()).isEqualTo(s.getConfirmedSalesAmount()
                - s.getPgFeeAmount() - s.getPlatformFeeAmount() - s.getRewardAmount() - s.getRewardVatAmount()
                + s.getReshipFeeAmount() + s.getConsumerDeliveryFeeAmount() + s.getReturnDeductionFeeAmount()
                + s.getFreightAdjustmentAmount());
    }

    private org.springframework.test.web.servlet.ResultActions form(OrderDeliveryGroup group, String type) throws Exception {
        return mockMvc.perform(get("/v1/user/claims/form?orderProductId=" + itemsOf(group).get(0).getId() + "&type=" + type)
                .header(HttpHeaders.AUTHORIZATION, consumerToken));
    }

    private org.springframework.test.web.servlet.ResultActions appClaim(Long claimId) throws Exception {
        return mockMvc.perform(get("/v1/user/claims/" + claimId).header(HttpHeaders.AUTHORIZATION, consumerToken))
                .andExpect(status().isOk());
    }

    /** 소비자 앱 · 파트너센터가 보여 주는 환불액 — 판정 전 예정액이 확정액과 같은 식이어야 한다. */
    private void assertExpectedRefund(Long claimId, int paidFeeRefund, int amount) throws Exception {
        appClaim(claimId).andExpect(jsonPath("$.refund.paidFeeRefund").value(paidFeeRefund))
                .andExpect(jsonPath("$.refund.amount").value(amount));
        sellerGet("/v1/seller/claims/" + claimId).andExpect(status().isOk())
                .andExpect(jsonPath("$.refund.paidDeliveryFeeRefund").value(paidFeeRefund))
                .andExpect(jsonPath("$.refund.requestExpectedAmount").value(amount));
    }

    private void receive(Long claimId) throws Exception {
        sellerPost("/v1/seller/claims/receive", Map.of("claimIds", List.of(claimId)))
                .andExpect(jsonPath("$.succeeded").value(1));
    }

    private void overturn(Long claimId) throws Exception {
        sellerPost("/v1/seller/claims/" + claimId + "/inspection/overturn",
                Map.of("explanation", "외관 손상이 없고 정상 작동합니다.", "evidenceImageUrls", List.of(EVIDENCE)))
                .andExpect(status().isOk());
    }

    private void reject(Long claimId, Integer rejectedQuantity, boolean faultToSeller) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("reasonCode", "USED", "detail", "사용 흔적이 있습니다.",
                "consumerMessage", "사용 흔적이 있습니다.", "evidenceImageUrls", List.of(EVIDENCE),
                "faultChangedToSeller", faultToSeller));
        if (rejectedQuantity != null) {
            body.put("rejectedQuantity", rejectedQuantity);
        }
        sellerPost("/v1/seller/claims/" + claimId + "/inspection/reject", body).andExpect(status().isOk());
    }

    /** 교환 요청 — 고객 귀책이면 결제 대기 초안으로 남는다. 바꿀 옵션은 같은 가격의 「리필」이다. */
    private Long exchangeClaim(OrderDeliveryGroup group, ClaimReason reason) {
        OrderProduct item = itemsOf(group).get(0);
        return claimService.request(new OrderClaimService.RequestCommand(consumer.getId(), group.getId(),
                ClaimType.EXCHANGE, reason, reason.isDetailRequired() ? "상세 내용입니다" : null, List.of(),
                List.of(new OrderClaimService.Item(item.getId(), 1, refill().getVariantId())),
                new OrderClaimService.Invoice(DeliveryCarrier.CJ, nextTrackingNumber()), null, null),
                LocalDateTime.now()).claimIds().get(0);
    }

    private Long paidExchange(OrderDeliveryGroup group) {
        Long claimId = exchangeClaim(group, ClaimReason.CHANGE_OF_MIND);
        assertThat(onlyCharge(claimId).getAmount()).isEqualTo(EXCHANGE_FEE);
        claimService.onChargePaid(onlyCharge(claimId).getId(), "clm-fixed-" + claimId, LocalDateTime.now());
        return claimId;
    }

    private ProductVariant refill() {
        Product product = productVariantRepository.findByProductIdsOrderByVariantId(List.of(cream.getProductId()))
                .get(0).getProduct();
        ProductVariant added = productVariantRepository.save(new ProductVariant(product, "리필",
                creamVariant.getRegularPrice(), creamVariant.getSalePrice(), 5, false));
        jdbc.update("INSERT INTO contract_item_option (contract_item_id, variant_id, variant_name, regular_price, "
                + "min_quantity, sort_order) SELECT contract_item_id, ?, '리필', regular_price, 0, 1 "
                + "FROM contract_item_option WHERE variant_id = ?", added.getVariantId(), creamVariant.getVariantId());
        return added;
    }

    private OrderClaimCollection collectionOf(Long claimId) {
        return inTransaction(() -> {
            OrderClaimCollection collection = claimRepository.findById(claimId).orElseThrow().getCollection();
            collection.getReturnDeduction();
            return collection;
        });
    }

    private List<OrderClaimCharge> charges(Long claimId) {
        return chargeRepository.findByCollectionId(collectionOf(claimId).getId());
    }

    private OrderClaimCharge onlyCharge(Long claimId) {
        assertThat(charges(claimId)).hasSize(1);
        return charges(claimId).get(0);
    }

    private List<OrderClaimFreightAdjustment> freightRows(Long claimId) {
        return freightRepository.findByClaimCollectionIdOrderByIdAsc(collectionOf(claimId).getId());
    }

    private List<Integer> returnRefunds(OrderDeliveryGroup group) {
        return refundTasks(group).stream().filter(task -> "CLAIM_RETURN_PASSED".equals(task.source()))
                .map(RefundTask::amount).toList();
    }
}
