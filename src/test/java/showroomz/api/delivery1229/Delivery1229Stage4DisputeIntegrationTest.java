package showroomz.api.delivery1229;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 AH-26(재발송 대기 이의 · 재발송 막기) · AH-4(사유 번복 이의 인용). */
@DisplayName("[통합] 68 4 · 5단계 — 재발송 대기 이의 · 사유 번복 이의")
class Delivery1229Stage4DisputeIntegrationTest extends ClaimTestSupport {

    private static final String ADMIN_CLAIMS = "/v1/admin/claims";
    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("dispute1229@showroomz.test", "운영자"));
    }

    /** 반려하고 재발송비까지 정리돼 재발송 대기인 반품. */
    private Long rejectedReadyClaim() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        inTransaction(() -> {
            claimService.markReshipFeePaid(chargeIdOf(claimId), "pay-" + claimId, consumer.getId(), java.time.LocalDateTime.now());
            return null;
        });
        assertThat(claimStatus(claimId)).isEqualTo("RESHIP_READY");
        return claimId;
    }

    @Test
    @DisplayName("AH-26 — 재발송 대기에서도 이의 · 그동안 송장 등록 · 업로드 · 할 일에서 빠지고, 반려 유지로 판정하면 바로 풀린다")
    void heldWhileDisputed() throws Exception {
        Long claimId = rejectedReadyClaim();
        userGet(USER_CLAIMS + "/" + claimId).andExpect(status().isOk());
        sellerGet(SELLER_CLAIMS + "/summary").andExpect(jsonPath("$.kpi.reship").value(1));
        dispute(claimId).andExpect(status().isCreated());

        sellerGet(SELLER_CLAIMS + "/summary").andExpect(jsonPath("$.kpi.reship").value(0))
                .andExpect(jsonPath("$.tabCounts.RESHIP").value(1));
        sellerGet(SELLER_CLAIMS + "?tab=RESHIP").andExpect(jsonPath("$.content[0].dispute.filed").value(true))
                .andExpect(jsonPath("$.content[0].actions.canRegisterReshipment").value(false));
        String invoice = newInvoice();
        registerReship(claimId, "CJ", invoice).andExpect(status().isOk()).andExpect(jsonPath("$.succeeded").value(0))
                .andExpect(jsonPath("$.skipped[0].code").value("CLAIM_RESHIP_HELD_BY_DISPUTE"));
        uploadReshipments(xlsx(List.of(new String[]{"접수번호", "택배사", "송장번호"}, new String[]{"CLM-" + claimId, "CJ대한통운", invoice})))
                .andExpect(jsonPath("$.rows[0].errorCode").value("HELD_BY_DISPUTE"));
        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(1));
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(jsonPath("$.canAcceptDispute").value(true));

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-rejection", Map.of("reason", "사용 흔적이 확인됩니다."))
                .andExpect(status().isOk());
        sellerGet(SELLER_CLAIMS + "/summary").andExpect(jsonPath("$.kpi.reship").value(1));
        registerReship(claimId, "CJ", invoice).andExpect(jsonPath("$.succeeded").value(1));
        dispute(claimId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLAIM_DISPUTE_CLOSED"));
    }

    @Test
    @DisplayName("AH-4 — 반품 사유 번복: 뺀 배송비만 환불하고 책임을 브랜드로 · 이의가 없으면 인용할 수 없다 · 두 번은 안 된다")
    void overturnedReturn() throws Exception {
        OrderDeliveryGroup group = deliveredGroup(creamVariant, 1);
        Long claimId = overturned(requestClaim(group, ClaimType.RETURN, ClaimReason.DAMAGED_OR_DEFECTIVE, allItems(group),
                newInvoice()).claimIds().get(0));
        int refunded = ((Number) jdbc.queryForObject("SELECT refund_amount FROM order_refund_task WHERE delivery_group_id = ? "
                + "AND source = 'CLAIM_RETURN_PASSED'", Integer.class, group.getId())).intValue();
        int deducted = jdbc.queryForObject("SELECT SUM(collect_freight) FROM order_claim_freight_adjustment WHERE claim_id = ?",
                Integer.class, claimId);
        assertThat(deducted).isPositive();
        assertThat(refunded).isLessThan(CREAM_WITH_FEE);

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "이의 없음")).andExpect(status().isConflict());
        userGet(USER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.inspection.disputableClaimId").value(claimId));
        dispute(claimId).andExpect(status().isCreated());
        userGet(USER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.inspection.disputableClaimId").doesNotExist());
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(jsonPath("$.canAcceptDispute").value(true))
                .andExpect(jsonPath("$.disputeRefundAmount").value(deducted));

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "배송 중 파손이 맞습니다."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(deducted))
                .andExpect(jsonPath("$.refundTaskId").isNumber());
        assertThat(jdbc.queryForObject("SELECT SUM(refund_amount) FROM order_refund_task WHERE delivery_group_id = ? "
                + "AND source = 'FREIGHT_REFUND'", Integer.class, group.getId())).isEqualTo(deducted);
        assertThat(claimRow(claimId)).containsEntry("fee_bearer", "SELLER").containsEntry("dispute_decision", "ACCEPTED");
        userGet(USER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.inspection.state").value("FAULT_CHANGED"));
        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "두 번째")).andExpect(status().isConflict());
        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
    }

    @Test
    @DisplayName("AH-4 — 교환 사유 번복: 결제 요청을 취소하고 바로 재발송 대기 · 검수를 통과한 교환이라 재발송은 막지 않는다")
    void overturnedExchange() throws Exception {
        OrderDeliveryGroup group = deliveredGroup(creamVariant, 1);
        Long claimId = overturned(exchangeClaim(group, addSamePriceVariant(creamVariant, 5)));
        assertThat(claimStatus(claimId)).isEqualTo("REJECT_HOLD");
        dispute(claimId).andExpect(status().isCreated());
        assertThat(collectionRow(collectionIdOf(claimId)).get("dispute_paused_at")).isNotNull();

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "불량이 맞습니다."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(0))
                .andExpect(jsonPath("$.refundTaskId").doesNotExist());
        assertThat(claimStatus(claimId)).isEqualTo("RESHIP_READY");
        assertThat(chargeStatusOf(claimId)).isEqualTo("VOID");
        assertThat(collectionRow(collectionIdOf(claimId)).get("dispute_paused_at")).isNull();
        registerReship(claimId, "CJ", newInvoice()).andExpect(jsonPath("$.succeeded").value(1));
    }

    private static final int CREAM_WITH_FEE = 27_200 + 3_000;

    private Long overturned(Long claimId) throws Exception {
        sellerPost(SELLER_CLAIMS + "/" + received(claimId) + "/inspection/overturn", Map.of("explanation", "사용 흔적이 있어요",
                "evidenceImageUrls", List.of("https://img.test/o1.jpg"))).andExpect(status().isOk());
        return claimId;
    }

    private ResultActions dispute(Long claimId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("type", "CANCEL_EXCHANGE_RETURN");
        body.put("content", "받았을 때부터 그랬어요.");
        body.put("imageUrls", List.of());
        body.put("claimId", claimId);
        return userPost("/v1/user/inquiries", body);
    }

    private ResultActions adminGet(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin));
    }

    private ResultActions adminPost(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }
}
