package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.support.BrandFixture;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 9단계 B — 소비자 1:1 문의를 브랜드에 확인(AJ-28 · AK-44). */
@DisplayName("[통합] 68 9단계 — 소비자 문의를 브랜드에 확인")
class Delivery1229Stage9BrandCheckIntegrationTest extends ClaimTestSupport {

    private static final String INQUIRIES = "/v1/admin/inquiries";
    private static final String QUESTION = "이 주문이 언제 출고되는지 알려 주세요.";

    private String admin;
    private OrderDeliveryGroup group;
    private Long orderId;

    @BeforeEach
    void setUpOrder() throws Exception {
        admin = adminToken(fixture.createAdmin("stage9b@showroomz.test", "김운영"));
        group = paidGroup();
        orderId = jdbc.queryForObject("SELECT order_id FROM order_delivery_group WHERE delivery_group_id = ?", Long.class, group.getId());
    }

    @Test
    @DisplayName("요청하면 기한이 3영업일로 늘고 소비자에게 한 번 알린다 — 카드에 소비자 이름 · 연락처가 없고, 브랜드의 답은 문의에 한 번 붙는다")
    void requestAndAnswer() throws Exception {
        Long id = inquiry("언제 오나요?", orderId);
        JsonNode before = inquiryOf(id);
        assertThat(before.get("canRequestBrandCheck").asBoolean()).isTrue();
        assertThat(before.at("/linked/order/lines/0/marketId").asLong()).isEqualTo(marketId());
        assertThat(before.at("/linked/order/lines/0/trackingNumber").isNull()).isTrue();
        shipped(prepared(group), "CJ", "618800001111");
        JsonNode line = inquiryOf(id).at("/linked/order/lines/0");
        assertThat(line.get("trackingNumber").asText()).isEqualTo("618800001111");
        assertThat(line.get("carrierLabel").asText()).isEqualTo("CJ대한통운");
        assertThat(line.get("confirmedAt").isNull()).isTrue();

        ask(id, marketId()).andExpect(status().isOk()).andExpect(jsonPath("$.brandCheck.state").value("REQUESTED"));
        JsonNode after = inquiryOf(id);
        assertThat(after.get("dueAt").asText()).isGreaterThan(before.get("dueAt").asText()).endsWith("23:59:59Z");
        assertThat(after.get("canRequestBrandCheck").asBoolean()).isFalse();
        assertThat(after.at("/brandCheck/requestedByName").asText()).isEqualTo("김운영");
        assertThat(rows("SELECT COUNT(*) FROM notification WHERE type = 'INQUIRY_IN_PROGRESS'")).isEqualTo(1);
        assertThat(rows("SELECT COUNT(*) FROM notification WHERE type = 'CONSUMER_INQUIRY_CHECK'")).isEqualTo(1);

        long threadId = after.at("/brandCheck/threadId").asLong();
        long cardId = after.at("/brandCheck/messageId").asLong();
        JsonNode card = message(threadId, cardId).at("/card");
        assertThat(card.at("/detail/inquiryCheck/state").asText()).isEqualTo("REQUESTED");
        assertThat(card.at("/detail/inquiryCheck/body").asText()).isEqualTo(QUESTION);
        assertThat(card.at("/detail/inquiryCheck/items/0/deliveryGroupId").asLong()).isEqualTo(group.getId());
        assertThat(card.at("/detail/inquiryCheck").hasNonNull("inquiryId")).isFalse();
        Map<String, Object> user = jdbc.queryForMap("SELECT nickname, phone_number FROM users WHERE user_id = ?", consumer.getId());
        for (Object secret : user.values()) {
            if (secret != null) {
                assertThat(card.toString()).doesNotContain(secret.toString());
            }
        }

        String key = UUID.randomUUID().toString();
        reply(threadId, cardId, key, "내일 출고합니다.").andExpect(status().isCreated());
        reply(threadId, cardId, key, "내일 출고합니다.").andExpect(status().is2xxSuccessful());
        reply(threadId, cardId, UUID.randomUUID().toString(), "모레 출고합니다.").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INQUIRY_BRAND_CHECK_ALREADY_ANSWERED"));

        JsonNode answered = inquiryOf(id).get("brandCheck");
        assertThat(answered.get("state").asText()).isEqualTo("ANSWERED");
        assertThat(answered.get("answerContent").asText()).isEqualTo("내일 출고합니다.");
        // 답은 문의에서 처리하므로 채널의 「답할 것」이 되지 않는다.
        assertThat(jdbc.queryForObject("SELECT awaiting_since FROM message_thread WHERE thread_id = ?", LocalDateTime.class, threadId)).isNull();
        assertThat(message(threadId, cardId).at("/card/detail/inquiryCheck/state").asText()).isEqualTo("ANSWERED");
    }

