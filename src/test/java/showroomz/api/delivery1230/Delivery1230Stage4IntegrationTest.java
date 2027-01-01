package showroomz.api.delivery1230;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.proposal.ProposalLinkTestSupport;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.notification.entity.Notification;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.proposal.repository.ProposalContactRepository;
import showroomz.domain.proposal.service.ProposalContactEraser;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.config.properties.ProposalProperties;
import showroomz.global.scheduler.ProposalContactPurgeScheduler;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1230 · 4단계 — 링크에서 거절 · 수락 · 연락처 · 상품 상세(AK-93 · 94 · 97 · 83). */
class Delivery1230Stage4IntegrationTest extends ProposalLinkTestSupport {

    @Autowired private ProposalContactRepository contactRepository;
    @Autowired private ProposalContactEraser contactEraser;
    @Autowired private ProposalProperties properties;

    // ── 로그인 뒤 수락 — 쌍의 상태 네 가지 ──

    @Test
    @DisplayName("연결 없음 → 연결 + 수락 · 알림은 브랜드에 수락 하나 · 다시 눌러도 같은 건")
    void acceptWithoutConnection() throws Exception {
        long proposalId = createProposal("메모");
        String code = copyCode(proposalId);
        long sendId = longAt(claim(code, creator.getUser()).andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("ACCEPTED"))
                .andExpect(jsonPath("$.threadId").exists()), "sendId");
        claim(code, creator.getUser()).andExpect(jsonPath("$.sendId").value(sendId));

