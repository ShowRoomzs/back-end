package showroomz.api.scenario;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.admin.thread.AdminThreadTestSupport;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.message.service.ThreadEventPublisher;
import showroomz.domain.message.type.ThreadEventCode;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 개발전달 1220 4단계 — 연결 상대 활동 이력(Y-5) · 대화방 자동 안내의 쪽별 할 일 · 해지 요청 반려(Y-8).
 */
@DisplayName("[통합] 1220 4단계 — 활동 이력 · 대화방 자동 안내 · 해지 요청 반려")
class Delivery1220ThreadIntegrationTest extends AdminThreadTestSupport {

    @Autowired private ThreadEventPublisher events;

    private Long pairThreadId;

    @BeforeEach
    void findPairThread() {
        pairThreadId = jdbc.queryForObject("SELECT t.thread_id FROM message_thread t JOIN connection c ON c.connection_id = t.connection_id "
                + "WHERE c.type = 'PAIR' AND c.market_id = ? AND c.creator_id = ? AND t.thread_kind = 'CONNECTION'", Long.class,
                brand.marketId(), creator.getId());
    }

    // ------------------------------------------------------------------ Y-5 활동 이력

    @Test
    @DisplayName("이력이 없으면 3줄 모두 0건 — 스튜디오에는 브랜드 입점 시각이 붙고 파트너센터에는 없다")
    void emptyHistory() throws Exception {
        sellerHistory(pairThreadId).andExpect(status().isOk())
                .andExpect(jsonPath("$.settlementAdjustment.count").value(0))
                .andExpect(jsonPath("$.settlementAdjustment.latestResultLabel").doesNotExist())
                .andExpect(jsonPath("$.operatorMediation.count").value(0))
                .andExpect(jsonPath("$.groupBuySuspension.count").value(0))
                .andExpect(jsonPath("$.joinedAt").doesNotExist());
        creatorHistory(pairThreadId).andExpect(status().isOk()).andExpect(jsonPath("$.joinedAt").isNotEmpty());
    }