    @Test
    @DisplayName("브랜드의 답 없이 먼저 답변하거나 소비자가 지우면 카드가 닫히고 브랜드가 더 답할 수 없다")
    void closes() throws Exception {
        Long answered = inquiry("첫 문의", orderId);
        ask(answered, marketId()).andExpect(status().isOk());
        JsonNode check = inquiryOf(answered).get("brandCheck");
        http(HttpMethod.POST, INQUIRIES + "/" + answered + "/answer", Map.of("content", "곧 출고됩니다."), admin)
                .andExpect(status().is2xxSuccessful());
        assertClosed(check, "CONSUMER_ANSWERED");
        assertThat(inquiryOf(answered).at("/brandCheck/state").asText()).isEqualTo("CLOSED");

        Long deleted = inquiry("둘째 문의", orderId);
        ask(deleted, marketId()).andExpect(status().isOk());
        JsonNode other = inquiryOf(deleted).get("brandCheck");
        http(HttpMethod.DELETE, "/v1/user/inquiries/" + deleted, null, consumerToken).andExpect(status().is2xxSuccessful());
        assertClosed(other, "INQUIRY_DELETED");
    }

    @Test
    @DisplayName("그 주문에 없는 브랜드 400 · 두 번째 요청 409 · 주문 없는 문의 409 · 답변한 문의 400")
    void rejects() throws Exception {
        BrandFixture.Brand stranger = fixture.createBrand("stranger@showroomz.test", "남의브랜드");
        Long id = inquiry("언제 오나요?", orderId);
        ask(id, stranger.marketId()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INQUIRY_BRAND_CHECK_MARKET_INVALID"));
        ask(id, marketId()).andExpect(status().isOk());
        ask(id, marketId()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INQUIRY_BRAND_CHECK_ALREADY_REQUESTED"));

        Long plain = inquiry("회원 등급이 궁금해요", null);
        assertThat(inquiryOf(plain).get("canRequestBrandCheck").asBoolean()).isFalse();
        ask(plain, marketId()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INQUIRY_BRAND_CHECK_NOT_ALLOWED"));

        Long done = inquiry("답변한 문의", orderId);
        http(HttpMethod.POST, INQUIRIES + "/" + done + "/answer", Map.of("content", "답변"), admin).andExpect(status().is2xxSuccessful());
        ask(done, marketId()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INQUIRY_ALREADY_ANSWERED"));
    }

    @Test
    @DisplayName("답변할 문의는 기한이 이른 순 — 먼저 온 문의라도 브랜드에 물어보면 뒤로 간다")
    void sortedByDue() throws Exception {
        Long first = inquiry("먼저", orderId);
        Long second = inquiry("나중", null);
        assertThat(toAnswer()).containsExactly(first, second);
        ask(first, marketId()).andExpect(status().isOk());
        assertThat(toAnswer()).containsExactly(second, first);
    }

    // ------------------------------------------------------------------

    private void assertClosed(JsonNode check, String reason) throws Exception {
        long threadId = check.get("threadId").asLong();
        long cardId = check.get("messageId").asLong();
        JsonNode detail = message(threadId, cardId).at("/card/detail/inquiryCheck");
        assertThat(detail.get("state").asText()).isEqualTo("CLOSED");
        assertThat(detail.get("closeReason").asText()).isEqualTo(reason);
        reply(threadId, cardId, UUID.randomUUID().toString(), "늦은 답").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INQUIRY_BRAND_CHECK_CLOSED"));
    }

    private Long marketId() {
        return brand.marketId();
    }

    private Long inquiry(String content, Long order) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("type", "DELIVERY", "content", content));
        body.put("orderId", order);
        userPost("/v1/user/inquiries", body).andExpect(status().is2xxSuccessful());
        return jdbc.queryForObject("SELECT MAX(inquiry_id) FROM one_to_one_inquiry", Long.class);
    }

    private ResultActions ask(Long inquiryId, Long marketId) throws Exception {
        return http(HttpMethod.POST, INQUIRIES + "/" + inquiryId + "/brand-check", Map.of("marketId", marketId, "content", QUESTION), admin);
    }

    private ResultActions reply(long threadId, long cardId, String key, String content) throws Exception {
        return http(HttpMethod.POST, "/v1/seller/threads/" + threadId + "/messages",
                Map.of("clientMessageId", key, "content", content, "replyToMessageId", cardId), brandToken);
    }

    private JsonNode inquiryOf(Long id) throws Exception {
        return json(http(HttpMethod.GET, INQUIRIES + "/" + id, null, admin).andExpect(status().isOk()));
    }

    private JsonNode message(long threadId, long messageId) throws Exception {
        for (JsonNode m : json(http(HttpMethod.GET, "/v1/seller/threads/" + threadId + "/messages", null, brandToken)
                .andExpect(status().isOk())).get("content")) {
            if (m.get("messageId").asLong() == messageId) {
                return m;
            }
        }
        throw new AssertionError("no message " + messageId);
    }

    private List<Long> toAnswer() throws Exception {
        List<Long> ids = new ArrayList<>();
        json(http(HttpMethod.GET, INQUIRIES + "?status=TO_ANSWER", null, admin).andExpect(status().isOk())).get("content")
                .forEach(row -> ids.add(row.get("inquiryId").asLong()));
        return ids;
    }

    private long rows(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private ResultActions http(HttpMethod method, String url, Object body, String token) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, url).header(HttpHeaders.AUTHORIZATION, token);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(toJson(body));
        }
        return mockMvc.perform(builder);
    }
}
