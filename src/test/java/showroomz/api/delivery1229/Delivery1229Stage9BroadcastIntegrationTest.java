package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import showroomz.api.admin.broadcast.service.AdminBroadcastAttachmentService;
import showroomz.api.admin.broadcast.service.AdminBroadcastSender;
import showroomz.api.admin.thread.AdminThreadTestSupport;
import showroomz.api.common.attachment.service.MessageThreadRetentionPurgeService;
import showroomz.domain.message.entity.MessageThread;
import showroomz.support.BrandFixture;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 9단계 C — 전체 메시지(AJ-52 · AK-48 ②) · 자주 쓰는 답변(AJ-53). */
@DisplayName("[통합] 68 9단계 — 전체 메시지 · 자주 쓰는 답변")
class Delivery1229Stage9BroadcastIntegrationTest extends AdminThreadTestSupport {

    private static final String BROADCASTS = "/v1/admin/broadcasts";
    private static final String TITLE = "추석 연휴 정산 지급일 안내";
    private static final String CONTENT = "9월 24일(목)부터 26일(토)까지는 추석 연휴예요.\n이 기간에는 정산 지급이 쉬어요.";

    @Autowired private AdminBroadcastSender sender;
    @Autowired private AdminBroadcastAttachmentService broadcastAttachments;
    @Autowired private MessageThreadRetentionPurgeService purgeService;

    @Test
    @DisplayName("채널마다 공지 카드와 알림이 한 번씩 간다 — 순서 · 미리보기 · 답할 것은 그대로 · 상대가 읽으면 읽음으로 옮겨진다 · 같은 키는 한 번만")
    void sendOnce() throws Exception {
        sellerSend(brandChannel, "언제 지급되나요?").andExpect(status().isCreated());
        Map<String, Object> before = thread(brandChannel);

        String key = UUID.randomUUID().toString();
        JsonNode sent = tree(send(key, List.of(brandChannel.getId(), creatorChannel.getId()), null).andExpect(status().isCreated()));
        long id = sent.get("broadcastId").asLong();
        assertThat(sent.get("brandCount").asLong()).isEqualTo(1);
        assertThat(sent.get("influencerCount").asLong()).isEqualTo(1);
        assertThat(sent.get("unreadCount").asLong()).isEqualTo(2);
        awaitSent(id);
        send(key, List.of(brandChannel.getId()), null).andExpect(status().isOk()).andExpect(jsonPath("$.broadcastId").value(id));
        sender.send(id);

        assertThat(thread(brandChannel)).isEqualTo(before);
        assertThat(cards(brandChannel)).isEqualTo(1);
        assertThat(cards(creatorChannel)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE type = 'OPERATOR_BROADCAST' AND title = ? AND body = '운영팀 공지'",
                Long.class, TITLE)).isEqualTo(2);

        JsonNode seen = cardOf(tree(sellerMessages(brandChannel).andExpect(status().isOk())));
        assertThat(seen.at("/card/title").asText()).isEqualTo(TITLE);
        assertThat(seen.at("/card/detail/broadcast/content").asText()).isEqualTo(CONTENT);
        assertThat(seen.toString()).doesNotContain(OPERATOR_NAME);
        assertThat(cardOf(tree(creatorMessages(creatorChannel).andExpect(status().isOk()))).at("/card/detail/broadcast/content").asText())
                .isEqualTo(CONTENT);
        JsonNode admin = cardOf(tree(adminMessages(brandChannel).andExpect(status().isOk())));
        assertThat(admin.at("/card/detail/processedByName").asText()).isEqualTo(OPERATOR_NAME);
        assertThat(admin.at("/card/detail/broadcast/broadcastId").asLong()).isEqualTo(id);

        call(HttpMethod.POST, "/v1/seller/threads/" + brandChannel.getId() + "/read", null, brandToken).andExpect(status().is2xxSuccessful());
        JsonNode detail = tree(call(HttpMethod.GET, BROADCASTS + "/" + id, null, adminToken).andExpect(status().isOk()));
        assertThat(detail.at("/summary/readCount").asLong()).isEqualTo(1);
        assertThat(detail.at("/read")).hasSize(1);
        assertThat(detail.at("/read/0/threadId").asLong()).isEqualTo(brandChannel.getId());
        assertThat(detail.at("/read/0/tab").asText()).isEqualTo("BRAND");
        assertThat(detail.at("/unread")).hasSize(1);
        assertThat(detail.at("/unread/0/threadId").asLong()).isEqualTo(creatorChannel.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_privacy_access_log WHERE target_type = 'BROADCAST'", Long.class)).isEqualTo(1);
        call(HttpMethod.GET, BROADCASTS, null, adminToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value(TITLE)).andExpect(jsonPath("$.content[0].unreadCount").value(1));
    }

