package showroomz.api.proposal;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 스튜디오 홈 할 일 「제안 답하기」 · 연결 요청 카드의 제안서 기한(61 설계서 P6 · 10-2). */
class ProposalHomeTodoIntegrationTest extends ProposalTestSupport {

    private static final String HOME = "/v1/creator/home";

    @Test
    @DisplayName("대화방으로 받은 기다리는 제안 → PROPOSAL_RESPOND(기한 · 대화방 · 그 카드) · 답하면 사라짐 · 제안서가 붙은 연결 요청은 기한 칩")
    void proposalRespondTodo() throws Exception {
        long threadId = connect(creator);
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        long sendId = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "home-1")).andExpect(status().isCreated()), "sendId");

        JsonNode todo = todo("PROPOSAL_RESPOND");
        assertThat(todo).isNotNull();
        assertThat(todo.get("title").asText()).isEqualTo("제안 답하기 · 겨울 보습 라인 공구 제안");
        assertThat(todo.get("dueLabel").asText()).startsWith("회신 기한 ");
        assertThat(todo.at("/target/type").asText()).isEqualTo("THREAD");
        assertThat(todo.at("/target/id").asLong()).isEqualTo(threadId);
        assertThat(todo.at("/extra/proposalSendId").asLong()).isEqualTo(sendId);
        assertThat(todo.at("/extra/messageId").isNull()).isFalse();
        assertThat(todo.at("/extra/brandName").asText()).isEqualTo("퓨어랩");

        postJson("/v1/creator/proposal-sends/" + sendId + "/reject", creatorToken, Map.of()).andExpect(status().isOk());
        assertThat(todo("PROPOSAL_RESPOND")).isNull();

        // 아직 연결 안 된 브랜드가 제안서를 붙여 연결 요청 → 연결 요청 카드에 기한 칩 · 맨 아래 그대로
        var other = fixture.createBrand("home-brand@showroomz.test", "데일리랩");
        String otherToken = sellerToken(other.seller());
        long otherProposal = longAt(postJson(PROPOSALS, otherToken, otherForm()).andExpect(status().isCreated()), "proposalId");
        postJson("/v1/seller/connection-requests", otherToken, Map.of("creatorId", creator.getId(), "proposalId", otherProposal))
                .andExpect(status().isCreated());
        JsonNode requests = todo("CONNECTION_REQUESTS");
        assertThat(requests).isNotNull();
        assertThat(requests.get("dueAt").isNull()).isTrue();
        assertThat(requests.get("dueLabel").asText()).startsWith("회신 기한 ");
        assertThat(requests.at("/extra/withProposalCount").asInt()).isEqualTo(1);
        List<String> kinds = kinds();
        assertThat(kinds.get(kinds.size() - 1)).isEqualTo("CONNECTION_REQUESTS");
    }

    private Map<String, Object> otherForm() {
        // 제안서에는 그 브랜드의 진열 상품만 담을 수 있다 — 같은 폼에 데일리랩 상품을 넣는다
        Map<String, Object> f = form("데일리랩 제안");
        var otherMarket = marketRepository.findAll().stream().filter(m -> "데일리랩".equals(m.getMarketName())).findFirst().orElseThrow();
        var product = new showroomz.domain.product.entity.Product();
        var category = new showroomz.domain.category.entity.Category();
        category.setName("데일리 카테고리");
        categoryRepository.save(category);
        product.setMarket(otherMarket);
        product.setCategory(category);
        product.setName("데일리 크림");
        product.setRegularPrice(30000);
        product.setSalePrice(30000);
        product.setDisplayStatus(showroomz.domain.product.type.ProductDisplayStatus.DISPLAY);
        var saved = productRepository.save(product);
        showroomz.support.ContractOptions.defaultVariant(productVariantRepository, saved, 100);
        f.put("items", List.of(Map.of("productId", saved.getProductId(), "groupBuyPrice", 24000, "rewardRate", 10.0)));
        return f;
    }

    private JsonNode todo(String kind) throws Exception {
        for (JsonNode t : todos()) {
            if (kind.equals(t.get("kind").asText())) {
                return t;
            }
        }
        return null;
    }

    private List<String> kinds() throws Exception {
        List<String> kinds = new ArrayList<>();
        todos().forEach(t -> kinds.add(t.get("kind").asText()));
        return kinds;
    }

    private JsonNode todos() throws Exception {
        String body = getAs(HOME, creatorToken).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("todos");
    }
}