    @Test
    @DisplayName("상대 계정 전체를 센다 — 다른 브랜드와의 조정도 포함 · 결과는 가장 최근 건 · 금액은 없다")
    void countsWholeAccount() throws Exception {
        adjustment(1, brand.marketId(), "AGREED", now.minusDays(30));
        adjustment(2, brand.marketId() + 1000, "EXPIRED", now.minusDays(5)); // 다른 브랜드와 있었던 조정

        String body = sellerHistory(pairThreadId)
                .andExpect(jsonPath("$.settlementAdjustment.count").value(2))
                .andExpect(jsonPath("$.settlementAdjustment.latestResultLabel").value("기한 만료"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContainIgnoringCase("amount");
        // 브랜드 쪽에서 세면 이 브랜드의 1건만이다
        creatorHistory(pairThreadId).andExpect(jsonPath("$.settlementAdjustment.count").value(1))
                .andExpect(jsonPath("$.settlementAdjustment.latestResultLabel").value("합의 완료"));
    }

    @Test
    @DisplayName("운영팀 채널은 404 · 남의 스레드 403 · 연결이 끊기면 403")
    void historyAccess() throws Exception {
        sellerHistory(brandChannel.getId()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        sellerHistory(creatorChannel.getId()).andExpect(status().isForbidden());

        jdbc.update("UPDATE connection SET status = 'DISCONNECTED' WHERE market_id = ? AND creator_id = ? AND type = 'PAIR'",
                brand.marketId(), creator.getId());
        creatorHistory(pairThreadId).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ 자동 안내

    @Test
    @DisplayName("할 일이 걸린 쪽만 안 읽음 · 브랜드에게는 브랜드 문구 · 같은 일은 한 번만 남는다")
    void eventCountsOnlyForActor() throws Exception {
        long sellerBefore = unread(sellerSummary());
        long creatorBefore = unread(creatorSummary());

        for (int i = 0; i < 2; i++) {
            transactionTemplate.executeWithoutResult(tx -> events.publishPair(brand.marketId(), creator.getId(),
                    ThreadEventCode.CONTRACT_ARRIVED, 1L, "CT-1", "contract-1", "가을 토너 공구"));
        }

        assertThat(unread(creatorSummary())).isEqualTo(creatorBefore + 1);
        assertThat(unread(sellerSummary())).isEqualTo(sellerBefore);
        JsonNode messages = json(mockMvc.perform(get("/v1/creator/threads/" + pairThreadId + "/messages")
                .header(HttpHeaders.AUTHORIZATION, creatorToken)).andExpect(status().isOk())).get("content");
        assertThat(messages.get(0).toString()).contains("가을 토너 공구 계약서가 도착했어요");
        long same = 0;
        for (JsonNode message : messages) {
            same += message.toString().contains("계약서가 도착했어요") ? 1 : 0;
        }
        assertThat(same).isEqualTo(1);
    }

    @Test
    @DisplayName("자동 안내 카드 — 대상 이름은 문장 앞부분과 같다 · 정산 조정이 아니면 이슈 대화방 없음(12-26 요청 4-10)")
    void eventCarriesTargetName() throws Exception {
        Contract c = seed(ContractStatus.CONCLUSION_PENDING, s -> s.createdAt(now.minusDays(2)));
        transactionTemplate.executeWithoutResult(tx -> events.publishPair(brand.marketId(), creator.getId(),
                ThreadEventCode.CONTRACT_ARRIVED, c.getId(), c.getContractNumber(), "contract-target", c.getTitle()));

        JsonNode card = json(mockMvc.perform(get("/v1/creator/threads/" + pairThreadId + "/messages")
                .header(HttpHeaders.AUTHORIZATION, creatorToken)).andExpect(status().isOk())).at("/content/0/card");
        JsonNode event = card.findValue("targetName");
        assertThat(event).as(card.toString()).isNotNull();
        assertThat(card.toString()).contains(event.asText() + " 계약서가 도착했어요");
        assertThat(card.findValue("issueThreadId").isNull()).isTrue();
    }

    // ------------------------------------------------------------------ Y-8 해지 요청 반려

    @Test
    @DisplayName("해지 요청 반려 — 요청만 닫고 계약은 그대로 · 브랜드에게 사유 · 처리된 요청은 409 · 다시 요청할 수 있다")
    void rejectTermination() throws Exception {
        Contract c = seed(ContractStatus.CONCLUSION_PENDING, s -> s.createdAt(now.minusDays(2)));
        requestTermination(c).andExpect(status().isOk());
        // 동의 카드에는 체결일과 공구 상태가 실린다(Z-6)
        adminMessages(creatorChannel)
                .andExpect(jsonPath("$.content[0].card.detail.notice.kind").value("TERMINATE"))
                .andExpect(jsonPath("$.content[0].card.detail.notice.reasonCode").value("QUALITY_ISSUE"));
        Long requestId = json(detail(c)).at("/terminationRequest/requestId").asLong();
        Map<String, Object> body = Map.of("requestId", requestId, "note", "상대가 동의하지 않아 계약을 유지합니다.");

        adminPost(BASE + "/" + c.getId() + "/termination-request/reject", Map.of("requestId", requestId))
                .andExpect(status().isBadRequest());
        adminPost(BASE + "/" + c.getId() + "/termination-request/reject", body).andExpect(status().isOk());

        assertThat(reload(c).getStatus()).isEqualTo(ContractStatus.CONCLUSION_PENDING);
        summary().andExpect(jsonPath("$.queues.TERMINATION").value(0));
        mockMvc.perform(get(SELLER_CONTRACTS + "/" + c.getId()).header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(jsonPath("$.terminationRequest.status").value("REJECTED"))
                .andExpect(content(containsString("상대가 동의하지 않아")));
        adminPost(BASE + "/" + c.getId() + "/termination-request/reject", body).andExpect(status().isConflict());
        requestTermination(c).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------

    private static org.springframework.test.web.servlet.ResultMatcher content(org.hamcrest.Matcher<String> matcher) {
        return org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(matcher);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private ResultActions adminPost(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions requestTermination(Contract c) throws Exception {
        return mockMvc.perform(post(SELLER_CONTRACTS + "/" + c.getId() + "/termination-request")
                .header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("reasonCode", "QUALITY_ISSUE", "memo", "원료 수급이 늦어집니다."))));
    }

    private void adjustment(long seq, long marketId, String status, LocalDateTime openedAt) {
        jdbc.update("INSERT INTO settlement_adjustment (settlement_id, settlement_number, group_buy_id, market_id, creator_id, "
                        + "thread_id, requester_type, status, original_reward_amount, max_reward_amount, opened_at, deadline_at, "
                        + "notice_due_at, created_at, modified_at) VALUES (?, ?, ?, ?, ?, ?, 'CREATOR', ?, 100000, 200000, ?, ?, ?, ?, ?)",
                seq, "ST-" + seq, seq, marketId, creator.getId(), 900_000 + seq, status, openedAt, openedAt.plusDays(7),
                openedAt.plusDays(4), openedAt, openedAt);
    }

    private long unread(ResultActions summary) throws Exception {
        return json(summary.andExpect(status().isOk())).get("unreadCount").asLong();
    }

    private ResultActions sellerHistory(Long threadId) throws Exception {
        return mockMvc.perform(get("/v1/seller/connections/threads/" + threadId + "/activity-history")
                .header(HttpHeaders.AUTHORIZATION, brandToken));
    }

    private ResultActions creatorHistory(Long threadId) throws Exception {
        return mockMvc.perform(get("/v1/creator/connections/threads/" + threadId + "/activity-history")
                .header(HttpHeaders.AUTHORIZATION, creatorToken));
    }
}