    @Test
    @DisplayName("받는 사람 — 정지 회원은 있고 탈퇴 회원은 없다 · 탈퇴한 곳만 고르면 400 · 보내는 사이에 탈퇴하면 받은 곳에서 빠진다")
    void recipients() throws Exception {
        BrandFixture.Brand suspended = brandWithChannel("suspended@showroomz.test", "정지브랜드");
        BrandFixture.Brand gone = brandWithChannel("gone@showroomz.test", "탈퇴브랜드");
        setMarketStatus(suspended, "SUSPENDED");
        setMarketStatus(gone, "WITHDRAWN");

        JsonNode candidates = tree(call(HttpMethod.GET, BROADCASTS + "/recipients", null, adminToken).andExpect(status().isOk()));
        assertThat(candidates.get("brands").findValuesAsText("name")).contains("정지브랜드").doesNotContain("탈퇴브랜드").isSorted();
        assertThat(candidates.get("influencers").findValuesAsText("threadId")).contains(String.valueOf(creatorChannel.getId()));

        Long goneChannel = channelOf(gone.market()).getId();
        send(UUID.randomUUID().toString(), List.of(goneChannel), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BROADCAST_RECIPIENT_REQUIRED"));
        // 두 사람의 스레드에는 보낼 수 없다.
        send(UUID.randomUUID().toString(), List.of(thread.getId()), null).andExpect(status().isBadRequest());

        JsonNode sent = tree(send(UUID.randomUUID().toString(), List.of(goneChannel, channelOf(suspended.market()).getId()), null)
                .andExpect(status().isCreated()));
        assertThat(sent.get("brandCount").asLong()).isEqualTo(1);
        long id = sent.get("broadcastId").asLong();
        awaitSent(id);

        // 서버가 보내다 멈춘 상태 — 배치가 잇는다.
        jdbc.update("INSERT INTO operator_broadcast_recipient (broadcast_id, thread_id, party, attempts) VALUES (?, ?, 'SELLER', 0)", id, goneChannel);
        jdbc.update("INSERT INTO operator_broadcast_recipient (broadcast_id, thread_id, party, attempts) VALUES (?, ?, 'SELLER', 0)", id, brandChannel.getId());
        sender.resume(LocalDateTime.now().plusMinutes(5));
        assertThat(cards(brandChannel)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operator_broadcast_recipient WHERE broadcast_id = ?", Long.class, id)).isEqualTo(2);
    }

    @Test
    @DisplayName("첨부는 채널마다 내려받을 수 있고 객체는 하나다 — 한 채널을 파기해도 지우지 않는다 · 보내지 않은 첨부는 7일 뒤 정리")
    void attachments() throws Exception {
        long fileId = uploaded();
        long id = tree(send(UUID.randomUUID().toString(), List.of(brandChannel.getId(), creatorChannel.getId()), List.of(fileId))
                .andExpect(status().isCreated())).get("broadcastId").asLong();
        awaitSent(id);
        send(UUID.randomUUID().toString(), List.of(brandChannel.getId()), List.of(fileId)).andExpect(status().isConflict());

        long channelFile = cardOf(tree(sellerMessages(brandChannel).andExpect(status().isOk()))).at("/attachments/0/attachmentId").asLong();
        downloadUrls("seller", brandToken, List.of(channelFile)).andExpect(status().isOk());
        call(HttpMethod.POST, BROADCASTS + "/attachments/download", Map.of("attachmentIds", List.of(fileId)), otherAdminToken)
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].originalName").value("예시.pdf"));

        assertThat(purgeService.purge(brandChannel.getId(), LocalDateTime.now())).isTrue();
        verify(s3Client, never()).deleteObject(any(software.amazon.awssdk.services.s3.model.DeleteObjectRequest.class));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_attachment WHERE thread_id = ?", Long.class, creatorChannel.getId())).isEqualTo(1);

        uploaded();
        assertThat(broadcastAttachments.purgeUnsent(LocalDateTime.now().plusDays(6), 10)).isZero();
        assertThat(broadcastAttachments.purgeUnsent(LocalDateTime.now().plusDays(8), 10)).isEqualTo(1);
    }

    @Test
    @DisplayName("전체 메시지만 받은 채널은 목록에 나오지 않는다 · 제목 101자 · 빈 내용은 400")
    void listAndValidation() throws Exception {
        BrandFixture.Brand silent = brandWithChannel("silent@showroomz.test", "조용한브랜드");
        long id = tree(send(UUID.randomUUID().toString(), List.of(channelOf(silent.market()).getId()), null).andExpect(status().isCreated()))
                .get("broadcastId").asLong();
        awaitSent(id);
        assertThat(tree(channels("BRAND").andExpect(status().isOk())).get("content").findValuesAsText("name")).doesNotContain("조용한브랜드");
        channels("BRAND", "keyword", "조용한").andExpect(jsonPath("$.content[0].name").value("조용한브랜드"));

        call(HttpMethod.POST, BROADCASTS, body(UUID.randomUUID().toString(), "가".repeat(101), CONTENT, List.of(brandChannel.getId()), null), adminToken)
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, BROADCASTS, body(UUID.randomUUID().toString(), TITLE, " ", List.of(brandChannel.getId()), null), adminToken)
                .andExpect(status().isBadRequest());
        call(HttpMethod.GET, BROADCASTS + "/recipients", null, brandToken).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("자주 쓰는 답변 — 이름순 · 고친 운영자가 남는다 · 다른 운영자도 고치고 지운다")
    void quickReplies() throws Exception {
        String url = "/v1/admin/quick-replies";
        call(HttpMethod.POST, url, Map.of("name", "정산 계좌 바꾸기", "content", "기본정보 관리에서 요청해 주세요."), adminToken).andExpect(status().isCreated());
        long id = tree(call(HttpMethod.POST, url, Map.of("name", "계약 검토 기간", "content", "3영업일 안에 확인해요."), adminToken)
                .andExpect(status().isCreated())).get("quickReplyId").asLong();
        call(HttpMethod.GET, url, null, otherAdminToken).andExpect(jsonPath("$[0].name").value("계약 검토 기간"))
                .andExpect(jsonPath("$[0].updatedByName").value(OPERATOR_NAME)).andExpect(jsonPath("$.length()").value(2));

        call(HttpMethod.PUT, url + "/" + id, Map.of("name", "계약 검토 기간", "content", "결과는 알림으로 알려 드려요."), otherAdminToken)
                .andExpect(status().isOk()).andExpect(jsonPath("$.updatedByName").value(OTHER_OPERATOR_NAME));
        call(HttpMethod.POST, url, Map.of("name", "긴 글", "content", "가".repeat(1001)), adminToken).andExpect(status().isBadRequest());
        call(HttpMethod.DELETE, url + "/" + id, null, otherAdminToken).andExpect(status().isNoContent());
        call(HttpMethod.DELETE, url + "/" + id, null, adminToken).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("QUICK_REPLY_NOT_FOUND"));
    }

