package showroomz.api.proposal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.admin.creator.dto.CreatorApplicationRejectRequest;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.creator.auth.DTO.CreatorApplicationRequest;
import showroomz.api.creator.auth.service.CreatorApplicationService;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.api.admin.creator.type.CreatorRejectionReasonType;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.notification.entity.Notification;
import showroomz.domain.notification.repository.NotificationRepository;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.type.ProposalExpireReason;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 미가입 초대 — 링크 · 공개 조회 · 관심 없어요 · 이어받기 · 신청 · 승인 · 반려(61 설계서 P3). */
class ProposalInviteIntegrationTest extends ProposalTestSupport {

    private static final String INVITES = "/v1/common/proposal-invites/";

    @Autowired private ProposalSendRepository sendRepository;
    @Autowired private ConnectionRequestRepository requestRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private CreatorApplicationService applicationService;
    @Autowired private CreatorApplicationRepository applicationRepository;

    @Test
    @DisplayName("전용 링크 — 아이디 정리 · 같은 사람은 같은 건 · 같은 코드 · 안내문 · 처음 열면 LINK_OPENED · 공개 조회는 로그인 없이")
    void dedicatedLinkReuseAndView() throws Exception {
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        ResultActions first = invite(proposalId, Map.of("handle", " @Mint.Haru ", "message", "꼭 같이 해요", "channel", "GUIDE_TEXT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("DEDICATED"))
                .andExpect(jsonPath("$.guideText.text").value(org.hamcrest.Matchers.startsWith("안녕하세요, mint.haru님.")))
                .andExpect(jsonPath("$.guideText.overLimit").value(false));
        String code = textAt(first, "code");
        long sendId = longAt(first, "sendId");
        assertThat(textAt(first, "url")).endsWith("/invite/" + code);
        assertThat(textAt(first, "guideText")).isNull();

        ResultActions again = invite(proposalId, Map.of("handle", "mint.haru", "channel", "LINK")).andExpect(status().isOk());
        assertThat(longAt(again, "sendId")).isEqualTo(sendId);
        assertThat(textAt(again, "code")).isEqualTo(code);
        getAs(PROPOSALS + "/" + proposalId + "/recipients", brandToken).andExpect(jsonPath("$.items.length()").value(1));

        mockMvc.perform(get(INVITES + code.toLowerCase())).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("OPEN"))
                .andExpect(jsonPath("$.kind").value("DEDICATED"))
                .andExpect(jsonPath("$.brand.name").value("퓨어랩"))
                .andExpect(jsonPath("$.proposal.title").value("겨울 보습 라인 공구 제안"))
                .andExpect(jsonPath("$.message").value("꼭 같이 해요"))
                .andExpect(jsonPath("$.canDecline").value(true))
                .andExpect(jsonPath("$.replyDeadlineAt").exists());
        assertThat(sendRepository.findById(sendId).orElseThrow().getStatus()).isEqualTo(ProposalSendStatus.LINK_OPENED);

        mockMvc.perform(get(INVITES + "ZZZZZZZZ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED")).andExpect(jsonPath("$.brand").doesNotExist());
        invite(proposalId, Map.of("handle", "Bad Handle!", "channel", "LINK")).andExpect(status().isBadRequest());
        invite(proposalId, Map.of("channel", "THREAD")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("관심 없어요 — 전용만 · 브랜드 알림(제안 상세) · 다시 열면 CLOSED · 공용 링크는 409 · 공용 링크 닫기")
    void declineAndPublicLink() throws Exception {
        long proposalId = createProposal("봄 공구");
        ResultActions dedicated = invite(proposalId, Map.of("handle", "glow.min", "channel", "LINK"));
        String code = textAt(dedicated, "code");
        long sendId = longAt(dedicated, "sendId");

        mockMvc.perform(post(INVITES + code + "/decline")).andExpect(status().isNoContent());
        assertThat(sendRepository.findById(sendId).orElseThrow().getStatus()).isEqualTo(ProposalSendStatus.REJECTED);
        Notification n = notificationRepository.findByDedupKey("proposal-answered:" + sendId).orElseThrow();
        assertThat(n.getTargetType()).isEqualTo(NotificationTargetType.PROPOSAL);
        assertThat(n.getTargetId()).isEqualTo(proposalId);
        mockMvc.perform(get(INVITES + code)).andExpect(jsonPath("$.state").value("CLOSED"));
        mockMvc.perform(post(INVITES + code + "/decline")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_INVITE_CLOSED"));

        // 같은 사람에게 바로 다시 보낼 수 있다 — 새 건
        long resent = longAt(invite(proposalId, Map.of("handle", "glow.min", "channel", "PDF")).andExpect(status().isOk()), "sendId");
        assertThat(resent).isNotEqualTo(sendId);

        String publicCode = textAt(invite(proposalId, Map.of("channel", "LINK")).andExpect(jsonPath("$.kind").value("PUBLIC"))
                .andExpect(jsonPath("$.sendId").doesNotExist()), "code");
        assertThat(textAt(invite(proposalId, Map.of("channel", "PDF")), "code")).isEqualTo(publicCode);
        mockMvc.perform(get(INVITES + publicCode)).andExpect(jsonPath("$.state").value("OPEN"))
                .andExpect(jsonPath("$.canDecline").value(false)).andExpect(jsonPath("$.replyDays").value(14));
        mockMvc.perform(post(INVITES + publicCode + "/decline")).andExpect(status().isConflict());

        postJson(PROPOSALS + "/" + proposalId + "/public-link/close", brandToken, Map.of()).andExpect(status().isNoContent());
        mockMvc.perform(get(INVITES + publicCode)).andExpect(jsonPath("$.state").value("CLOSED"));
        // [68 AK-52] 닫은 공용 링크는 저절로 열리지 않는다 — 새 링크 만들기로만 · 예전 코드는 닫힌 채
        invite(proposalId, Map.of("channel", "LINK")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_PUBLIC_LINK_CLOSED"));
        String renewed = textAt(postJson(PROPOSALS + "/" + proposalId + "/public-link/renew", brandToken, Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("PUBLIC")), "code");
        assertThat(renewed).isNotEqualTo(publicCode);
        mockMvc.perform(get(INVITES + publicCode)).andExpect(jsonPath("$.state").value("CLOSED"));
        mockMvc.perform(get(INVITES + renewed)).andExpect(jsonPath("$.state").value("OPEN"));
        assertThat(textAt(invite(proposalId, Map.of("channel", "PDF")), "code")).isEqualTo(renewed);

        getAs(PROPOSALS + "/" + proposalId + "/guide-text", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("(제안 링크)")))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.startsWith("안녕하세요.")))
                .andExpect(jsonPath("$.limit").value(1000));
    }

    @Test
    @DisplayName("미가입자 — 이어받기 NEED_APPLICATION(아이디 미리 채움) · 다른 사람 409 · 코드 실은 신청 → APPLIED · 승인 → 초대 연결 요청 + 기한 연장 + 메일 브랜드")
    void claimApplyApprove() throws Exception {
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        ResultActions dedicated = invite(proposalId, Map.of("handle", "mint.haru", "message", "꼭 같이 해요", "channel", "LINK"));
        String code = textAt(dedicated, "code");
        long sendId = longAt(dedicated, "sendId");
        Users applicant = consumer("mint");
        Users other = consumer("other");

        claim(code, applicant).andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("NEED_APPLICATION"))
                .andExpect(jsonPath("$.prefillAccountId").value("mint.haru"));
        claim(code, other).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_INVITE_CLAIMED"));
        mockMvc.perform(get(INVITES + code)).andExpect(jsonPath("$.state").value("CLAIMED_BY_OTHER"));
        mockMvc.perform(post("/v1/user/proposal-invites/" + code + "/claim").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isForbidden());

        applicationService.apply(applicant.getId(), application("mint.haru", code));
        ProposalSend applied = sendRepository.findById(sendId).orElseThrow();
        assertThat(applied.getStatus()).isEqualTo(ProposalSendStatus.APPLIED);
        claim(code, applicant).andExpect(jsonPath("$.outcome").value("APPLICATION_PENDING"));

        // 기한이 승인 전에 지나도 승인일 + 3일까지 늘어난다
        backdateDeadline(sendId, LocalDateTime.now().minusDays(1));
        Long applicationId = applicationRepository.findTopByUser_IdAndStatusOrderByCreatedAtDesc(applicant.getId(),
                showroomz.domain.member.creator.type.CreatorApplicationStatus.PENDING).orElseThrow().getId();
        applicationService.approve(applicationId, brand.seller().getId());

        ProposalSend bound = sendRepository.findById(sendId).orElseThrow();
        Creator created = creatorRepository.findByUser_Id(applicant.getId()).orElseThrow();
        assertThat(bound.getCreatorId()).isEqualTo(created.getId());
        assertThat(bound.getStatus()).isEqualTo(ProposalSendStatus.PENDING);
        assertThat(bound.getRecipientKey()).isEqualTo("C:" + created.getId());
        assertThat(bound.getReplyDeadlineAt())
                .isEqualTo(KstDates.endOfDay(KstDates.today(LocalDateTime.now()).plusDays(3)));
        ConnectionRequest request = requestRepository.findById(bound.getConnectionRequestId()).orElseThrow();
        assertThat(request.getOrigin()).isEqualTo(ConnectionRequestOrigin.INVITE);
        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.PENDING);
        assertThat(request.getMessage()).isEqualTo("꼭 같이 해요");
        assertThat(notificationRepository.findByDedupKey("connection-requested:" + request.getId())).isPresent();
        verify(mailService).sendOnboardingResult(anyString(), org.mockito.ArgumentMatchers.argThat(
                mail -> mail.plainBody().contains("도착한 제안\n퓨어랩 브랜드가 ")));

        String newCreatorToken = bearerToken(applicant.getUsername(), RoleType.CREATOR, applicant.getId());
        getAs("/v1/creator/connection-requests/" + request.getId(), newCreatorToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.sendId").value(sendId));
        // 같은 링크를 다시 이어받아도 같은 요청
        claim(code, applicant).andExpect(jsonPath("$.outcome").value("REQUEST_CREATED"))
                .andExpect(jsonPath("$.requestId").value(request.getId()));
    }

    @Test
    @DisplayName("반려 → 묶인 건 기한 지남(APPLICATION_REJECTED) · 링크 닫힘 · 브랜드 알림 없음")
    void rejectExpires() throws Exception {
        long proposalId = createProposal("봄 공구");
        ResultActions dedicated = invite(proposalId, Map.of("handle", "rose.day", "channel", "LINK"));
        String code = textAt(dedicated, "code");
        long sendId = longAt(dedicated, "sendId");
        Users applicant = consumer("rose");
        applicationService.apply(applicant.getId(), application("rose.day", code));
        Long applicationId = applicationRepository.findTopByUser_IdAndStatusOrderByCreatedAtDesc(applicant.getId(),
                showroomz.domain.member.creator.type.CreatorApplicationStatus.PENDING).orElseThrow().getId();

        CreatorApplicationRejectRequest reject = new CreatorApplicationRejectRequest();
        reject.setRejectReasonType(CreatorRejectionReasonType.OTHER);
        reject.setApplicantNotice("모집 분야와 맞지 않습니다.");
        applicationService.reject(applicationId, reject, brand.seller().getId());

        ProposalSend expired = sendRepository.findById(sendId).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(ProposalSendStatus.EXPIRED);
        assertThat(expired.getExpireReason()).isEqualTo(ProposalExpireReason.APPLICATION_REJECTED);
        assertThat(notificationRepository.findByDedupKey("proposal-answered:" + sendId)).isEmpty();
        mockMvc.perform(get(INVITES + code)).andExpect(jsonPath("$.state").value("CLOSED"));
        claim(code, applicant).andExpect(jsonPath("$.outcome").value("CLOSED"));

        // 반려된 사람도 살아 있는 다른 제안 링크로는 바로 다시 신청할 수 있다(AF-25 — 재신청 대기 없음)
        String again = textAt(invite(proposalId, Map.of("handle", "rose.day", "channel", "LINK")), "code");
        claim(again, applicant).andExpect(jsonPath("$.outcome").value("NEED_APPLICATION"));
    }

    @Test
    @DisplayName("이미 인플루언서 — 공용 링크 이어받기 → 연결 요청(멱등) · 이미 연결된 사람 → 대화방 카드")
    void existingCreatorClaims() throws Exception {
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        String publicCode = textAt(invite(proposalId, Map.of("channel", "LINK")), "code");

        ResultActions created = claim(publicCode, creator.getUser()).andExpect(jsonPath("$.outcome").value("REQUEST_CREATED"));
        long requestId = longAt(created, "requestId");
        claim(publicCode, creator.getUser()).andExpect(jsonPath("$.requestId").value(requestId));
        ConnectionRequest request = requestRepository.findById(requestId).orElseThrow();
        assertThat(request.getOrigin()).isEqualTo(ConnectionRequestOrigin.INVITE);
        assertThat(request.getProposalSendId()).isNotNull();

        Creator connected = creator("연결된 하루", "connected_haru");
        long threadId = connect(connected);
        claim(publicCode, connected.getUser()).andExpect(jsonPath("$.outcome").value("THREAD_CARD"))
                .andExpect(jsonPath("$.threadId").value(threadId)).andExpect(jsonPath("$.messageId").exists());
    }

    @Test
    @DisplayName("PDF — 초대판 · 보낸 건 · 스튜디오판 · 첨부 이름 · no-store · 남의 건 404")
    void pdfEndpoints() throws Exception {
        org.mockito.Mockito.doReturn("%PDF-1.4".getBytes()).when(renderer).renderDocument(anyString(), anyString());
        long proposalId = createProposal("겨울/보습 공구");
        ResultActions dedicated = invite(proposalId, Map.of("handle", "mint.haru", "channel", "PDF"));
        String code = textAt(dedicated, "code");
        long inviteSendId = longAt(dedicated, "sendId");

        getAs(PROPOSALS + "/invites/" + code + "/pdf", brandToken).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("filename*=UTF-8''")));
        getAs("/v1/seller/proposal-sends/" + inviteSendId + "/pdf", brandToken).andExpect(status().isOk());
        org.mockito.Mockito.verify(renderer, org.mockito.Mockito.atLeastOnce())
                .renderDocument(org.mockito.ArgumentMatchers.contains("studio.test/invite/" + code), eq("퓨어랩 · 겨울/보습 공구"));