        assertThat(sendRepository.findAll()).hasSize(1);
        assertThat(send(sendId).getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED);
        assertOnlyAcceptedNotification(" · 계약을 작성해 보세요");
        getAs("/v1/seller/threads/" + send(sendId).getThreadId() + "/messages", brandToken)
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("CONNECTION_REQUEST_ACCEPTED", NAME));
        // 로그인한 채로 다시 열면 수락 완료
        mockMvc.perform(withVisitor(get(INVITES + code), null).header("Authorization", creatorToken))
                .andExpect(jsonPath("$.viewerState").value("ACCEPTED")).andExpect(jsonPath("$.threadId").value(send(sendId).getThreadId()));
        getAs(PROPOSALS + "/" + proposalId + "/recipients", brandToken).andExpect(jsonPath("$.items[0].channel").value("PUBLIC_LINK"))
                .andExpect(jsonPath("$.items[0].status").value("ACCEPTED"));
    }

    @Test
    @DisplayName("이미 연결됨 → 스레드에 제안서 카드와 수락 · 기다리던 같은 제안서가 있으면 그 건을 수락")
    void acceptWhenConnected() throws Exception {
        long threadId = connect(creator);
        long proposalId = createProposal("메모");
        long waiting = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "w-1")).andExpect(status().isCreated()), "sendId");
        claim(copyCode(proposalId), creator.getUser()).andExpect(jsonPath("$.sendId").value(waiting))
                .andExpect(jsonPath("$.threadId").value(threadId)).andExpect(jsonPath("$.messageId").exists());

        long other = createProposal(externalLinkForm("자사몰"));
        long otherSend = longAt(claim(copyCode(other), creator.getUser()).andExpect(jsonPath("$.outcome").value("ACCEPTED")), "sendId");
        assertThat(send(otherSend).getThreadId()).isEqualTo(threadId);
        assertThat(notificationRepository.findByDedupKey("proposal-answered:" + otherSend).orElseThrow().getBody())
                .isEqualTo(NAME + " · 스레드에서 이야기해 보세요");
        getAs("/v1/creator/threads/" + threadId + "/messages", creatorToken)
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("PROPOSAL_SENT", "PROPOSAL_ACCEPTED"));
    }

    @Test
    @DisplayName("이 제안서가 붙은 요청이 기다림 → 그 요청과 함께 수락")
    void acceptPendingRequestWithSameProposal() throws Exception {
        long proposalId = createProposal("메모");
        long sendId = longAt(postJson("/v1/seller/connection-requests", brandToken,
                Map.of("creatorId", creator.getId(), "proposalId", proposalId)).andExpect(status().isCreated()), "proposalSendId");
        claim(copyCode(proposalId), creator.getUser()).andExpect(jsonPath("$.outcome").value("ACCEPTED"))
                .andExpect(jsonPath("$.sendId").value(sendId));
        assertThat(sendRepository.findAll()).hasSize(1);
        assertThat(notifications(NotificationType.PROPOSAL_ACCEPTED)).hasSize(1);
        assertThat(notifications(NotificationType.CONNECTION_ACCEPTED)).isEmpty();
    }

    @Test
    @DisplayName("다른 제안서가 붙은 요청이 기다림 → 연결하고 이 제안서만 수락 · 그 제안서는 스레드에서 기다린다")
    void acceptPendingRequestWithOtherProposal() throws Exception {
        long other = createProposal("다른 제안");
        long otherSend = longAt(postJson("/v1/seller/connection-requests", brandToken,
                Map.of("creatorId", creator.getId(), "proposalId", other)).andExpect(status().isCreated()), "proposalSendId");
        long proposalId = createProposal("메모");
        long sendId = longAt(claim(copyCode(proposalId), creator.getUser()).andExpect(jsonPath("$.outcome").value("ACCEPTED")), "sendId");
        assertThat(sendId).isNotEqualTo(otherSend);
        assertThat(send(sendId).getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED);
        assertThat(send(otherSend).getStatus()).isEqualTo(ProposalSendStatus.PENDING);
        assertThat(send(otherSend).getThreadId()).isEqualTo(send(sendId).getThreadId());
        assertThat(notifications(NotificationType.PROPOSAL_ACCEPTED)).hasSize(1);
    }

    @Test
    @DisplayName("거절했던 제안도 링크가 열려 있으면 다시 수락 · 정지된 인플루언서는 수락할 수 없다")
    void acceptAfterRejectAndSuspended() throws Exception {
        long proposalId = createProposal("메모");
        long requestId = longAt(postJson("/v1/seller/connection-requests", brandToken,
                Map.of("creatorId", creator.getId(), "proposalId", proposalId)), "requestId");
        postJson("/v1/creator/connection-requests/" + requestId + "/reject", creatorToken, Map.of()).andExpect(status().is2xxSuccessful());
        String code = copyCode(proposalId);
        jdbc.update("UPDATE creator SET status = 'SUSPENDED' WHERE creator_id = ?", creator.getId());
        claim(code, creator.getUser()).andExpect(status().is4xxClientError());
        assertThat(notifications(NotificationType.PROPOSAL_ACCEPTED)).isEmpty();
        jdbc.update("UPDATE creator SET status = 'ACTIVE' WHERE creator_id = ?", creator.getId());
        claim(code, creator.getUser()).andExpect(jsonPath("$.outcome").value("ACCEPTED"));
        assertThat(detail(proposalId).at("/stats/acceptCount").asLong()).isEqualTo(1);
        assertThat(detail(proposalId).at("/stats/rejectCount").asLong()).isZero();
    }

    // ── 승인 훅 ──

    @Test
    @DisplayName("승인 때 브랜드가 정지면 승인만 되고 수락은 건너뛴다 · 한 신청에 묶인 다른 제안은 수락된다")
    void approveSkipsUnavailable() throws Exception {
        String code = copyCode(createProposal("메모"));
        long deleted = createProposal("지울 제안");
        String deletedCode = copyCode(deleted);
        Users applicant = consumer("mint");
        applicationService.apply(applicant.getId(), application("mint.haru", deletedCode));
        claim(code, applicant).andExpect(jsonPath("$.outcome").value("APPLICATION_PENDING"));
        postJson(PROPOSALS + "/delete", brandToken, Map.of("ids", List.of(deleted))).andExpect(status().isOk());
        approve(applicant);
        assertThat(sendRepository.findAll()).hasSize(1).allSatisfy(s -> {
            assertThat(s.getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED);
            assertThat(s.getProposalId()).isNotEqualTo(deleted);
        });

        Users second = consumer("rose");
        applicationService.apply(second.getId(), application("rose.day", code));
        jdbc.update("UPDATE market SET status = 'SUSPENDED' WHERE market_id = ?", brand.marketId());
        approve(second);
        assertThat(creatorRepository.findByUser_Id(second.getId())).isPresent();
        assertThat(sendRepository.findAll()).hasSize(1);
        open(code, null).andExpect(jsonPath("$.state").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("[옛 신청 건] 승인되면 수락하지 않고 연결 요청만 간다")
    void legacyApplied() throws Exception {
        long proposalId = createProposal("메모");
        Users applicant = consumer("mint");
        applicationService.apply(applicant.getId(), application("mint.haru", null));
        long sendId = legacyDedicated(proposalId, "BBBB3333", "mint.haru", "APPLIED", LocalDateTime.now().minusDays(1));
        jdbc.update("UPDATE proposal_send SET applied_at = NOW(), applicant_user_id = ?, creator_application_id = ? WHERE send_id = ?",
                applicant.getId(), pendingApplicationId(applicant), sendId);
        approve(applicant);
        assertThat(send(sendId).getStatus()).isEqualTo(ProposalSendStatus.PENDING);
        assertThat(send(sendId).getReplyDeadlineAt()).isNull();
        assertThat(connectionRepository.findAll().get(0).getStatus()).isEqualTo(ConnectionStatus.REQUESTED);
        assertThat(notifications(NotificationType.CONNECTION_REQUESTED)).hasSize(1);
        assertThat(notifications(NotificationType.PROPOSAL_ACCEPTED)).isEmpty();
    }

    // ── 거절 ──

    @Test
    @DisplayName("거절 — 두 번 눌러도 1 · 알림 없음 · 다시 열면 DECLINED · 같은 브라우저에서 수락하면 0")
    void decline() throws Exception {
        long proposalId = createProposal("메모");
        String code = copyCode(proposalId);
        String visitor = visitorOf(open(code, null));
        decline(code, visitor).andExpect(status().isNoContent());
        decline(code, visitor).andExpect(status().isNoContent());
        open(code, visitor).andExpect(jsonPath("$.viewerState").value("DECLINED")).andExpect(jsonPath("$.answeredAt").exists());
        assertThat(notificationRepository.findAll()).isEmpty();
        // 이름 없는 거절은 「공용 링크」 칸에만 센다(1231 AK-94)
        assertThat(detail(proposalId).at("/stats/rejectCount").asLong()).isZero();
        assertThat(detail(proposalId).at("/publicLink/declinedCount").asLong()).isEqualTo(1);
        getAs(PROPOSALS, brandToken).andExpect(jsonPath("$.items[0].rejectCount").value(0));
        getAs(PROPOSALS + "/" + proposalId + "/recipients?tab=REJECTED", brandToken).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.tabs.REJECTED").value(0)).andExpect(jsonPath("$.tabs.ALL").value(0))
                .andExpect(jsonPath("$.anonymousDeclineCount").doesNotExist());

        claim(code, creator.getUser(), visitor).andExpect(jsonPath("$.outcome").value("ACCEPTED"));
        assertThat(detail(proposalId).at("/publicLink/declinedCount").asLong()).isZero();
        assertThat(detail(proposalId).at("/stats/acceptCount").asLong()).isEqualTo(1);
        // 쿠키 없이 바로 거절해도 한 명으로 센다
        decline(code, null).andExpect(status().isNoContent());
        assertThat(detail(proposalId).at("/publicLink/declinedCount").asLong()).isEqualTo(1);
    }

    // ── 연락처 ──

    @Test
    @DisplayName("연락처로 수락 — 암호문만 저장 · 알림 → 연락처 창 · 같은 번호는 새 내용으로 바뀌고 수는 그대로 · 다른 브랜드 404")
    void contact() throws Exception {
        long proposalId = createProposal(externalLinkForm("메모"));
        String code = copyCode(proposalId);
        String visitor = visitorOf(open(code, null).andExpect(jsonPath("$.contactAcceptEnabled").value(true)));
        decline(code, visitor);
        leaveContact(code, visitor, contactBody("이유나", "010-1234-5678", "@daily.yuna")).andExpect(status().isNoContent());
        open(code, visitor).andExpect(jsonPath("$.viewerState").value("CONTACT_LEFT"));

        Map<String, Object> row = jdbc.queryForList("SELECT * FROM proposal_contact").get(0);
        assertThat(row.values().toString()).doesNotContain("이유나", "01012345678", "daily.yuna");
        assertThat(contactRepository.findAll().get(0).getPurgeAt()).isAfter(LocalDateTime.now().plusMonths(5));

        long contactId = contactRepository.findAll().get(0).getId();
        Notification left = notifications(NotificationType.PROPOSAL_CONTACT_LEFT).get(0);
        assertThat(left.getTitle()).isEqualTo("이유나님이 제안을 수락했어요");
        assertThat(left.getBody()).isEqualTo(NAME + " · 연락처를 확인해 보세요");
        assertThat(left.getTargetType()).isEqualTo(NotificationTargetType.PROPOSAL);
        assertThat(left.getTargetSub()).isEqualTo("proposalContact:" + contactId);

        // 같은 번호로 다시 — 다른 브라우저 · 알림은 다시 가지 않는다
        leaveContact(code, null, contactBody("이 유나", "01012345678", "new.yuna")).andExpect(status().isNoContent());
        assertThat(contactRepository.findAll()).hasSize(1);
        assertThat(notifications(NotificationType.PROPOSAL_CONTACT_LEFT)).hasSize(1);
        assertThat(detail(proposalId).at("/stats/acceptCount").asLong()).isEqualTo(1);
        assertThat(detail(proposalId).at("/stats/rejectCount").asLong()).isZero();
        getAs(PROPOSALS + "/" + proposalId + "/recipients?tab=ACCEPTED", brandToken)
                .andExpect(jsonPath("$.items[0].recipient.type").value("CONTACT")).andExpect(jsonPath("$.items[0].recipient.name").value("이 유나"))
                .andExpect(jsonPath("$.items[0].contactId").value(contactId)).andExpect(jsonPath("$.tabs.ACCEPTED").value(1))
                .andExpect(jsonPath("$.items[0].contact.phone").value("01012345678"))
                .andExpect(jsonPath("$.items[0].contact.instagramId").value("new.yuna"))
                .andExpect(jsonPath("$.items[0].contact.purgeAt").exists());

        String url = PROPOSALS + "/" + proposalId + "/contacts/" + contactId;
        getAs(url, brandToken).andExpect(status().isOk()).andExpect(jsonPath("$.phone").value("01012345678"))
                .andExpect(jsonPath("$.instagramId").value("new.yuna"));
        var other = fixture.createBrand("other-brand@showroomz.test", "다른브랜드");
        getAs(url, sellerToken(other.seller())).andExpect(status().isNotFound());
        getAs(url, creatorToken).andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("01012345678"));
    }

    @Test
    @DisplayName("연락처 형식 · 동의가 틀리면 칸마다 400 · 쇼룸 판매 제안은 409 · 닫힌 링크는 409 · 설정이 꺼져 있으면 409 이고 공구 전용 링크도 고를 수 없다")
    void contactRules() throws Exception {
        long proposalId = createProposal(externalLinkForm("메모"));
        String code = copyCode(proposalId);
        Map<String, Object> bad = contactBody("이", "0101234567", ".yuna");
        bad.put("thirdPartyAgreed", false);
        leaveContact(code, null, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations.length()").value(4));
        assertThat(contactRepository.findAll()).isEmpty();

        String showroom = copyCode(createProposal("쇼룸"));
        leaveContact(showroom, null, good()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_CONTACT_CLOSED"));

        properties.setContactAcceptEnabled(false);
        try {
            leaveContact(code, null, good()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_CONTACT_CLOSED"));
            open(code, null).andExpect(jsonPath("$.contactAcceptEnabled").value(false));
            postJson(PROPOSALS, brandToken, externalLinkForm("새 제안")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.violations[0].code").value("NOT_AVAILABLE"));
            getAs(PROPOSALS + "/form-sources", brandToken).andExpect(jsonPath("$.externalLinkAvailable").value(false));
        } finally {
            properties.setContactAcceptEnabled(true);
        }
        closeLink(proposalId).andExpect(status().isNoContent());
        leaveContact(code, null, good()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_INVITE_CLOSED"));
    }

    @Test
    @DisplayName("6개월 뒤 — 행과 알림의 이름을 지우고 수락 수는 그대로 · 기한이 안 된 것은 남는다 · 제안서를 지우면 바로 지운다")
    void purgeContacts() throws Exception {
        long proposalId = createProposal(externalLinkForm("메모"));
        String code = copyCode(proposalId);
        leaveContact(code, null, good()).andExpect(status().isNoContent());
        leaveContact(code, null, contactBody("박하루", "01099998888", "haru")).andExpect(status().isNoContent());
        long due = contactRepository.findAll().get(0).getId();
        jdbc.update("UPDATE proposal_contact SET purge_at = ? WHERE contact_id = ?", LocalDateTime.now().minusMinutes(1), due);

        new ProposalContactPurgeScheduler(contactRepository, contactEraser).tick();

        assertThat(contactRepository.findAll()).hasSize(1).noneMatch(c -> c.getId() == due);
        assertThat(detail(proposalId).at("/stats/acceptCount").asLong()).isEqualTo(2);
        getAs(PROPOSALS + "/" + proposalId + "/recipients", brandToken).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.tabs.ACCEPTED").value(1)); // 탭 숫자는 목록에 보이는 사람만(1231 AK-122)
        getAs(PROPOSALS + "/" + proposalId + "/contacts/" + due, brandToken).andExpect(status().isNotFound());
        assertThat(jdbc.queryForList("SELECT * FROM notification").toString()).doesNotContain("이유나").contains("박하루");

        postJson(PROPOSALS + "/delete", brandToken, Map.of("ids", List.of(proposalId))).andExpect(status().isOk());
        assertThat(contactRepository.findAll()).isEmpty();
        assertThat(jdbc.queryForList("SELECT * FROM notification").toString()).doesNotContain("박하루");
    }

    // ── 상품 상세 ──

    @Test
    @DisplayName("상품 상세 — 가격은 제안서 값 · 설명은 지금 값 · 재고 · 상품코드 없음 · 담지 않은 상품과 내린 상품은 404 · 닫힌 링크는 409")
    void productDetail() throws Exception {
        long proposalId = createProposal("메모");
        String code = copyCode(proposalId);
        transactionTemplate.executeWithoutResult(s -> {
            var p = productRepository.findById(cream.getProductId()).orElseThrow();
            p.setDescription("<p>새 설명</p>");
            p.setRegularPrice(99000);
            p.setSellerProductCode("SECRET-CODE");
        });
        String body = mockMvc.perform(get(INVITES + code + "/products/" + cream.getProductId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.regularPrice").value(28000)).andExpect(jsonPath("$.groupBuyPrice").value(22400))
                .andExpect(jsonPath("$.unitRewardMin").value(3360)).andExpect(jsonPath("$.unitRewardMax").value(3360)).andExpect(jsonPath("$.brandName").value("퓨어랩"))
                .andExpect(jsonPath("$.introduction").value("세라마이드 5종 보습 크림\n피부 자극 테스트 완료"))
                .andExpect(jsonPath("$.description").value("<p>새 설명</p>"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("SECRET-CODE").doesNotContainIgnoringCase("stock");

        var outside = product("담지 않은 상품", 10000);
        mockMvc.perform(get(INVITES + code + "/products/" + outside.getProductId())).andExpect(status().isNotFound());
        jdbc.update("UPDATE product SET display_status = 'HIDDEN' WHERE product_id = ?", toner.getProductId());
        mockMvc.perform(get(INVITES + code + "/products/" + toner.getProductId())).andExpect(status().isNotFound());
        open(code, null).andExpect(jsonPath("$.products[0].detailAvailable").value(true))
                .andExpect(jsonPath("$.products[1].detailAvailable").value(false));
        closeLink(proposalId);
        mockMvc.perform(get(INVITES + code + "/products/" + cream.getProductId())).andExpect(status().isConflict());
    }

    // ── 도우미 ──

    private void assertOnlyAcceptedNotification(String tail) {
        assertThat(notificationRepository.findAll()).hasSize(1).allSatisfy(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.PROPOSAL_ACCEPTED);
            assertThat(n.getBody()).isEqualTo(NAME + tail);
        });
    }

    private static Map<String, Object> good() {
        return contactBody("이유나", "010-1234-5678", "daily.yuna");
    }

    private static Map<String, Object> contactBody(String name, String phone, String instagramId) {
        return new HashMap<>(Map.of("name", name, "phone", phone, "instagramId", instagramId, "privacyAgreed", true, "thirdPartyAgreed", true));
    }
}
