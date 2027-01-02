package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import showroomz.api.admin.thread.AdminThreadTestSupport;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.message.entity.MessageThread;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 9단계 E — 브랜드 · 인플루언서 스레드 찾기와 열람 기록(AJ-48 · AJ-56). */
@DisplayName("[통합] 68 9단계 — 스레드 찾기 · 열람 사유")
class Delivery1229Stage9ThreadViewIntegrationTest extends AdminThreadTestSupport {

    private static final String PAIRS = "/v1/admin/pair-threads";

    @Test
    @DisplayName("처음에는 최근에 본 스레드만 — 조건이 없으면 전체 목록을 주지 않는다. 쇼룸명 · 공구 이름 · 계약번호 · 회원으로 찾는다. 작성 중인 계약으로는 못 찾는다")
    void search() throws Exception {
        Creator minji = createCreator("민지의 쇼룸", "minji");
        MessageThread other = pairOf(minji);
        Contract review = seed(ContractStatus.REVIEW_PENDING, s -> s.title("여름 쿨링 미스트 공구"));
        seed(ContractStatus.DRAFT, s -> s.title("비밀 초안 공구").counterparty(minji));

        assertThat(ids(find())).isEmpty();
        assertThat(ids(find("keyword", "민지"))).containsExactly(other.getId());
        JsonNode byTitle = tree(find("keyword", "쿨링 미스트"));
        assertThat(byTitle.get("content")).hasSize(1);
        assertThat(byTitle.at("/content/0/threadId").asLong()).isEqualTo(thread.getId());
        assertThat(byTitle.at("/content/0/groupBuyTitles/0").asText()).isEqualTo("여름 쿨링 미스트 공구");
        assertThat(ids(find("keyword", review.getContractNumber()))).containsExactly(thread.getId());
        assertThat(ids(find("keyword", "비밀 초안"))).isEmpty();
        assertThat(ids(find("marketId", brand.marketId().toString()))).containsExactlyInAnyOrder(thread.getId(), other.getId());
        assertThat(ids(find("marketId", brand.marketId().toString(), "creatorId", minji.getId().toString()))).containsExactly(other.getId());

        open(other, "TERMINATION_CHECK").andExpect(status().isCreated());
        open(thread, "FIXED_FEE_CHECK").andExpect(status().isCreated());
        find().andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].threadId").value(thread.getId()))
                .andExpect(jsonPath("$.content[0].lastView.operatorName").value(OPERATOR_NAME))
                .andExpect(jsonPath("$.content[0].lastView.reasonLabel").value("원고료(고정 지급) 확인"));
        mockMvc.perform(get(PAIRS).header(HttpHeaders.AUTHORIZATION, brandToken)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("사유를 고른 운영자에게만 열리고 [스레드 닫기]로 닫힌다. 기록은 IP 와 함께 남는다")
    void openAndClose() throws Exception {
        sellerSend(thread, "샘플은 11일까지 도착하게 보낼게요.").andExpect(status().isCreated());
        seed(ContractStatus.SIGNING, s -> s.title("선쿠션 리필 공구"));
        info(thread).andExpect(status().isOk()).andExpect(jsonPath("$.pair.groupBuys[0].stageLabel").value("서명 대기"))
                .andExpect(jsonPath("$.pair.brandChannelThreadId").value(brandChannel.getId()))
                .andExpect(jsonPath("$.pair.threadViews.length()").value(0));
        adminMessages(thread.getId(), adminToken).andExpect(status().isForbidden());

        open(thread, "TERMINATION_CHECK").andExpect(status().isCreated());
        adminMessages(thread.getId(), adminToken).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].content").isNotEmpty());
        adminMessages(thread.getId(), otherAdminToken).andExpect(status().isForbidden());
        mockMvc.perform(delete(ADMIN_THREADS + thread.getId() + "/view-sessions").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());
        adminMessages(thread.getId(), adminToken).andExpect(status().isForbidden());
        info(thread).andExpect(jsonPath("$.pair.threadViews[0].reason").value("TERMINATION_CHECK"));
        assertThat(jdbc.queryForObject("SELECT ip_address FROM thread_view_log", String.class)).isNotBlank();
        open(brandChannel, "FRAUD_INVESTIGATION").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("연결이 종료된 두 사람 — 1년 동안 열리고 삭제 예정일이 나온다. 대화가 지워지면 찾을 수도 열 수도 없다. 요청만 한 쌍은 나오지 않는다")
    void disconnected() throws Exception {
        jdbc.update("UPDATE connection SET status = 'DISCONNECTED', disconnected_at = ? WHERE connection_id = ?",
                LocalDateTime.of(2026, 8, 6, 12, 0), thread.getConnection().getId());
        find("marketId", brand.marketId().toString()).andExpect(jsonPath("$.content[0].connected").value(false))
                .andExpect(jsonPath("$.content[0].deletesOn").value("2027-08-06"));
        info(thread).andExpect(jsonPath("$.pair.deletesOn").value("2027-08-06")).andExpect(jsonPath("$.pair.connected").value(false));
        open(thread, "FIXED_FEE_CHECK").andExpect(status().isCreated());
        adminMessages(thread.getId(), adminToken).andExpect(status().isOk());

        jdbc.update("UPDATE message_thread SET purged_at = ? WHERE thread_id = ?", LocalDateTime.now(), thread.getId());
        assertThat(ids(find())).isEmpty();
        assertThat(ids(find("marketId", brand.marketId().toString()))).isEmpty();
        open(thread, "FIXED_FEE_CHECK").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("THREAD_ACCESS_DENIED"));
        adminMessages(thread.getId(), adminToken).andExpect(status().isForbidden());

        MessageThread requested = pairOf(createCreator("민지의 쇼룸", "minji"));
        jdbc.update("UPDATE connection SET status = 'REQUESTED' WHERE connection_id = ?", requested.getConnection().getId());
        assertThat(ids(find("keyword", "민지"))).isEmpty();
        open(requested, "FIXED_FEE_CHECK").andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ 헬퍼

    private MessageThread pairOf(Creator target) {
        Connection pair = Connection.requestPair(brand.market(), target);
        pair.markConnected();
        connections.save(pair);
        return inTransaction(() -> threadRepository.save(MessageThread.openFor(connections.findById(pair.getId()).orElseThrow())));
    }

    private ResultActions find(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get(PAIRS).header(HttpHeaders.AUTHORIZATION, adminToken);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request).andExpect(result -> {
            if (result.getResponse().getStatus() >= 500) {
                throw new AssertionError(result.getResponse().getContentAsString());
            }
        });
    }

    private ResultActions open(MessageThread target, String reason) throws Exception {
        return mockMvc.perform(post(ADMIN_THREADS + target.getId() + "/view-sessions").header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"" + reason + "\"}"));
    }

    private JsonNode tree(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private List<Long> ids(ResultActions actions) throws Exception {
        List<Long> ids = new ArrayList<>();
        tree(actions).get("content").forEach(row -> ids.add(row.get("threadId").asLong()));
        return ids;
    }
}