        connect(creator);
        long threadSendId = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "pdf-1")).andExpect(status().isCreated()), "sendId");
        getAs("/v1/creator/proposal-sends/" + threadSendId + "/pdf", creatorToken).andExpect(status().isOk());
        Creator other = creator("다른 인플루언서", "other_inf");
        getAs("/v1/creator/proposal-sends/" + threadSendId + "/pdf", creatorTokenOf(other)).andExpect(status().isNotFound());

        org.mockito.Mockito.doThrow(new showroomz.global.error.exception.BusinessException(
                showroomz.global.error.exception.ErrorCode.CONTRACT_PDF_GENERATION_FAILED)).when(renderer).renderDocument(anyString(), anyString());
        getAs(PROPOSALS + "/invites/" + code + "/pdf", brandToken).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PROPOSAL_PDF_GENERATION_FAILED"));
    }

    // ── 도우미 ──

    private ResultActions invite(long proposalId, Map<String, Object> body) throws Exception {
        return postJson(PROPOSALS + "/" + proposalId + "/invites", brandToken, body);
    }

    private ResultActions claim(String code, Users user) throws Exception {
        String token = bearerToken(user.getUsername(), user.getRoleType(), user.getId());
        return mockMvc.perform(post("/v1/user/proposal-invites/" + code + "/claim").header(HttpHeaders.AUTHORIZATION, token));
    }

    private String textAt(ResultActions actions, String field) throws Exception {
        var node = objectMapper.readTree(actions.andReturn().getResponse().getContentAsString()).get(field);
        return node == null || node.isNull() || node.isObject() ? null : node.asText();
    }

    private Users consumer(String name) {
        LocalDateTime now = LocalDateTime.now();
        return userRepository.save(new Users("user-" + name, name, name + "@showroomz.test", "Y", null, ProviderType.LOCAL,
                RoleType.USER, now, now));
    }

    private static CreatorApplicationRequest application(String accountId, String inviteCode) {
        CreatorApplicationRequest r = new CreatorApplicationRequest();
        r.setSnsType(SnsType.INSTAGRAM);
        r.setChannelUrl("https://instagram.com/" + accountId);
        r.setAccountId(accountId);
        r.setFollowerCount(5000);
        r.setBusinessEmail(accountId.replace('.', '-') + "@showroomz.test");
        r.setAgreeTermsOfService(true);
        r.setAgreeOperationalPolicy(true);
        r.setAgreePrivacyPolicy(true);
        r.setAgreeMarketingPolicy(false);
        r.setInviteCode(inviteCode);
        return r;
    }
}
