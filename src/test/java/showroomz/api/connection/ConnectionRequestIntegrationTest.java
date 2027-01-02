package showroomz.api.connection;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.repository.ConnectionRequestAttachmentRepository;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.notification.entity.Notification;
import showroomz.domain.notification.repository.NotificationRepository;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.support.BrandFixture;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 연결 요청 건 단위(61 설계서 P0) — 보내기 · 요청함 · 수락(첫 카드) · 거절 · 취소 · 첨부 · 옛 경로 별칭 · 브랜드 탈퇴 정리. */
class ConnectionRequestIntegrationTest extends IntegrationTestSupport {

    private static final String SELLER = "/v1/seller/connection-requests";
    private static final String CREATOR = "/v1/creator/connection-requests";

    @Autowired private UserRepository userRepository;
    @Autowired private CreatorRepository creatorRepository;
    @Autowired private ConnectionRepository connectionRepository;
    @Autowired private ConnectionRequestRepository requestRepository;
    @Autowired private ConnectionRequestAttachmentRepository attachmentRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private ConnectionRequestService connectionRequestService;

    private BrandFixture.Brand brand;
    private String brandToken;
    private Creator creator;
    private String creatorToken;

    @BeforeEach
    void setUp() {
        brand = fixture.createBrand("req-brand@showroomz.test", "퓨어랩");
        brandToken = sellerToken(brand.seller());
        creator = creator("뷰티 소연", "beauty_soyeon");
        creatorToken = bearerToken(creator.getUser().getUsername(), RoleType.CREATOR, creator.getUser().getId());
    }

