package showroomz.api.seller.connection;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.support.BrandFixture;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 쇼룸 검색(Y-4 · ui-partner-05 B1) — 연결 요청 · 제안 보내기가 같이 쓰는 규칙. */
class SellerCreatorSearchIntegrationTest extends IntegrationTestSupport {

    private static final String SEARCH = "/v1/seller/connections/creators";

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CreatorRepository creatorRepository;
    @Autowired
    private ConnectionRepository connectionRepository;
    @Autowired
    private MessageThreadRepository messageThreadRepository;

    private BrandFixture.Brand brand;
    private String brandToken;

    @BeforeEach
    void setUp() {
        brand = fixture.createBrand("search-brand@showroomz.test", "글로우랩");
        brandToken = sellerToken(brand.seller());
    }

    @Test
    @DisplayName("2글자부터 — 1글자 · 빈 값은 400 · 앞의 @ · 띄어쓰기 · 밑줄은 글자 수에서 뺀다")
    void minimumLength() throws Exception {
        search("민").andExpect(status().isBadRequest());
        search("@민_").andExpect(status().isBadRequest());
        search(" ").andExpect(status().isBadRequest());
        mockMvc.perform(get(SEARCH).header(HttpHeaders.AUTHORIZATION, brandToken)).andExpect(status().isBadRequest());
        search("민지").andExpect(status().isOk());
    }

    @Test
    @DisplayName("띄어쓰기 · 밑줄을 빼고 쇼룸명 · 아이디 둘 다로 찾는다")
    void ignoresSpacesAndUnderscores() throws Exception {
        Creator spaced = creator("코스메 라온", "raon_beauty", 100);
        Creator byHandle = creator("다른이름", "cosme_raon_2", 50);
        creator("관계없음", "nothing_here", 900);

        assertThat(ids(search("코스메라온"))).containsExactly(spaced.getId());
        assertThat(ids(search("@cosmeraon"))).containsExactly(byHandle.getId());
        assertThat(ids(search("RAON"))).containsExactlyInAnyOrder(spaced.getId(), byHandle.getId());
    }

    @Test
    @DisplayName("이름이 똑같은 쇼룸 먼저 → 팔로워 많은 순 · 최대 20명 · 페이지 없음")
    void orderingAndLimit() throws Exception {
        Creator exact = creator("민지", "minji_exact", 10);
        List<Creator> others = new ArrayList<>();
        for (int i = 0; i < 22; i++) {
            others.add(creator("민지의쇼룸" + i, "minji_room_" + i, 1_000 + i));
        }

        JsonNode body = json(search("민지").andExpect(status().isOk()));
        List<Long> ids = new ArrayList<>();
        body.get("content").forEach(row -> ids.add(row.get("creatorId").asLong()));

        assertThat(ids).hasSize(20);
        assertThat(ids.get(0)).isEqualTo(exact.getId());
        assertThat(ids.get(1)).isEqualTo(others.get(21).getId());
        assertThat(ids.get(2)).isEqualTo(others.get(20).getId());
        assertThat(body.at("/pageInfo/hasNext").asBoolean()).isFalse();

        // page · size 를 보내도 같은 첫 20명
        JsonNode second = json(mockMvc.perform(get(SEARCH).param("keyword", "민지").param("page", "2").param("size", "5")
                .header(HttpHeaders.AUTHORIZATION, brandToken)).andExpect(status().isOk()));
        assertThat(second.get("content")).hasSize(20);
    }

    @Test
    @DisplayName("요청 중이면 보낸 시각, 연결됨이면 대화방 id · 아이디를 함께 내린다")
    void statusExtras() throws Exception {
        Creator requested = creator("요청쇼룸", "req_room", 10);
        Creator connected = creator("연결쇼룸", "conn_room", 20);
        Creator fresh = creator("새로운쇼룸", "new_room", 30);

        connectionRepository.save(Connection.requestPair(brand.market(), requested));
        Connection pair = Connection.requestPair(brand.market(), connected);
        pair.markConnected();
        connectionRepository.save(pair);
        MessageThread thread = messageThreadRepository.save(MessageThread.openFor(pair));

        search("쇼룸")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].creatorId").value(fresh.getId()))
                .andExpect(jsonPath("$.content[0].showroomAddress").value("new_room"))
                .andExpect(jsonPath("$.content[0].connectionStatus").doesNotExist())
                .andExpect(jsonPath("$.content[0].requestedAt").doesNotExist())
                .andExpect(jsonPath("$.content[0].threadId").doesNotExist())
                .andExpect(jsonPath("$.content[1].creatorId").value(connected.getId()))
                .andExpect(jsonPath("$.content[1].connectionStatus").value("CONNECTED"))
                .andExpect(jsonPath("$.content[1].threadId").value(thread.getId()))
                .andExpect(jsonPath("$.content[1].requestedAt").doesNotExist())
                .andExpect(jsonPath("$.content[2].creatorId").value(requested.getId()))
                .andExpect(jsonPath("$.content[2].connectionStatus").value("REQUESTED"))
                .andExpect(jsonPath("$.content[2].requestedAt").exists())
                .andExpect(jsonPath("$.content[2].threadId").doesNotExist());
    }

    private ResultActions search(String keyword) throws Exception {
        return mockMvc.perform(get(SEARCH).param("keyword", keyword).header(HttpHeaders.AUTHORIZATION, brandToken));
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private List<Long> ids(ResultActions actions) throws Exception {
        List<Long> ids = new ArrayList<>();
        json(actions.andExpect(status().isOk())).get("content").forEach(row -> ids.add(row.get("creatorId").asLong()));
        return ids;
    }

    private Creator creator(String showroomName, String handle, int followers) {
        LocalDateTime now = LocalDateTime.now();
        Users owner = userRepository.save(new Users(
                "creator-" + handle, showroomName, handle + "@showroomz.test", "Y", null,
                ProviderType.LOCAL, RoleType.CREATOR, now, now));
        return creatorRepository.save(Creator.builder()
                .user(owner)
                .snsType(SnsType.INSTAGRAM)
                .channelUrl("https://instagram.com/" + handle)
                .accountId(handle)
                .followerCount(followers)
                .businessEmail(handle + "-biz@showroomz.test")
                .showroomName(showroomName)
                .showroomAddress(handle)
                .build());
    }
}
