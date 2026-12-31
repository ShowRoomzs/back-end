package showroomz.api.delivery1230;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import showroomz.api.proposal.ProposalLinkTestSupport;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.notification.entity.Notification;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.proposal.type.ProposalExpireReason;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1230 · 3단계 — 공용 링크 하나 · 링크 숫자 · 회신 기한 「링크를 닫을 때까지」(AK-86 · 88 · 72 · 52). */
class Delivery1230Stage3IntegrationTest extends ProposalLinkTestSupport {

    @Test
    @DisplayName("고친 뒤 다시 복사하면 코드는 그대로 내용만 바뀐다 · 고치기만 해서는 링크 내용이 바뀌지 않는다")
    void copyKeepsCode() throws Exception {
        long proposalId = createProposal("봄 공구");
        String code = copyCode(proposalId);
        Map<String, Object> edit = form("봄 공구");
        edit.put("version", detail(proposalId).get("version").asLong());
        edit.put("items", List.of(Map.of("productId", cream.getProductId(), "groupBuyPrice", 20000, "rewardRate", 10.0)));
        putJson(PROPOSALS + "/" + proposalId, brandToken, edit).andExpect(status().isOk());

        open(code, null).andExpect(jsonPath("$.proposalName").value(NAME));
        assertThat(copyCode(proposalId)).isEqualTo(code);
        open(code, null).andExpect(jsonPath("$.proposalName").value("수분 크림 60ml 공구 제안"))
                .andExpect(jsonPath("$.proposal.items[0].groupBuyPrice").value(20000));
    }

