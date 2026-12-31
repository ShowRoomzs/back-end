package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.admin.thread.AdminThreadTestSupport;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.ContractCloseReasonCode;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.member.brand.service.BrandSanctionService;
import showroomz.domain.member.brand.type.BrandSuspensionReason;
import showroomz.domain.member.brand.type.SanctionReleaseReason;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;
import showroomz.domain.product.entity.Product;
import showroomz.support.BrandFixture;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 9단계 A — 운영팀 채널의 「답할 것」(AJ-50) · 요청 이름과 완료(AJ-51) · 상품 다시 진열 카드(AJ-58) · 답변 알림(AK-48 ①). */
@DisplayName("[통합] 68 9단계 — 답할 것 · 요청 · 확인 완료")
class Delivery1229Stage9RequestIntegrationTest extends AdminThreadTestSupport {

    @Autowired private BrandSanctionService brandSanctionService;
    @Autowired private showroomz.domain.message.service.OperatorChannelRequests channelRequests;

    // ------------------------------------------------------------------ 요청과 답변

    @Test
    @DisplayName("요청은 그냥 보낸 글로 빠지지 않고 [답변 쓰기]로 빠진다 — 두 번째 운영자는 409 와 먼저 한 답변을 받고 저장되지 않는다")
    void requestIsClosedOnlyByReply() throws Exception {
        Contract contract = seed(ContractStatus.SIGNING);
        long requestId = request(brandChannel, "CONTRACT_INQUIRY", "CONTRACT", contract.getId());

        channels("BRAND").andExpect(jsonPath("$.content[0].awaiting").value(true))
                .andExpect(jsonPath("$.content[0].awaitingRequest.messageId").value(requestId))
                .andExpect(jsonPath("$.content[0].awaitingRequest.label").value("계약 문의"))
                .andExpect(jsonPath("$.content[0].awaitingRequest.targetName").value(contract.getTitle()));

        adminSend(brandChannel, adminToken, "확인하고 있어요.").andExpect(status().isCreated());
        channels("BRAND").andExpect(jsonPath("$.content[0].awaiting").value(true));

        String key = UUID.randomUUID().toString();
        JsonNode answer = tree(reply(adminToken, key, requestId, "취소 절차를 안내드립니다.").andExpect(status().isCreated()));
        assertThat(answer.at("/replyTo/label").asText()).isEqualTo("계약 문의");
        channels("BRAND").andExpect(jsonPath("$.content[0].awaiting").value(false));
        assertThat(notifications("운영팀이 답변했어요", "계약 문의")).isEqualTo(1);

        // 같은 키의 재전송은 자기 답변을 그대로 받는다.
        reply(adminToken, key, requestId, "취소 절차를 안내드립니다.").andExpect(status().isOk());
        long before = messages.count();
        reply(otherAdminToken, UUID.randomUUID().toString(), requestId, "제가 답할게요.").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MESSAGE_REQUEST_ALREADY_ANSWERED"))
                .andExpect(jsonPath("$.answer.content").value("취소 절차를 안내드립니다."));
        assertThat(messages.count()).isEqualTo(before);

        JsonNode done = messageOf(brandChannel, requestId).at("/request");
        assertThat(done.at("/targetNumber").asText()).isEqualTo(contract.getContractNumber());
        assertThat(done.at("/completion/type").asText()).isEqualTo("REPLIED");
        assertThat(done.at("/completion/operatorName").asText()).isEqualTo(OPERATOR_NAME);
    }

