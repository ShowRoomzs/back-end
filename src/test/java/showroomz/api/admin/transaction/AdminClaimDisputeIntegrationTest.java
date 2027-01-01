package showroomz.api.admin.transaction;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.TrackSnapshot;
import showroomz.support.BrandFixture;
import showroomz.support.IntegrationTest;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 반려 이의 자동 연결(기획 §38-8 B-12 확정 2026-10-09) — 앱 「이의 제기」 문의가 클레임에 붙고, 어드민 반품·교환(06b)이
 * 요약 「반려 이의 N건」 · 목록 보조줄 · 상세 ④ 「소비자 이의」로 보인다. 기각은 문의 답변, 인용은 반려 보류 종결로 빠진다.
 */
@IntegrationTest
class AdminClaimDisputeIntegrationTest extends ClaimTestSupport {

    private static final String INQUIRIES = "/v1/user/inquiries";
    private static final String ADMIN_CLAIMS = "/v1/admin/claims";

    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("dispute-ops@showroomz.test", "운영자"));
    }

    @Test
    @DisplayName("[DP-01] 이의 제기 — 문의에 claimId · 클레임 주문이 채워지고 어드민 요약 · 목록 · 상세에 보인다")
    void disputeLinkedAndShownToAdmin() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));

        long inquiryId = json(dispute(claimId, null).andExpect(status().isCreated())).get("inquiryId").asLong();

        Map<String, Object> inquiry = jdbc.queryForMap("SELECT claim_id, order_id FROM one_to_one_inquiry WHERE inquiry_id = ?",
                inquiryId);
        assertThat(((Number) inquiry.get("claim_id")).longValue()).isEqualTo(claimId);
        assertThat(((Number) inquiry.get("order_id")).longValue()).isEqualTo(orderIdOf(claimId));
        assertThat(((Number) claimRow(claimId).get("dispute_inquiry_id")).longValue()).isEqualTo(inquiryId);
        assertThat(claimRow(claimId).get("disputed_at")).isNotNull();

        adminGet(ADMIN_CLAIMS + "/summary").andExpect(status().isOk()).andExpect(jsonPath("$.disputeCount").value(1));
        JsonNode rows = json(adminGet(ADMIN_CLAIMS + "?tab=REJECT_HOLD").andExpect(status().isOk())).get("content");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("disputeOpen").asBoolean()).isTrue();
        assertThat(rows.get(0).get("disputedAt").isNull()).isFalse();
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(status().isOk())
                .andExpect(jsonPath("$.dispute.inquiryId").value(inquiryId))
                .andExpect(jsonPath("$.dispute.inquiryNumber").value(org.hamcrest.Matchers.startsWith("INQ-")))
                .andExpect(jsonPath("$.dispute.content").value("받았을 때부터 오염이 있었습니다."))
                .andExpect(jsonPath("$.dispute.imageUrls[0]").value("https://img.test/d1.jpg"))
                .andExpect(jsonPath("$.dispute.answered").value(false));
        userGet(INQUIRIES + "/" + inquiryId).andExpect(status().isOk()).andExpect(jsonPath("$.claimId").value(claimId));
    }

    @Test
    @DisplayName("[DP-02] 이의 없는 반려 보류 — 요약 0 · 상세 dispute null")
    void noDispute() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));

        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(jsonPath("$.dispute").doesNotExist());
    }

    @Test
    @DisplayName("[DP-03] 가드 — 반려 보류 아님 409 · 남의 클레임 404 · 유형 다름 400 · 다른 주문 400")
    void guards() throws Exception {
        Long received = received(returnClaim(deliveredGroup(creamVariant, 1)));
        dispute(received, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLAIM_STATE_CHANGED"));

        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        Users stranger = createConsumer("dispute-stranger", "타인");
        String strangerToken = bearerToken(stranger.getEmail(), RoleType.USER, stranger.getId());
        mockMvc.perform(post(INQUIRIES).header(HttpHeaders.AUTHORIZATION, strangerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(disputeBody(claimId, null))))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CLAIM_NOT_FOUND"));

        Map<String, Object> wrongType = disputeBody(claimId, null);
        wrongType.put("type", "DELIVERY");
        userPost(INQUIRIES, wrongType).andExpect(status().isBadRequest());

        Long otherOrderId = orderIdOf(received);
        userPost(INQUIRIES, disputeBody(claimId, otherOrderId)).andExpect(status().isBadRequest());

        assertThat(claimRow(claimId).get("dispute_inquiry_id")).isNull();
    }

    @Test
    @DisplayName("[DP-04 · 68 AH-34] 답변 전 이의가 있으면 409 — 답변(기각) 뒤에도 다시 걸 수 없다(CLAIM_DISPUTE_CLOSED)")
    void oneWaitingDisputeAtATime() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        long first = json(dispute(claimId, null).andExpect(status().isCreated())).get("inquiryId").asLong();

        dispute(claimId, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLAIM_DISPUTE_ALREADY_EXISTS"));

        // [68 AJ-26 · AJ-3] 반려 이의는 「답변할 문의」와 메뉴 숫자에서 빠지고, 전체 목록 행에 claimId · 구분 · 주문번호가 있다.
        // 문의번호 · 주문번호로도 찾는다.
        adminGet("/v1/admin/inquiries?status=TO_ANSWER").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
        adminGet("/v1/admin/inquiries/summary").andExpect(jsonPath("$.unansweredCount").value(0));
        JsonNode row = json(adminGet("/v1/admin/inquiries?status=ALL")).get("content").get(0);
        assertThat(row.get("claimId").asLong()).isEqualTo(claimId);
        assertThat(row.get("kind").asText()).isEqualTo("CLAIM_DISPUTE");
        String inquiryNumber = json(adminGet("/v1/admin/inquiries/" + first)).get("inquiryNumber").asText();
        adminGet("/v1/admin/inquiries?keyword=" + inquiryNumber).andExpect(jsonPath("$.content[0].inquiryId").value(first));
        if (!row.get("orderNumber").isNull()) {
            adminGet("/v1/admin/inquiries?keyword=" + row.get("orderNumber").asText())
                    .andExpect(jsonPath("$.content[0].inquiryId").value(first));
        }

        // [68 AJ-24] 이의 문의는 일반 답변으로 답할 수 없다 — 반려 유지 판정으로만.
        adminPost("/v1/admin/inquiries/" + first + "/answer", Map.of("content", "일반 답변"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INQUIRY_ANSWER_VIA_DISPUTE"));
        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-rejection", Map.of("reason", "검수 사진상 사용 흔적이 확인되어 반려가 유지됩니다."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.decision").value("REJECT_KEPT"));
        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-rejection", Map.of("reason", "두 번째 판정"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLAIM_DISPUTE_CLOSED"));
        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "늦은 인용"))
                .andExpect(status().isConflict());
        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(jsonPath("$.dispute.answered").value(true));

        // [F-B03] 기각 뒤 목록 행 — 미처리는 풀리지만 가장 최근 이의 시각은 남는다 · [F-B04] 상세 답변 시각 · 사진 복사.
        JsonNode answeredRow = json(adminGet(ADMIN_CLAIMS + "?tab=REJECT_HOLD")).at("/content/0");
        assertThat(answeredRow.at("/claim/claimId").asLong()).isEqualTo(claimId);
        assertThat(answeredRow.get("disputeOpen").asBoolean()).isFalse();
        assertThat(answeredRow.get("disputedAt").isNull()).isFalse();
        JsonNode answered = json(adminGet(ADMIN_CLAIMS + "/" + claimId)).get("dispute");
        assertThat(answered.get("inquiryId").asLong()).isEqualTo(first);
        assertThat(answered.get("answeredAt").isNull()).isFalse();
        assertThat(answered.get("imageUrls")).extracting(JsonNode::asText).containsExactly("https://img.test/d1.jpg");

        // [68 AH-34] 판정(답변)이 끝난 반려에는 이의를 다시 받지 않는다 — 결제 기한이 계속 멈추지 않게.
        dispute(claimId, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLAIM_DISPUTE_CLOSED"));
        assertThat(((Number) claimRow(claimId).get("dispute_inquiry_id")).longValue()).isEqualTo(first);
        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
    }

    @Test
    @DisplayName("[1226 AJ-2 · 68 AH-25] 인용하면 연결된 1:1 문의가 판정 사유로 답변 완료가 된다")
    void acceptAnswersInquiry() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        long inquiryId = json(dispute(claimId, null).andExpect(status().isCreated())).get("inquiryId").asLong();

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "배송 중 오염으로 판단"))
                .andExpect(status().isOk());

        userGet(INQUIRIES + "/" + inquiryId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.answerContent").value("배송 중 오염으로 판단")); // 판정 사유 그대로(68 AH-25)
        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
    }

    @Test
    @DisplayName("[F-B02] 요약 브랜드 한정 — disputeCount 는 그 브랜드의 이의만 센다 · 전체는 합")
    void disputeCountByMarket() throws Exception {
        Long mine = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        dispute(mine, null).andExpect(status().isCreated());
        BrandFixture.Brand other = otherBrand();
        String otherToken = sellerToken(other.seller());
        ProductVariant variant = openOtherBrandGroupBuy(other);
        OrderDeliveryGroup group = paidOtherBrandGroup(other, variant);
        sellerPost(otherToken, SELLER_ORDERS + "/prepare-start", Map.of("deliveryGroupIds", List.of(group.getId())))
                .andExpect(jsonPath("$.succeeded").value(1));
        sellerPost(otherToken, SELLER_ORDERS + "/shipments", Map.of("rows", List.of(shipmentRow(group.getId(), "CJ", newInvoice()))))
                .andExpect(jsonPath("$.succeeded").value(1));
        LocalDateTime deliveredAt = LocalDateTime.now().minusHours(1).withNano(0);
        fulfillmentService.applyTracking(deliveryGroupRepository.findOwned(group.getId(), other.marketId()).orElseThrow(),
                Optional.of(new TrackSnapshot(deliveredAt, deliveredAt, false, false)), LocalDateTime.now(), 24, 7);
        Long theirs = requestClaim(group, ClaimType.RETURN, ClaimReason.CHANGE_OF_MIND, allItems(group), newInvoice())
                .claimIds().get(0);
        sellerPost(otherToken, SELLER_CLAIMS + "/receive", Map.of("claimIds", List.of(theirs)))
                .andExpect(jsonPath("$.succeeded").value(1));
        sellerPost(otherToken, SELLER_CLAIMS + "/" + theirs + "/inspection/reject", rejectBody()).andExpect(status().isOk());
        dispute(theirs, null).andExpect(status().isCreated());

        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(2));
        adminGet(ADMIN_CLAIMS + "/summary?marketId=" + brand.marketId()).andExpect(jsonPath("$.disputeCount").value(1));
        adminGet(ADMIN_CLAIMS + "/summary?marketId=" + other.marketId()).andExpect(jsonPath("$.disputeCount").value(1));
        adminGet(ADMIN_CLAIMS + "/summary?marketId=999999").andExpect(jsonPath("$.disputeCount").value(0));
    }

    @Test
    @DisplayName("[DP-05] 이의 문의 수정은 내용만 — 주문을 바꾸면 400 · 삭제하면 클레임 이의가 풀린다")
    void editAndDelete() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        long inquiryId = json(dispute(claimId, null).andExpect(status().isCreated())).get("inquiryId").asLong();
        Long otherOrderId = orderIdOf(received(returnClaim(deliveredGroup(creamVariant, 1))));

        Map<String, Object> edit = disputeBody(null, null);
        edit.put("content", "사진을 더 첨부합니다.");
        userPut(INQUIRIES + "/" + inquiryId, edit).andExpect(status().is2xxSuccessful());
        assertThat(jdbc.queryForObject("SELECT content FROM one_to_one_inquiry WHERE inquiry_id = ?", String.class, inquiryId))
                .isEqualTo("사진을 더 첨부합니다.");
        assertThat(((Number) jdbc.queryForObject("SELECT order_id FROM one_to_one_inquiry WHERE inquiry_id = ?",
                Long.class, inquiryId)).longValue()).isEqualTo(orderIdOf(claimId));

        edit.put("orderId", otherOrderId);
        userPut(INQUIRIES + "/" + inquiryId, edit).andExpect(status().isBadRequest());

        mockMvc.perform(delete(INQUIRIES + "/" + inquiryId).header(HttpHeaders.AUTHORIZATION, consumerToken))
                .andExpect(status().is2xxSuccessful());
        assertThat(claimRow(claimId).get("dispute_inquiry_id")).isNull();
        assertThat(claimRow(claimId).get("disputed_at")).isNull();
        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
    }

    @Test
    @DisplayName("[DP-06] 인용하면 반려 보류를 벗어나 요약에서 빠진다 — 상세에는 이의가 기록으로 남는다")
    void acceptedDisputeLeavesCount() throws Exception {
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        long inquiryId = json(dispute(claimId, null).andExpect(status().isCreated())).get("inquiryId").asLong();

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance",
                Map.of("detail", "1:1 문의 사진상 배송 시점 오염")).andExpect(status().isOk());

        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(0));
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(jsonPath("$.dispute.inquiryId").value(inquiryId));
        JsonNode rows = json(adminGet(ADMIN_CLAIMS + "?tab=DONE")).get("content");
        assertThat(rows).anySatisfy(row -> {
            assertThat(row.get("claim").get("claimId").asLong()).isEqualTo(claimId);
            assertThat(row.get("disputeOpen").asBoolean()).isFalse();
        });
    }

    @Test
    @DisplayName("[DP-07 · 68 AH-4] 교환 반려도 이의를 받는다 — 요약에 세고 인용할 수 있다")
    void exchangeDisputeRecordedButNotAcceptable() throws Exception {
        Long claimId = rejectedClaim(exchangeClaim(deliveredGroup(creamVariant, 1),
                addSamePriceVariant(creamVariant, 10)));

        dispute(claimId, null).andExpect(status().isCreated());

        adminGet(ADMIN_CLAIMS + "/summary").andExpect(jsonPath("$.disputeCount").value(1));
        adminGet(ADMIN_CLAIMS + "/" + claimId).andExpect(jsonPath("$.canAcceptDispute").value(true))
                .andExpect(jsonPath("$.dispute.answered").value(false));
    }

    // ------------------------------------------------------------------ 도우미

    @Test
    @DisplayName("[68 AH-4] 교환 반려도 이의를 받아들일 수 있다 — 새 상품 없이 환불로 끝 · 판정 ACCEPTED")
    void exchangeRejectionAccepted() throws Exception {
        ProductVariant to = addSamePriceVariant(creamVariant, 5);
        Long claimId = rejectedClaim(exchangeClaim(deliveredGroup(creamVariant, 1), to));
        dispute(claimId, null).andExpect(status().isCreated());

        adminPost(ADMIN_CLAIMS + "/" + claimId + "/dispute-acceptance", Map.of("detail", "검수 사진상 하자가 맞습니다"))
                .andExpect(status().isOk());
        assertThat(claimRow(claimId)).containsEntry("status", "COMPLETED").containsEntry("result", "REFUNDED")
                .containsEntry("dispute_decision", "ACCEPTED");
    }

    @Test
    @DisplayName("[68 AH-8] 탈퇴한 브랜드의 건만 운영자가 검수 판정 — 아니면 409 · 이력은 운영자")
    void operatorInspectsWithdrawnBrand() throws Exception {
        Long claimId = received(returnClaim(deliveredGroup(creamVariant, 1)));
        adminPost(ADMIN_CLAIMS + "/" + claimId + "/inspection/pass", Map.of()).andExpect(status().isConflict());

        jdbc.update("UPDATE market SET status = 'WITHDRAWN' WHERE market_id = ?", brand.marketId());
        adminPost(ADMIN_CLAIMS + "/" + claimId + "/inspection/pass", Map.of()).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT actor_type FROM order_claim_history WHERE claim_id = ? "
                + "AND event_type = 'INSPECTION_PASSED'", String.class, claimId)).isEqualTo("ADMIN");
    }

    private ResultActions dispute(Long claimId, Long orderId) throws Exception {
        return userPost(INQUIRIES, disputeBody(claimId, orderId));
    }

    private static Map<String, Object> disputeBody(Long claimId, Long orderId) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", "CANCEL_EXCHANGE_RETURN");
        body.put("content", "받았을 때부터 오염이 있었습니다.");
        body.put("imageUrls", List.of("https://img.test/d1.jpg"));
        body.put("claimId", claimId);
        body.put("orderId", orderId);
        return body;
    }

    private Long orderIdOf(Long claimId) {
        return ((Number) claimRow(claimId).get("order_id")).longValue();
    }

    private ResultActions userPut(String url, Object body) throws Exception {
        return mockMvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, consumerToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions adminGet(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin));
    }

    private ResultActions adminPost(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }
}