    @Test
    @DisplayName("회신 기한이 지난 링크는 CLOSED · 다시 복사하면 새 기한으로 다시 열린다")
    void deadlinePasses() throws Exception {
        long proposalId = createProposal("봄 공구");
        String code = copyCode(proposalId);
        jdbc.update("UPDATE proposal_invite_link SET reply_deadline_at = ?", LocalDateTime.now().minusMinutes(1));
        open(code, null).andExpect(jsonPath("$.state").value("CLOSED"));
        decline(code, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_INVITE_CLOSED"));
        claim(code, creator.getUser()).andExpect(jsonPath("$.outcome").value("CLOSED"));
        assertThat(copyCode(proposalId)).isEqualTo(code);
        open(code, null).andExpect(jsonPath("$.state").value("OPEN"));
    }

    @Test
    @DisplayName("열람 — 같은 브라우저는 한 번 · 로봇 · 미리보기 · 브랜드 본인은 세지 않음 · 쿠키는 HttpOnly 이고 DB 에는 해시만")
    void openedCount() throws Exception {
        long proposalId = createProposal("봄 공구");
        String code = copyCode(proposalId);
        var first = open(code, null);
        String visitor = visitorOf(first);
        assertThat(visitor).isNotBlank();
        assertThat(first.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly", "Secure", "Path=/v1");
        assertThat(visitorOf(open(code, visitor))).isNull();
        assertThat(detail(proposalId).at("/publicLink/openedCount").asLong()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT visitor_hash FROM proposal_link_visitor", String.class)).hasSize(64).isNotEqualTo(visitor);

        mockMvc.perform(get(INVITES + code).header(HttpHeaders.USER_AGENT, "facebookexternalhit/1.1")).andExpect(status().isOk());
        mockMvc.perform(get(INVITES + code).param("preview", "true").header(HttpHeaders.USER_AGENT, BROWSER)).andExpect(status().isOk());
        mockMvc.perform(get(INVITES + code).header(HttpHeaders.USER_AGENT, BROWSER).header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isOk());
        assertThat(detail(proposalId).at("/publicLink/openedCount").asLong()).isEqualTo(1);
        open(code, null);
        assertThat(detail(proposalId).at("/publicLink/openedCount").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("옛 전용 링크 — 두 사람이 열어도 되고 공용처럼 답한다 · 아이디 건은 보낸 사람에서 숨긴다 · [공용 링크 닫기]로 함께 닫힌다")
    void legacyDedicatedLink() throws Exception {
        long proposalId = createProposal("봄 공구");
        legacyDedicated(proposalId, "AAAA2222", "mint.haru", "LINK_OPENED", LocalDateTime.now().plusDays(3));
        open("AAAA2222", null).andExpect(jsonPath("$.state").value("OPEN"));
        claim("AAAA2222", creator.getUser()).andExpect(jsonPath("$.outcome").value("ACCEPTED"));
        Creator second = creator("둘째", "second");
        claim("AAAA2222", second.getUser()).andExpect(jsonPath("$.outcome").value("ACCEPTED"));
        getAs(PROPOSALS + "/" + proposalId + "/recipients", brandToken).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].recipient.type").value("CREATOR")).andExpect(jsonPath("$.tabs.ALL").value(2));
        closeLink(proposalId).andExpect(status().isNoContent());
        open("AAAA2222", null).andExpect(jsonPath("$.state").value("CLOSED"));
    }

    @Test
    @DisplayName("「링크를 닫을 때까지」 — 기한 없이 보냄 · 링크가 저절로 생김 · 알림 「마감 전까지」 · 닫으면 이 건만 마감되고 날짜 건은 그대로")
    void untilClosed() throws Exception {
        long proposalId = createProposal(untilClosedForm("상시 공구"));
        Creator inThread = creator("스레드 하루", "in_thread");
        long threadId = connect(inThread);
        long threadSend = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", inThread.getId(), "clientMessageId", "u-1")).andExpect(status().isCreated()), "sendId");
        var request = postJson("/v1/seller/connection-requests", brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId))
                .andExpect(status().isCreated());
        long requestId = longAt(request, "requestId");
        long requestSend = longAt(request, "proposalSendId");
        assertThat(send(threadSend).getReplyDeadlineAt()).isNull();
        assertThat(send(threadSend).isReplyUntilClosed()).isTrue();

        Notification received = notificationRepository.findByDedupKey("proposal-received:" + threadSend).orElseThrow();
        assertThat(received.getBody()).isEqualTo(NAME + " · 마감 전까지 답해 주세요");
        assertThat(received.getTodoDueAt()).isNull();
        assertThat(notificationRepository.findByDedupKey("connection-requested:" + requestId).orElseThrow().getBody())
                .isEqualTo("제안서가 함께 왔어요 · 마감 전까지 답해 주세요");
        getAs("/v1/creator/home", creatorTokenOf(inThread)).andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("PROPOSAL_RESPOND", "마감 전까지"));
        getAs("/v1/creator/connection-requests/" + requestId, creatorToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.replyUntilClosed").value(true)).andExpect(jsonPath("$.actions.canAcceptWithProposal").value(true));
        assertThat(detail(proposalId).at("/publicLink/status").asText()).isEqualTo("OPEN");
        assertThat(detail(proposalId).at("/publicLink/waitingUntilClosedCount").asLong()).isEqualTo(2);

        // 같은 제안서를 날짜 기한으로 바꿔 보낸 건은 닫아도 그대로다
        Map<String, Object> dated = form("상시 공구");
        dated.put("version", detail(proposalId).get("version").asLong());
        putJson(PROPOSALS + "/" + proposalId, brandToken, dated).andExpect(status().isOk());
        Creator third = creator("셋째", "third");
        long datedSend = longAt(postJson("/v1/seller/connection-requests", brandToken,
                Map.of("creatorId", third.getId(), "proposalId", proposalId)).andExpect(status().isCreated()), "proposalSendId");

        closeLink(proposalId).andExpect(status().isNoContent());
        assertThat(send(threadSend).getStatus()).isEqualTo(ProposalSendStatus.EXPIRED);
        assertThat(send(threadSend).getExpireReason()).isEqualTo(ProposalExpireReason.PUBLIC_LINK_CLOSED);
        assertThat(send(requestSend).getStatus()).isEqualTo(ProposalSendStatus.EXPIRED);
        assertThat(send(requestSend).getExpireReason()).isEqualTo(ProposalExpireReason.PUBLIC_LINK_CLOSED);
        assertThat(requestRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(ConnectionRequestStatus.EXPIRED);
        assertThat(inTransaction(() -> connectionRepository.findPairForUpdate(brand.marketId(), creator.getId()).orElseThrow().getStatus()))
                .isEqualTo(ConnectionStatus.CLOSED);
        assertThat(send(datedSend).getStatus()).isEqualTo(ProposalSendStatus.PENDING);
        assertThat(notifications(NotificationType.PROPOSAL_REJECTED)).isEmpty();
        assertThat(threadId).isPositive();
    }

    @Test
    @DisplayName("닫은 제안서를 「링크를 닫을 때까지」로 보내면 409 · 새 링크를 만들면 다시 보낼 수 있다 · 기한 배치는 이 건을 건드리지 않는다")
    void sendAfterClose() throws Exception {
        long proposalId = createProposal(untilClosedForm("상시 공구"));
        copy(proposalId).andExpect(status().isOk()).andExpect(jsonPath("$.replyDeadlineAt").doesNotExist());
        closeLink(proposalId).andExpect(status().isNoContent());
        Map<String, Object> body = Map.of("creatorId", creator.getId(), "proposalId", proposalId);
        postJson("/v1/seller/connection-requests", brandToken, body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_PUBLIC_LINK_CLOSED"));
        assertThat(requestRepository.findAll()).isEmpty();
        postJson(PROPOSALS + "/" + proposalId + "/public-link/renew", brandToken, Map.of()).andExpect(status().isOk());
        long sendId = longAt(postJson("/v1/seller/connection-requests", brandToken, body).andExpect(status().isCreated()), "proposalSendId");
        assertThat(send(sendId).isPastDeadline(LocalDateTime.now().plusYears(1))).isFalse();
    }

    @Test
    @DisplayName("기한 없는 제안도 스레드에서 수락 · 목록에 보인다")
    void untilClosedAnswer() throws Exception {
        long proposalId = createProposal(untilClosedForm("상시 공구"));
        long threadId = connect(creator);
        long sendId = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "u-2")).andExpect(status().isCreated()), "sendId");
        getAs("/v1/creator/threads/" + threadId + "/proposals", creatorToken).andExpect(jsonPath("$[0].replyUntilClosed").value(true))
                .andExpect(jsonPath("$[0].name").value(NAME));
        postJson("/v1/creator/proposal-sends/" + sendId + "/accept", creatorToken, Map.of()).andExpect(status().isOk());
        assertThat(send(sendId).getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED);
    }
}