    @Test
    @DisplayName("보내기 → 양쪽 요청함 · 요약 숫자 · 스튜디오 알림(대상 = 요청 id) → 수락하면 연결 · 대화방 첫 카드 · 브랜드 알림")
    void requestAndAccept() throws Exception {
        long requestId = create(Map.of("creatorId", creator.getId(), "message", "  겨울 보습 라인 같이 해요  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.connectionId").exists())
                .andReturn().getResponse().getContentAsString().transform(this::requestIdOf);

        mockMvc.perform(get(SELLER).header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].requestId").value(requestId))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].creator.showroomAddress").value("beauty_soyeon"));
        mockMvc.perform(get("/v1/seller/connections/summary").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(jsonPath("$.pendingSentRequests").value(1));
        mockMvc.perform(get(CREATOR).header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(jsonPath("$.content[0].requestId").value(requestId))
                .andExpect(jsonPath("$.content[0].brand.name").value("퓨어랩"));
        mockMvc.perform(get(CREATOR + "/" + requestId).header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("겨울 보습 라인 같이 해요"))
                .andExpect(jsonPath("$.actions.canAccept").value(true))
                .andExpect(jsonPath("$.actions.canAcceptWithProposal").value(false));

        Notification requested = notificationRepository.findByDedupKey("connection-requested:" + requestId).orElseThrow();
        assertThat(requested.getTargetType()).isEqualTo(NotificationTargetType.CONNECTION_REQUESTS);
        assertThat(requested.getTargetId()).isEqualTo(requestId);
        assertThat(requested.getTitle()).isEqualTo("퓨어랩이 연결을 요청했어요");

        // 붙은 제안서가 없으면 함께 수락은 400
        accept(requestId, true).andExpect(status().isBadRequest());
        String body = accept(requestId, false).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long threadId = objectMapper.readTree(body).get("threadId").asLong();

        mockMvc.perform(get("/v1/seller/threads/" + threadId + "/messages").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("CONNECTION_REQUEST_ACCEPTED").contains("겨울 보습 라인 같이 해요"));
        mockMvc.perform(get(SELLER + "/" + requestId).header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.threadId").value(threadId))
                .andExpect(jsonPath("$.canCancel").value(false))
                .andExpect(jsonPath("$.canRequestAgain").value(false));
        assertThat(pairStatus()).isEqualTo(ConnectionStatus.CONNECTED);

        Notification accepted = notificationRepository.findByDedupKey("connection-answered:" + requestId).orElseThrow();
        assertThat(accepted.getTitle()).isEqualTo("뷰티 소연이 연결을 수락했어요");
        assertThat(accepted.getTargetId()).isEqualTo(threadId);

        // 연결된 뒤 다시 요청 → 409 · 두 번 수락 → 409
        create(Map.of("creatorId", creator.getId()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONNECTION_ALREADY_CONNECTED"));
        accept(requestId, false)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONNECTION_REQUEST_NOT_PENDING"));
    }

    @Test
    @DisplayName("기다리는 중에 또 보내면 409 · 메시지 200자 초과는 400")
    void duplicateAndMessageLength() throws Exception {
        create(Map.of("creatorId", creator.getId())).andExpect(status().isCreated());
        create(Map.of("creatorId", creator.getId()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONNECTION_ALREADY_EXISTS"));

        Creator other = creator("다른 쇼룸", "other_room");
        create(Map.of("creatorId", other.getId(), "message", "가".repeat(201))).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("거절 → 브랜드 처리함 · 알림은 보낸 요청 그 줄로 · 다시 요청하면 새 행(이전 거절은 처리함에 남음)")
    void rejectAndRequestAgain() throws Exception {
        long first = requestIdOf(create(Map.of("creatorId", creator.getId())).andReturn().getResponse().getContentAsString());
        mockMvc.perform(post(CREATOR + "/" + first + "/reject").header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(status().isNoContent());

        Notification rejected = notificationRepository.findByDedupKey("connection-answered:" + first).orElseThrow();
        assertThat(rejected.getTargetType()).isEqualTo(NotificationTargetType.CONNECTION_REQUESTS);
        assertThat(rejected.getTargetId()).isEqualTo(first);
        mockMvc.perform(get(SELLER + "/" + first).header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.canRequestAgain").value(true));
        // 쇼룸 검색 — 거절된 뒤에는 거절 시각, 다시 보내면 그 요청 id(12-26 요청 3-5)
        searchCreator().andExpect(jsonPath("$.content[0].lastRejectedAt").isNotEmpty())
                .andExpect(jsonPath("$.content[0].requestId").doesNotExist());

        long second = requestIdOf(create(Map.of("creatorId", creator.getId()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(second).isNotEqualTo(first);
        searchCreator().andExpect(jsonPath("$.content[0].requestId").value(second))
                .andExpect(jsonPath("$.content[0].lastRejectedAt").doesNotExist());
        mockMvc.perform(get(SELLER).param("box", "PROCESSED").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(jsonPath("$.content[0].requestId").value(first))
                .andExpect(jsonPath("$.content[0].status").value("REJECTED"));
        assertThat(pairStatus()).isEqualTo(ConnectionStatus.REQUESTED);
    }

    private org.springframework.test.web.servlet.ResultActions searchCreator() throws Exception {
        return mockMvc.perform(get("/v1/seller/connections/creators").param("keyword", creator.getShowroomName())
                .header(HttpHeaders.AUTHORIZATION, brandToken)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].creatorId").value(creator.getId()));
    }

    @Test
    @DisplayName("브랜드 취소 → 쌍 CLOSED · 스튜디오 목록에서 사라지고 상세는 410 · 다시 요청할 수 있다")
    void cancel() throws Exception {
        long requestId = requestIdOf(create(Map.of("creatorId", creator.getId())).andReturn().getResponse().getContentAsString());

        mockMvc.perform(post(SELLER + "/" + requestId + "/cancel").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.canRequestAgain").value(true));
        assertThat(pairStatus()).isEqualTo(ConnectionStatus.CLOSED);

        mockMvc.perform(get(CREATOR).param("box", "PROCESSED").header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(get(CREATOR + "/" + requestId).header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(status().isGone()).andExpect(jsonPath("$.code").value("CONNECTION_REQUEST_CANCELED"));
        accept(requestId, false).andExpect(status().isGone());
        mockMvc.perform(post(SELLER + "/" + requestId + "/cancel").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isConflict());

        create(Map.of("creatorId", creator.getId())).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("남의 요청은 404 — 다른 브랜드 · 다른 쇼룸")
    void ownership() throws Exception {
        long requestId = requestIdOf(create(Map.of("creatorId", creator.getId())).andReturn().getResponse().getContentAsString());
        BrandFixture.Brand other = fixture.createBrand("req-other@showroomz.test", "다른브랜드");
        mockMvc.perform(get(SELLER + "/" + requestId).header(HttpHeaders.AUTHORIZATION, sellerToken(other.seller())))
                .andExpect(status().isNotFound());
        Creator stranger = creator("남의 쇼룸", "stranger_room");
        mockMvc.perform(get(CREATOR + "/" + requestId)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(stranger.getUser().getUsername(), RoleType.CREATOR,
                                stranger.getUser().getId())))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("첨부 — 확인된 내 첨부만 3개까지 붙고 · 받은 쪽이 내려받는다 · 취소되면 스튜디오는 못 받는다")
    void attachments() throws Exception {
        ConnectionRequestAttachment pdf = uploaded(brand.market().getId(), "브랜드소개서.pdf");
        ConnectionRequestAttachment pending = attachmentRepository.save(ConnectionRequestAttachment.pending(
                brand.market().getId(), "connection-requests/x/p.pdf", "p.pdf", "pdf", "application/pdf", 10));

        create(Map.of("creatorId", creator.getId(), "attachmentIds", List.of(pending.getId())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ATTACHMENT_NOT_UPLOADED"));
        BrandFixture.Brand other = fixture.createBrand("req-att-other@showroomz.test", "남의브랜드");
        ConnectionRequestAttachment foreign = uploaded(other.market().getId(), "남의것.pdf");
        create(Map.of("creatorId", creator.getId(), "attachmentIds", List.of(foreign.getId())))
                .andExpect(status().isForbidden());
        create(Map.of("creatorId", creator.getId(), "attachmentIds", List.of(1L, 2L, 3L, 4L)))
                .andExpect(status().isBadRequest());

        long requestId = requestIdOf(create(Map.of("creatorId", creator.getId(), "attachmentIds", List.of(pdf.getId())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        mockMvc.perform(get(CREATOR + "/" + requestId).header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(jsonPath("$.attachments[0].attachmentId").value(pdf.getId()))
                .andExpect(jsonPath("$.attachments[0].name").value("브랜드소개서.pdf"));
        mockMvc.perform(get(CREATOR + "/attachments/" + pdf.getId() + "/download").header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.downloadUrl").exists())
                .andExpect(jsonPath("$.originalName").value("브랜드소개서.pdf"));

        mockMvc.perform(post(SELLER + "/" + requestId + "/cancel").header(HttpHeaders.AUTHORIZATION, brandToken));
        mockMvc.perform(get(CREATOR + "/attachments/" + pdf.getId() + "/download").header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(SELLER + "/attachments/" + pdf.getId() + "/download").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("첨부 presign — PDF · JPG · PNG · 20MB 밖은 400 · 안이면 PENDING 행과 업로드 URL")
    void presignRules() throws Exception {
        presign("소개.pdf", "application/pdf", 1024).andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadUrl").exists()).andExpect(jsonPath("$.requiredContentType").value("application/pdf"));
        presign("소개.hwp", "application/x-hwp", 1024).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONNECTION_REQUEST_ATTACHMENT_INVALID"));
        presign("소개.png", "application/pdf", 1024).andExpect(status().isBadRequest());
        presign("사진.jpeg", "image/jpeg", 20L * 1024 * 1024).andExpect(status().isOk());
        presign("사진.jpg", "image/jpeg", 20L * 1024 * 1024 + 1).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("옛 경로 — POST /v1/seller/connections 로 보낸 요청도 새 표에 쌓이고, 쌍 id 로 수락하면 그 요청이 수락된다")
    void legacyAliases() throws Exception {
        String body = mockMvc.perform(post("/v1/seller/connections").header(HttpHeaders.AUTHORIZATION, brandToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("creatorId", creator.getId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long connectionId = objectMapper.readTree(body).get("connectionId").asLong();
        ConnectionRequest pending = requestRepository.findPendingByConnectionId(connectionId).orElseThrow();

        mockMvc.perform(post("/v1/creator/connections/" + connectionId + "/accept").header(HttpHeaders.AUTHORIZATION, creatorToken))
                .andExpect(status().isNoContent());
        assertThat(requestRepository.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(ConnectionRequestStatus.ACCEPTED);
        assertThat(pairStatus()).isEqualTo(ConnectionStatus.CONNECTED);
    }

    @Test
    @DisplayName("브랜드 탈퇴 정리 — 기다리는 요청은 취소 · 쌍은 마감(예전엔 요청 중 쌍이 남았다)")
    void brandWithdrawalCancelsPending() throws Exception {
        long requestId = requestIdOf(create(Map.of("creatorId", creator.getId())).andReturn().getResponse().getContentAsString());

        int canceled = inTransaction(() -> connectionRequestService.cancelAllForWithdrawnMarket(brand.market().getId(),
                LocalDateTime.now()));

        assertThat(canceled).isEqualTo(1);
        assertThat(requestRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(ConnectionRequestStatus.CANCELED);
        assertThat(pairStatus()).isEqualTo(ConnectionStatus.CLOSED);
    }

    @Test
    @DisplayName("인플루언서 탈퇴 정리 — 기다리는 요청은 기한 지남으로 끝난다")
    void creatorWithdrawalExpiresPending() throws Exception {
        long requestId = requestIdOf(create(Map.of("creatorId", creator.getId())).andReturn().getResponse().getContentAsString());

        inTransaction(() -> connectionRequestService.expireAllForWithdrawnCreator(creator.getId(), LocalDateTime.now()));

        assertThat(requestRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(ConnectionRequestStatus.EXPIRED);
    }

    private ResultActions create(Map<String, ?> body) throws Exception {
        return mockMvc.perform(post(SELLER).header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions accept(long requestId, boolean withProposal) throws Exception {
        return mockMvc.perform(post(CREATOR + "/" + requestId + "/accept").header(HttpHeaders.AUTHORIZATION, creatorToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("acceptProposal", withProposal))));
    }

    private ResultActions presign(String name, String type, long size) throws Exception {
        return mockMvc.perform(post(SELLER + "/attachments/presign").header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("fileName", name, "contentType", type, "sizeBytes", size))));
    }

    private long requestIdOf(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            return node.get("requestId").asLong();
        } catch (Exception e) {
            throw new IllegalStateException(json, e);
        }
    }

    private ConnectionStatus pairStatus() {
        return inTransaction(() -> connectionRepository.findAll().stream()
                .filter(Connection::isPair)
                .filter(c -> c.getCreator().getId().equals(creator.getId()) && c.getMarket().getId().equals(brand.market().getId()))
                .findFirst().orElseThrow().getStatus());
    }

    private ConnectionRequestAttachment uploaded(Long marketId, String name) {
        ConnectionRequestAttachment a = ConnectionRequestAttachment.pending(marketId, "connection-requests/" + marketId + "/x/" + name,
                name, "pdf", "application/pdf", 2048);
        a.markUploaded(2048, "application/pdf", LocalDateTime.now());
        return attachmentRepository.save(a);
    }

    private Creator creator(String showroomName, String handle) {
        LocalDateTime now = LocalDateTime.now();
        Users owner = userRepository.save(new Users("creator-" + handle, showroomName, handle + "@showroomz.test", "Y", null,
                ProviderType.LOCAL, RoleType.CREATOR, now, now));
        return creatorRepository.save(Creator.builder().user(owner).snsType(SnsType.INSTAGRAM)
                .channelUrl("https://instagram.com/" + handle).accountId(handle).followerCount(1000)
                .businessEmail(handle + "-biz@showroomz.test").showroomName(showroomName).showroomAddress(handle).build());
    }
}