    // ------------------------------------------------------------------

    private long uploaded() throws Exception {
        long id = tree(call(HttpMethod.POST, BROADCASTS + "/attachments/presign",
                Map.of("fileName", "예시.pdf", "contentType", "application/pdf", "sizeBytes", 1_200_000), adminToken)
                .andExpect(status().isCreated())).get("attachmentId").asLong();
        call(HttpMethod.PATCH, BROADCASTS + "/attachments/" + id + "/complete", null, adminToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UPLOADED"));
        return id;
    }

    private ResultActions send(String key, List<Long> threadIds, List<Long> attachmentIds) throws Exception {
        return call(HttpMethod.POST, BROADCASTS, body(key, TITLE, CONTENT, threadIds, attachmentIds), adminToken);
    }

    private static Map<String, Object> body(String key, String title, String content, List<Long> threadIds, List<Long> attachmentIds) {
        Map<String, Object> body = new HashMap<>(Map.of("clientKey", key, "title", title, "content", content, "threadIds", threadIds));
        body.put("attachmentIds", attachmentIds);
        return body;
    }

    /** 보내기는 다른 스레드에서 돈다 — 모두 나갈 때까지 기다린다. */
    private void awaitSent(long id) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (jdbc.queryForObject("SELECT COUNT(*) FROM operator_broadcast_recipient WHERE broadcast_id = ? AND message_id IS NULL",
                    Long.class, id) == 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("전체 메시지가 나가지 않았다 " + id);
    }

    private Map<String, Object> thread(MessageThread channel) {
        return jdbc.queryForMap("SELECT last_message_at, last_message_preview, last_message_sender_type, awaiting_since FROM message_thread "
                + "WHERE thread_id = ?", channel.getId());
    }

    private long cards(MessageThread channel) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM message WHERE thread_id = ? AND card_type = 'OPERATOR_BROADCAST'", Long.class, channel.getId());
    }

    private static JsonNode cardOf(JsonNode messages) {
        for (JsonNode m : messages.get("content")) {
            if ("OPERATOR_BROADCAST".equals(m.at("/card/cardType").asText())) {
                return m;
            }
        }
        throw new AssertionError("no broadcast card " + messages);
    }

    private JsonNode tree(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(HttpMethod method, String url, Object body, String token) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, url).header(HttpHeaders.AUTHORIZATION, token);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(toJson(body));
        }
        return mockMvc.perform(builder);
    }
}
