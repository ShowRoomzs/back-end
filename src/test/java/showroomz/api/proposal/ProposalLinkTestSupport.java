package showroomz.api.proposal;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.creator.auth.DTO.CreatorApplicationRequest;
import showroomz.api.creator.auth.service.CreatorApplicationService;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.notification.entity.Notification;
import showroomz.domain.notification.repository.NotificationRepository;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 제안 링크(69 계획 3 · 4단계) 테스트 공용 — 복사 · 열기 · 답하기 · 가입 신청. */
public abstract class ProposalLinkTestSupport extends ProposalTestSupport {

    protected static final String INVITES = "/v1/common/proposal-invites/";
    protected static final String COOKIE = "showroomz_pv";
    protected static final String BROWSER = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Instagram 300.0";

    @Autowired protected ProposalSendRepository sendRepository;
    @Autowired protected ConnectionRequestRepository requestRepository;
    @Autowired protected NotificationRepository notificationRepository;
    @Autowired protected CreatorApplicationService applicationService;
    @Autowired protected CreatorApplicationRepository applicationRepository;
    @Autowired protected JdbcTemplate jdbc;

    protected ResultActions copy(long proposalId) throws Exception {
        return postJson(PROPOSALS + "/" + proposalId + "/invites", brandToken, Map.of());
    }

    protected String copyCode(long proposalId) throws Exception {
        return json(copy(proposalId).andExpect(status().isOk())).get("code").asText();
    }

    protected ResultActions closeLink(long proposalId) throws Exception {
        return postJson(PROPOSALS + "/" + proposalId + "/public-link/close", brandToken, Map.of());
    }

    /** 브라우저에서 링크 열기 — {@code visitor} 는 앞서 받은 쿠키(없으면 새 브라우저). */
    protected ResultActions open(String code, String visitor) throws Exception {
        return mockMvc.perform(withVisitor(get(INVITES + code), visitor));
    }

    protected ResultActions decline(String code, String visitor) throws Exception {
        return mockMvc.perform(withVisitor(post(INVITES + code + "/decline"), visitor));
    }

    protected ResultActions leaveContact(String code, String visitor, Map<String, Object> body) throws Exception {
        return mockMvc.perform(withVisitor(post(INVITES + code + "/contact"), visitor)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    protected ResultActions claim(String code, Users user, String visitor) throws Exception {
        return mockMvc.perform(withVisitor(post("/v1/user/proposal-invites/" + code + "/claim"), visitor)
                .header(HttpHeaders.AUTHORIZATION, tokenOf(user)));
    }

    protected ResultActions claimSeen(String code, Users user, long snapshotId) throws Exception {
        return postJson("/v1/user/proposal-invites/" + code + "/claim", tokenOf(user), Map.of("snapshotId", snapshotId));
    }

    protected ResultActions claim(String code, Users user) throws Exception {
        return claim(code, user, null);
    }

    protected String tokenOf(Users user) {
        return bearerToken(user.getUsername(), user.getRoleType(), user.getId());
    }

    protected static MockHttpServletRequestBuilder withVisitor(MockHttpServletRequestBuilder request, String visitor) {
        request.header(HttpHeaders.USER_AGENT, BROWSER);
        return visitor == null ? request : request.cookie(new Cookie(COOKIE, visitor));
    }

    protected static String visitorOf(ResultActions actions) {
        Cookie cookie = actions.andReturn().getResponse().getCookie(COOKIE);
        return cookie == null ? null : cookie.getValue();
    }

    protected JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    protected JsonNode detail(long proposalId) throws Exception {
        return json(getAs(PROPOSALS + "/" + proposalId, brandToken).andExpect(status().isOk()));
    }

    protected List<Notification> notifications(NotificationType type) {
        return notificationRepository.findAll().stream().filter(n -> n.getType() == type).toList();
    }

    protected ProposalSend send(long sendId) {
        return sendRepository.findById(sendId).orElseThrow();
    }

    protected Users consumer(String name) {
        LocalDateTime now = LocalDateTime.now();
        return userRepository.save(new Users("user-" + name, name, name + "@showroomz.test", "Y", null, ProviderType.LOCAL,
                RoleType.USER, now, now));
    }

    protected Long pendingApplicationId(Users applicant) {
        return applicationRepository.findTopByUser_IdAndStatusOrderByCreatedAtDesc(applicant.getId(), CreatorApplicationStatus.PENDING)
                .orElseThrow().getId();
    }

    protected void approve(Users applicant) {
        applicationService.approve(pendingApplicationId(applicant), brand.seller().getId());
    }

    protected static CreatorApplicationRequest application(String accountId, String inviteCode) {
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

    /** 1230 이전에 아이디로 보낸 건 + 전용 링크. */
    protected long legacyDedicated(long proposalId, String code, String handle, String status, LocalDateTime deadline) throws Exception {
        copyCode(proposalId); // 사본을 만든다
        Long snapshotId = jdbc.queryForObject("SELECT MAX(snapshot_id) FROM proposal_snapshot WHERE proposal_id = ?", Long.class, proposalId);
        jdbc.update("INSERT INTO proposal_send (proposal_id, market_id, snapshot_id, recipient_handle, recipient_key, channel, status, "
                        + "reply_deadline_at, reply_until_closed, sent_at, last_sent_at, created_at, modified_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'LINK', ?, ?, FALSE, NOW(), NOW(), NOW(), NOW())",
                proposalId, brand.marketId(), snapshotId, handle, "H:" + handle, status, deadline);
        Long sendId = jdbc.queryForObject("SELECT MAX(send_id) FROM proposal_send", Long.class);
        jdbc.update("INSERT INTO proposal_invite_link (code, proposal_id, snapshot_id, market_id, kind, send_id, reply_deadline_at, status, "
                        + "created_at, modified_at) VALUES (?, ?, ?, ?, 'DEDICATED', ?, ?, 'OPEN', NOW(), NOW())",
                code, proposalId, snapshotId, brand.marketId(), sendId, deadline);
        return sendId;
    }
}
