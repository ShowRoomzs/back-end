package showroomz.api.proposal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.notification.entity.Notification;
import showroomz.domain.notification.repository.NotificationRepository;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.type.ProposalCancelReason;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.scheduler.ProposalReplyExpiryScheduler;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 제안 보내기 · 응답 · 취소 · 마감 · 삭제(61 설계서 P2). */
class ProposalSendIntegrationTest extends ProposalTestSupport {

    private static final String REQUESTS = "/v1/seller/connection-requests";

    @Autowired private ProposalSendRepository sendRepository;
    @Autowired private ProposalSnapshotRepository snapshotRepository;
    @Autowired private ProposalRepository proposalRepository;
    @Autowired private ProposalInviteLinkRepository inviteLinkRepository;
    @Autowired private ConnectionRequestRepository requestRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private showroomz.domain.proposal.service.ProposalSendService proposalSendService;

    @Test
    @DisplayName("연결 요청에 붙여 보내기 → 요청함에 제안서 요약 · 알림 보조 줄 · 함께 수락하면 연결 + 제안 수락 · 첫 카드에 제안서")
    void requestWithProposalAndAcceptTogether() throws Exception {
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        var sent = postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "message", "같이 해요", "proposalId", proposalId))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.proposalSendId").exists());
        long requestId = longAt(sent, "requestId");
        long sendId = longAt(sent, "proposalSendId");

        getAs("/v1/creator/connection-requests/" + requestId, creatorToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.sendId").value(sendId))
                .andExpect(jsonPath("$.proposal.title").value("겨울 보습 라인 공구 제안"))
                .andExpect(jsonPath("$.proposal.periodText").value("7일"))
                .andExpect(jsonPath("$.replyDeadlineAt").exists())
                .andExpect(jsonPath("$.actions.canAcceptWithProposal").value(true));
        getAs("/v1/creator/connection-requests", creatorToken)
                .andExpect(jsonPath("$.content[0].proposalTitle").value("겨울 보습 라인 공구 제안"));
        Notification requested = notificationRepository.findByDedupKey("connection-requested:" + requestId).orElseThrow();
        assertThat(requested.getBody()).startsWith("제안서가 함께 왔어요 · ");
        assertThat(requested.getTodoDueAt()).isNotNull();

        // 요청함에 있는 동안 대화방 경로로는 답할 수 없다
        postJson("/v1/creator/proposal-sends/" + sendId + "/accept", creatorToken, Map.of())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_ANSWER_IN_REQUEST_INBOX"));
        getAs("/v1/creator/proposal-sends/" + sendId, creatorToken)
                .andExpect(jsonPath("$.actions.answerInRequestInbox").value(true))
                .andExpect(jsonPath("$.content.contact").doesNotExist());

        var accepted = postJson("/v1/creator/connection-requests/" + requestId + "/accept", creatorToken,
                Map.of("acceptProposal", true)).andExpect(status().isOk());
        long threadId = longAt(accepted, "threadId");
        assertThat(sendRepository.findById(sendId).orElseThrow().getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED);
        assertThat(notificationRepository.findByDedupKey("proposal-answered:" + sendId)).isPresent();

        getAs("/v1/seller/threads/" + threadId + "/messages", brandToken).andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("CONNECTION_REQUEST_ACCEPTED").contains("겨울 보습 라인 공구 제안").contains("\"canCreateContract\":true"));
        getAs("/v1/seller/proposal-sends/" + sendId, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.content.contact.email").value("md@purelab.co.kr"))
                .andExpect(jsonPath("$.actions.canCreateContract").value(true));
        getAs(PROPOSALS + "/" + proposalId + "/recipients", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.tabs.ACCEPTED").value(1))
                .andExpect(jsonPath("$.items[0].recipient.name").value("뷰티 소연"))
                .andExpect(jsonPath("$.items[0].threadId").value(threadId));
        getAs(PROPOSALS, brandToken).andExpect(jsonPath("$.items[0].acceptCount").value(1));
    }

    @Test
    @DisplayName("연결만 수락 → 제안은 대화방에서 기다리는 중 · 스튜디오 배지 · 대화방에서 거절하면 회색 한 줄 · 브랜드 알림")
    void acceptConnectionOnlyThenRejectInThread() throws Exception {
        long proposalId = createProposal("봄 공구");
        var sent = postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId));
        long requestId = longAt(sent, "requestId");
        long sendId = longAt(sent, "proposalSendId");
        long threadId = longAt(postJson("/v1/creator/connection-requests/" + requestId + "/accept", creatorToken,
                Map.of("acceptProposal", false)).andExpect(status().isOk()), "threadId");

        assertThat(sendRepository.findById(sendId).orElseThrow().getStatus()).isEqualTo(ProposalSendStatus.PENDING);
        getAs("/v1/creator/connections/summary", creatorToken).andExpect(jsonPath("$.pendingProposalCount").value(1));
        getAs("/v1/creator/proposal-sends/" + sendId, creatorToken).andExpect(jsonPath("$.actions.canRespond").value(true));

        postJson("/v1/creator/proposal-sends/" + sendId + "/reject", creatorToken, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        postJson("/v1/creator/proposal-sends/" + sendId + "/accept", creatorToken, Map.of())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_SEND_NOT_PENDING"));
        Notification n = notificationRepository.findByDedupKey("proposal-answered:" + sendId).orElseThrow();
        assertThat(n.getTitle()).isEqualTo("뷰티 소연이 제안을 거절했어요");
        assertThat(n.getTargetType()).isEqualTo(NotificationTargetType.THREAD);
        getAs("/v1/creator/threads/" + threadId + "/messages", creatorToken)
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("PROPOSAL_REJECTED"));
        getAs("/v1/creator/threads/" + threadId + "/proposals", creatorToken).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].productCount").value(2));
    }

    @Test
    @DisplayName("대화방으로 보내기 → 카드 · 같은 멱등키는 같은 카드 · 같은 제안서 겹침 409 · 수락 · 연결 안 된 상대는 409")
    void threadSend() throws Exception {
        long threadId = connect(creator);
        long proposalId = createProposal("대화방 제안");
        Map<String, Object> body = Map.of("creatorId", creator.getId(), "message", "이번 시즌 제안드려요", "clientMessageId", "c-1");
        var first = postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken, body)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.threadId").value(threadId));
        long sendId = longAt(first, "sendId");
        postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken, body)
                .andExpect(status().isOk()).andExpect(jsonPath("$.sendId").value(sendId)).andExpect(jsonPath("$.created").value(false));
        postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "c-2"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_PENDING"));

        Notification received = notificationRepository.findByDedupKey("proposal-received:" + sendId).orElseThrow();
        assertThat(received.getTitle()).isEqualTo("퓨어랩이 제안서를 보냈어요");
        assertThat(received.getTargetId()).isEqualTo(threadId);
        getAs("/v1/creator/threads/" + threadId + "/messages", creatorToken)
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("이번 시즌 제안드려요").contains("PROPOSAL_SENT").contains("\"canRespond\":true"));

        postJson("/v1/creator/proposal-sends/" + sendId + "/accept", creatorToken, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        getAs("/v1/seller/threads/" + threadId + "/proposals", brandToken)
                .andExpect(jsonPath("$[0].status").value("ACCEPTED")).andExpect(jsonPath("$[0].minGroupBuyPrice").value(15200));

        Creator stranger = creator("모르는 쇼룸", "stranger");
        postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", stranger.getId(), "clientMessageId", "c-3"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONNECTION_NOT_CONNECTED"));
    }

    @Test
    @DisplayName("보내기 취소 — 대화방 건은 회색 한 줄 · 연결 요청에 붙은 건은 409(요청 취소로) · 요청 취소하면 건도 취소")
    void cancel() throws Exception {
        long threadId = connect(creator);
        long proposalId = createProposal("취소할 제안");
        long sendId = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "c-1")), "sendId");
        postJson("/v1/seller/proposal-sends/" + sendId + "/cancel", brandToken, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
        getAs("/v1/creator/threads/" + threadId + "/messages", creatorToken)
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("PROPOSAL_CANCELED"));

        Creator other = creator("새 쇼룸", "new_room");
        var sent = postJson(REQUESTS, brandToken, Map.of("creatorId", other.getId(), "proposalId", proposalId));
        long requestId = longAt(sent, "requestId");
        long attached = longAt(sent, "proposalSendId");
        postJson("/v1/seller/proposal-sends/" + attached + "/cancel", brandToken, Map.of())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_SEND_NOT_PENDING"));
        postJson(REQUESTS + "/" + requestId + "/cancel", brandToken, Map.of()).andExpect(status().isOk());
        var send = sendRepository.findById(attached).orElseThrow();
        assertThat(send.getStatus()).isEqualTo(ProposalSendStatus.CANCELED);
        assertThat(send.getCancelReason()).isEqualTo(ProposalCancelReason.REQUEST_CANCELED);
    }

    @Test
    @DisplayName("회신 기한이 지나면 — 응답은 409 · 배치가 건 · 붙은 요청을 마감하고 쌍은 CLOSED · 알림 없음")
    void expiry() throws Exception {
        long proposalId = createProposal("기한 제안");
        var sent = postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId));
        long requestId = longAt(sent, "requestId");
        long sendId = longAt(sent, "proposalSendId");
        backdateDeadline(sendId, LocalDateTime.now().minusMinutes(1));

        postJson("/v1/creator/connection-requests/" + requestId + "/accept", creatorToken, Map.of("acceptProposal", true))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONNECTION_REQUEST_EXPIRED"));
        getAs("/v1/seller/proposal-sends/" + sendId, brandToken).andExpect(jsonPath("$.status").value("EXPIRED"));

        // 스케줄러는 테스트에서 꺼져 있다(플래그) — 같은 일을 직접 부른다.
        new ProposalReplyExpiryScheduler(sendRepository, proposalSendService).run();
        assertThat(sendRepository.findById(sendId).orElseThrow().getStatus()).isEqualTo(ProposalSendStatus.EXPIRED);
        assertThat(requestRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(ConnectionRequestStatus.EXPIRED);
        assertThat(connectionRepository.findAll().stream().filter(c -> c.getCreator() != null
                && c.getCreator().getId().equals(creator.getId())).findFirst().orElseThrow().getStatus())
                .isEqualTo(ConnectionStatus.CLOSED);
        // 마감 뒤 같은 제안서를 다시 보낼 수 있다
        postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("제안서 삭제 — 확인 숫자 · 기다리는 건 취소 · 붙은 요청은 요청째 취소(쌍 CLOSED) · 목록에서 빠짐")
    void delete() throws Exception {
        long proposalId = createProposal("지울 제안");
        var sent = postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId));
        long requestId = longAt(sent, "requestId");
        long sendId = longAt(sent, "proposalSendId");

        getAs(PROPOSALS + "/delete-preview?ids=" + proposalId, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRecipientCount").value(1)).andExpect(jsonPath("$.titles[0]").value("지울 제안"));
        postJson(PROPOSALS + "/delete", brandToken, Map.of("ids", java.util.List.of(proposalId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedCount").value(1)).andExpect(jsonPath("$.canceledSendCount").value(1));

        var send = sendRepository.findById(sendId).orElseThrow();
        assertThat(send.getStatus()).isEqualTo(ProposalSendStatus.CANCELED);
        assertThat(send.getCancelReason()).isEqualTo(ProposalCancelReason.PROPOSAL_DELETED);
        assertThat(requestRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(ConnectionRequestStatus.CANCELED);
        getAs(PROPOSALS, brandToken).andExpect(jsonPath("$.total").value(0));
        getAs(PROPOSALS + "/" + proposalId, brandToken).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("기간이 지난 제안서는 보낼 수 없다 · 저장 뒤 상품이 내려가면 상품 고쳐야 보낼 수 있다 · 정지 브랜드는 못 보낸다")
    void sendability() throws Exception {
        long proposalId = createProposal("기간 지난 제안");
        transactionTemplate.executeWithoutResult(s -> entityManager.createQuery(
                        "UPDATE Proposal p SET p.periodType = showroomz.domain.proposal.type.ProposalPeriodType.DATES, "
                                + "p.periodStartDate = :s, p.periodEndDate = :e, p.periodDays = null WHERE p.id = :id")
                .setParameter("s", LocalDate.now().minusDays(10)).setParameter("e", LocalDate.now().minusDays(3))
                .setParameter("id", proposalId).executeUpdate());
        getAs(PROPOSALS, brandToken).andExpect(jsonPath("$.items[0].sendability.code").value("PERIOD_PASSED"));
        postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_PERIOD_NOT_SENDABLE"));
        assertThat(requestRepository.findAll()).isEmpty();

        long other = createProposal("상품 내려간 제안");
        transactionTemplate.executeWithoutResult(s -> entityManager.createQuery(
                        "UPDATE Product p SET p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.HIDDEN WHERE p.productId = :id")
                .setParameter("id", toner.getProductId()).executeUpdate());
        postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", other))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_ITEMS_INVALID"))
                .andExpect(jsonPath("$.invalidItems[0].productId").value(toner.getProductId()));
    }

    @Test
    @DisplayName("쇼룸 검색에 proposalId 를 주면 그 제안서를 기다리는 사람에게 proposalPending")
    void searchMarksPending() throws Exception {
        long proposalId = createProposal("검색 표시");
        postJson(REQUESTS, brandToken, Map.of("creatorId", creator.getId(), "proposalId", proposalId)).andExpect(status().isCreated());
        getAs("/v1/seller/connections/creators?keyword=beauty&proposalId=" + proposalId, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].proposalPending").value(true));
        getAs("/v1/seller/connections/creators?keyword=beauty", brandToken)
                .andExpect(jsonPath("$.content[0].proposalPending").doesNotExist());
    }
}