    @Test
    @DisplayName("요청 대상은 이름에 맞는 종류이고 내 것이어야 한다 — 남의 계약 · 다른 종류 · 서버 전용 이름 · 요청이 아닌 글에 답변은 400")
    void targetIsValidated() throws Exception {
        Contract contract = seed(ContractStatus.SIGNING);
        BrandFixture.Brand other = brandWithChannel("other@showroomz.test", "남의브랜드");
        Product otherProduct = createProduct(other, "남의 상품", 10_000);

        send(brandChannel, brandToken, fields("PRODUCT_RELIST", "PRODUCT", otherProduct.getProductId(), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MESSAGE_REQUEST_TARGET_INVALID"));
        send(brandChannel, brandToken, fields("PRODUCT_RELIST", "CONTRACT", contract.getId(), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MESSAGE_REQUEST_TARGET_INVALID"));
        send(brandChannel, brandToken, fields("SIGN_RESEND", "CONTRACT", contract.getId(), null)).andExpect(status().isBadRequest());
        send(brandChannel, brandToken, fields("CONTRACT_INQUIRY", "CONTRACT", null, null)).andExpect(status().isBadRequest());
        // 두 사람 스레드에는 요청이 없다.
        send(thread, brandToken, fields("CONTRACT_INQUIRY", "CONTRACT", contract.getId(), null)).andExpect(status().isBadRequest());
        // 대상 없는 요청은 된다.
        send(brandChannel, brandToken, fields("PHONE_CHANGE", null, null, null)).andExpect(status().isCreated());

        sellerSend(brandChannel, "보통 글입니다.").andExpect(status().isCreated());
        reply(adminToken, UUID.randomUUID().toString(), latestId(brandChannel), "답변").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MESSAGE_REPLY_TARGET_INVALID"));
    }

    @Test
    @DisplayName("두 사람 스레드의 글은 「답할 것」이 아니다")
    void pairThreadIsNeverAwaiting() throws Exception {
        sellerSend(thread, "촬영 일정 공유드려요.").andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT awaiting_since FROM message_thread WHERE thread_id = ?", LocalDateTime.class,
                thread.getId())).isNull();
    }

    // ------------------------------------------------------------------ 확인 완료

    @Test
    @DisplayName("[확인 완료]는 본 글까지만 뺀다 — 그 뒤에 온 글은 남고, [확인 취소]로 요청이 다시 열린다")
    void confirmAndCancel() throws Exception {
        long requestId = request(brandChannel, "ERROR_REPORT", null, null);
        sellerSend(brandChannel, "추가로 남깁니다.").andExpect(status().isCreated());

        confirm("/confirm", Map.of("lastMessageId", requestId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.awaiting").value(true));
        assertThat(messageOf(brandChannel, requestId).at("/request/completion/type").asText()).isEqualTo("CONFIRMED");

        confirm("/confirm", Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.awaiting").value(false))
                .andExpect(jsonPath("$.confirmedByName").value(OPERATOR_NAME));
        channels("BRAND").andExpect(jsonPath("$.content[0].awaiting").value(false));

        confirm("/confirm/cancel", null).andExpect(status().isOk()).andExpect(jsonPath("$.awaiting").value(true));

        confirm("/confirm", Map.of()).andExpect(status().isOk());
        sellerSend(brandChannel, "새 글입니다.").andExpect(status().isCreated());
        channels("BRAND").andExpect(jsonPath("$.content[0].awaiting").value(true));
        confirm("/confirm/cancel", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("THREAD_CONFIRM_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ 관리 화면에서 처리

    @Test
    @DisplayName("계약을 취소하면 그 계약의 문의와 「서명 안내 다시 받기」가 양쪽 채널에서 함께 끝난다 — 다른 계약의 요청은 남는다")
    void contractCancelCompletesRequests() throws Exception {
        Contract contract = seed(ContractStatus.SIGNING);
        Contract another = seed(ContractStatus.SIGNING);
        long inquiry = request(brandChannel, "CONTRACT_INQUIRY", "CONTRACT", contract.getId());
        requestResendByCreator(contract).andExpect(status().isOk());
        assertThat(awaiting(creatorChannel)).isTrue();

        cancel(contract, true, ContractCloseReasonCode.SCHEDULE_CHANGE, null).andExpect(status().isOk());

        JsonNode completion = messageOf(brandChannel, inquiry).at("/request/completion");
        assertThat(completion.at("/type").asText()).isEqualTo("HANDLED");
        assertThat(completion.at("/resultLabel").asText()).isEqualTo("계약을 취소함");
        assertThat(awaiting(brandChannel)).isFalse();
        assertThat(awaiting(creatorChannel)).isFalse();

        request(brandChannel, "CONTRACT_INQUIRY", "CONTRACT", another.getId());
        assertThat(awaiting(brandChannel)).isTrue();
    }

    @Test
    @DisplayName("양쪽 서명이 끝나면 「서명 안내 다시 받기」는 닫히고 계약 문의는 답할 때까지 남는다")
    void signingEndClosesOnlyResend() throws Exception {
        Contract contract = seed(ContractStatus.SIGNING);
        requestResendByCreator(contract).andExpect(status().isOk());
        long inquiry = request(brandChannel, "CONTRACT_INQUIRY", "CONTRACT", contract.getId());

        inTransaction(() -> {
            channelRequests.signingEnded(contract.getId(), "양측 서명이 끝남", admin.getId(), LocalDateTime.now());
            return null;
        });

        assertThat(awaiting(creatorChannel)).isFalse();
        assertThat(awaiting(brandChannel)).isTrue();
        assertThat(messageOf(brandChannel, inquiry).at("/request/completion").isNull()).isTrue();
    }

    @Test
    @DisplayName("상품을 중지하면 중지 요청이, 다시 진열하면 다시 진열 요청이 끝나고 「상품을 다시 진열했어요」 카드가 붙는다")
    void productHandling() throws Exception {
        long stop = request(brandChannel, "PRODUCT_STOP_SALE", "PRODUCT", cream.getProductId());
        display(cream, Map.of("displayStatus", "HIDDEN", "hideReasonType", "BRAND_REQUEST")).andExpect(status().isOk());
        assertThat(messageOf(brandChannel, stop).at("/request/completion/resultLabel").asText()).isEqualTo("상품 판매를 중지함");
        assertThat(awaiting(brandChannel)).isFalse();

        long relist = request(brandChannel, "PRODUCT_RELIST", "PRODUCT", cream.getProductId());
        display(cream, Map.of("displayStatus", "DISPLAY")).andExpect(status().isOk());
        assertThat(messageOf(brandChannel, relist).at("/request/completion/resultLabel").asText()).isEqualTo("상품을 다시 진열함");

        JsonNode card = messageOf(brandChannel, latestId(brandChannel)).at("/card");
        assertThat(card.at("/cardType").asText()).isEqualTo("PRODUCT_RELISTED");
        assertThat(card.at("/detail/product/productId").asLong()).isEqualTo(cream.getProductId());
        assertThat(card.at("/detail/product/name").asText()).isEqualTo(cream.getName());
        assertThat(card.at("/detail").has("notifiedBothParties")).isFalse();
        assertThat(card.at("/detail/processedByName").asText()).isEqualTo(OPERATOR_NAME);

        // 이미 진열 중이면 카드도 다시 붙지 않는다.
        long before = messages.count();
        display(cream, Map.of("displayStatus", "DISPLAY")).andExpect(status().isOk());
        assertThat(messages.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("이용 정지를 해제하면 이의 신청이 끝난다 · 공구 중단 의견은 그 공구를 처리하면 끝난다")
    void sanctionAndSuspension() throws Exception {
        inTransaction(() -> brandSanctionService.suspend(brand.marketId(), BrandSuspensionReason.REPEATED_SHIPPING_DELAY, null, null,
                admin.getId(), OPERATOR_NAME, LocalDateTime.now()));
        long appeal = request(brandChannel, "SANCTION_APPEAL", null, null);
        inTransaction(() -> brandSanctionService.release(brand.marketId(), SanctionReleaseReason.RESOLVED, null, admin.getId(),
                OPERATOR_NAME, LocalDateTime.now()));
        assertThat(messageOf(brandChannel, appeal).at("/request/completion/resultLabel").asText()).isEqualTo("이용 정지를 해제함");
        assertThat(awaiting(brandChannel)).isFalse();

        long opinion = request(brandChannel, "GROUP_BUY_SUSPENSION_OPINION", null, null);
        jdbc.update("UPDATE message SET target_type = 'GROUP_BUY', target_id = 77 WHERE message_id = ?", opinion);
        inTransaction(() -> {
            channelRequests.handled(MessageTargetType.GROUP_BUY, 78L, Set.of(MessageRequestType.GROUP_BUY_SUSPENSION_OPINION), "다른 공구",
                    admin.getId(), LocalDateTime.now());
            return null;
        });
        assertThat(awaiting(brandChannel)).isTrue();
        inTransaction(() -> {
            channelRequests.handled(MessageTargetType.GROUP_BUY, 77L, Set.of(MessageRequestType.GROUP_BUY_SUSPENSION_OPINION),
                    "공구를 중단함", admin.getId(), LocalDateTime.now());
            return null;
        });
        assertThat(awaiting(brandChannel)).isFalse();
    }

    // ------------------------------------------------------------------ 도구

    private long request(MessageThread channel, String type, String targetType, Long targetId) throws Exception {
        return tree(send(channel, brandToken, fields(type, targetType, targetId, null)).andExpect(status().isCreated()))
                .get("messageId").asLong();
    }

    private static Map<String, Object> fields(String type, String targetType, Long targetId, Long replyTo) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("clientMessageId", UUID.randomUUID().toString());
        fields.put("content", "요청드립니다.");
        fields.put("requestType", type);
        fields.put("targetType", targetType);
        fields.put("targetId", targetId);
        fields.put("replyToMessageId", replyTo);
        return fields;
    }

    private ResultActions send(MessageThread channel, String token, Map<String, Object> fields) throws Exception {
        return mockMvc.perform(post("/v1/seller/threads/" + channel.getId() + "/messages").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(fields)));
    }

    private ResultActions reply(String token, String key, long requestId, String content) throws Exception {
        return mockMvc.perform(post(ADMIN_THREADS + brandChannel.getId() + "/messages").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("clientMessageId", key, "content", content, "replyToMessageId", requestId))));
    }

    private ResultActions confirm(String path, Map<String, Object> fields) throws Exception {
        var request = post(ADMIN_THREADS + brandChannel.getId() + path).header(HttpHeaders.AUTHORIZATION, adminToken);
        return mockMvc.perform(fields == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(toJson(fields)));
    }

    private ResultActions display(Product product, Map<String, Object> fields) throws Exception {
        return mockMvc.perform(patch("/v1/admin/products/" + product.getProductId() + "/display-status")
                .header(HttpHeaders.AUTHORIZATION, adminToken).contentType(MediaType.APPLICATION_JSON).content(toJson(fields)));
    }

    private JsonNode messageOf(MessageThread channel, long messageId) throws Exception {
        for (JsonNode m : tree(adminMessages(channel).andExpect(status().isOk())).get("content")) {
            if (m.get("messageId").asLong() == messageId) {
                return m;
            }
        }
        throw new AssertionError("no message " + messageId);
    }

    private boolean awaiting(MessageThread channel) {
        return jdbc.queryForObject("SELECT awaiting_since FROM message_thread WHERE thread_id = ?", LocalDateTime.class,
                channel.getId()) != null;
    }

    private long latestId(MessageThread channel) {
        return jdbc.queryForObject("SELECT MAX(message_id) FROM message WHERE thread_id = ?", Long.class, channel.getId());
    }

    private long notifications(String title, String body) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE title = ? AND body = ?", Long.class, title, body);
    }

    private JsonNode tree(ResultActions result) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body(result));
    }
}
