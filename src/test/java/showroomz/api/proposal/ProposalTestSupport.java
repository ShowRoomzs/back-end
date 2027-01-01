package showroomz.api.proposal;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.category.entity.Category;
import showroomz.domain.category.repository.CategoryRepository;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.domain.product.type.ProductDisplayStatus;
import showroomz.support.BrandFixture;
import showroomz.support.ContractOptions;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** 제안서 통합 테스트 공용 — 브랜드 · 진열 상품 · 인플루언서 · 폼 · 호출 도우미. */
public abstract class ProposalTestSupport extends IntegrationTestSupport {

    protected static final String PROPOSALS = "/v1/seller/proposals";
    /** 두 상품을 담은 제안서의 이름 — 인플루언서에게는 제목 대신 이것만 보인다. */
    protected static final String NAME = "수분 크림 60ml 외 1종 공구 제안";

    @Autowired protected UserRepository userRepository;
    @Autowired protected CreatorRepository creatorRepository;
    @Autowired protected ConnectionRepository connectionRepository;
    @Autowired protected ProductRepository productRepository;
    @Autowired protected ProductVariantRepository productVariantRepository;
    @Autowired protected CategoryRepository categoryRepository;
    @Autowired protected MessageThreadService messageThreadService;
    @Autowired protected EntityManager entityManager;

    protected BrandFixture.Brand brand;
    protected String brandToken;
    protected Product cream;
    protected Product toner;
    protected Creator creator;
    protected String creatorToken;

    @BeforeEach
    void setUpProposalBase() {
        brand = fixture.createBrand("proposal-brand@showroomz.test", "퓨어랩");
        brandToken = sellerToken(brand.seller());
        cream = product("수분 크림 60ml", 28000);
        toner = product("진정 토너 200ml", 19000);
        creator = creator("뷰티 소연", "beauty_soyeon");
        creatorToken = creatorTokenOf(creator);
    }

    protected String creatorTokenOf(Creator c) {
        return bearerToken(c.getUser().getUsername(), RoleType.CREATOR, c.getUser().getId());
    }

    protected Product product(String name, int regularPrice) {
        Category category = new Category();
        category.setName("뷰티 " + name);
        categoryRepository.save(category);
        Product product = new Product();
        product.setMarket(brand.market());
        product.setCategory(category);
        product.setName(name);
        product.setRegularPrice(regularPrice);
        product.setSalePrice(regularPrice);
        product.setDisplayStatus(ProductDisplayStatus.DISPLAY);
        Product saved = productRepository.save(product);
        ContractOptions.defaultVariant(productVariantRepository, saved, 500);
        return saved;
    }

    protected Creator creator(String showroomName, String handle) {
        LocalDateTime now = LocalDateTime.now();
        Users owner = userRepository.save(new Users("creator-" + handle, showroomName, handle + "@showroomz.test", "Y", null,
                ProviderType.LOCAL, RoleType.CREATOR, now, now));
        return creatorRepository.save(Creator.builder().user(owner).snsType(SnsType.INSTAGRAM)
                .channelUrl("https://instagram.com/" + handle).accountId(handle).followerCount(1000)
                .businessEmail(handle + "-biz@showroomz.test").showroomName(showroomName).showroomAddress(handle).build());
    }

    /** 연결된 쌍 + 대화방. */
    protected Long connect(Creator c) {
        return inTransaction(() -> {
            Connection connection = Connection.requestPair(marketRepository.findById(brand.marketId()).orElseThrow(),
                    creatorRepository.findById(c.getId()).orElseThrow());
            connection.markConnected();
            connectionRepository.save(connection);
            return messageThreadService.activateThread(connection).getId();
        });
    }

    /** 상품 한 줄 — 모든 옵션에 같은 리워드. */
    protected Map<String, Object> item(Product product, int groupBuyPrice, Integer unitReward, String introduction) {
        Map<String, Object> item = new HashMap<>();
        item.put("productId", product.getProductId());
        item.put("groupBuyPrice", groupBuyPrice);
        item.put("introduction", introduction);
        item.put("options", ContractOptions.variantsOf(productVariantRepository, product).stream()
                .map(v -> option(v.getVariantId(), unitReward)).toList());
        return item;
    }

    protected static Map<String, Object> option(Long variantId, Integer unitReward) {
        Map<String, Object> option = new HashMap<>();
        option.put("variantId", variantId);
        option.put("unitReward", unitReward);
        return option;
    }

    /** 저장 검증을 통과하는 폼(쇼룸 판매 · 샘플 없음) — 이름은 {@link #NAME}. */
    protected Map<String, Object> form(String title) {
        Map<String, Object> f = new HashMap<>();
        f.put("title", title);
        f.put("replyDays", 14);
        f.put("contactName", "김민지");
        f.put("contactEmail", "md@purelab.co.kr");
        f.put("contactPhoneVisible", false);
        f.put("items", List.of(
                item(cream, 22400, 3360, "세라마이드 5종 보습 크림\n피부 자극 테스트 완료"),
                item(toner, 15200, 1820, null)));
        f.put("priceNegotiable", true);
        f.put("periodText", "1월 셋째 주부터 7일");
        f.put("periodNegotiable", true);
        f.put("saleMethod", "SHOWROOM");
        f.put("sampleType", "NONE");
        return f;
    }

    protected long createProposal(String title) throws Exception {
        return createProposal(form(title));
    }

    protected long createProposal(Map<String, Object> form) throws Exception {
        String body = mockMvc.perform(post(PROPOSALS).header(HttpHeaders.AUTHORIZATION, brandToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(form)))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("proposalId").asLong();
    }

    /** 회신 기한 「링크를 닫을 때까지」. */
    protected Map<String, Object> untilClosedForm(String title) {
        Map<String, Object> f = form(title);
        f.put("replyDeadlineType", "UNTIL_LINK_CLOSED");
        f.remove("replyDays");
        return f;
    }

    protected Map<String, Object> externalLinkForm(String title) {
        Map<String, Object> f = form(title);
        f.put("saleMethod", "EXTERNAL_LINK");
        return f;
    }

    protected ResultActions postJson(String url, String token, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    protected ResultActions putJson(String url, String token, Object body) throws Exception {
        return mockMvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    protected ResultActions getAs(String url, String token) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, token));
    }

    protected long longAt(ResultActions actions, String field) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString()).get(field).asLong();
    }

    /** 회신 기한을 과거로 — 배치 · 응답의 기한 판정을 시험한다. */
    protected void backdateDeadline(long sendId, LocalDateTime deadline) {
        transactionTemplate.executeWithoutResult(s -> {
            entityManager.createQuery("UPDATE ProposalSend p SET p.replyDeadlineAt = :d WHERE p.id = :id")
                    .setParameter("d", deadline).setParameter("id", sendId).executeUpdate();
            entityManager.createQuery("UPDATE ConnectionRequest r SET r.replyDeadlineAt = :d WHERE r.proposalSendId = :id")
                    .setParameter("d", deadline).setParameter("id", sendId).executeUpdate();
        });
    }
}
