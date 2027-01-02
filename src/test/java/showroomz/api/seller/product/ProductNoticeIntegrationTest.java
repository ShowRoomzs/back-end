package showroomz.api.seller.product;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.category.entity.Category;
import showroomz.domain.category.repository.CategoryRepository;
import showroomz.domain.product.type.ProductNoticeExtraRule;
import showroomz.domain.product.type.ProductNoticeType;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1220 6단계 — 카테고리 대 · 중 · 소와 고시 양식 22종(수정요청 AE · 64 설계서). */
@DisplayName("[통합] 1220 6단계 — 카테고리 · 고시 양식")
class ProductNoticeIntegrationTest extends SettlementTestSupport {

    private static final String PRODUCTS = "/v1/seller/products";

    @Autowired private CategoryRepository categories;

    private Category knitwear;
    private Category serumLeaf;
    private Category kids;
    private Category legacy;
    private Category middle;

    @BeforeEach
    void setUpCategories() {
        middle = category("여성 의류", null, null, false);
        knitwear = category("니트", middle, ProductNoticeType.CLOTHING, false);
        serumLeaf = category("세럼", category("스킨케어", null, null, false), ProductNoticeType.COSMETICS, false);
        kids = category("아동복", category("아동 의류", null, null, false), ProductNoticeType.CLOTHING, false);
        kids.setNoticeExtraRule(ProductNoticeExtraRule.KC_REQUIRED);
        kids = categories.save(kids);
        legacy = category("옛 화장품", null, null, true);
    }

    private Category category(String name, Category parent, ProductNoticeType type, boolean old) {
        Category c = new Category();
        c.setName(name);
        c.setOrder(1);
        c.setParent(parent);
        c.setDefaultNoticeType(type);
        c.setLegacy(old);
        return categories.save(c);
    }

    private static Map<String, String> notice(ProductNoticeType type, ProductNoticeExtraRule rule) {
        Map<String, String> values = new HashMap<>();
        type.fieldsFor(rule).stream().filter(f -> f.required()).forEach(f -> values.put(f.key(), f.label() + " 값"));
        return values;
    }

    private ResultActions create(Category category, ProductNoticeType type, Map<String, String> notice) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("categoryId", category.getCategoryId(), "name", "새 상품", "regularPrice", 20_000));
        if (type != null) {
            body.put("noticeType", type.name());
        }
        if (notice != null) {
            body.put("productNotice", notice);
        }
        return sellerPost(PRODUCTS, body);
    }

    private long created(ResultActions result) throws Exception {
        return json(result.andExpect(status().isCreated())).at("/productId").asLong();
    }

    private ResultActions update(long productId, Object body) throws Exception {
        return mockMvc.perform(put(PRODUCTS + "/" + productId).header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private JsonNode productDetail(long productId) throws Exception {
        return json(sellerGet(PRODUCTS + "/" + productId).andExpect(status().isOk()));
    }

    @Test
    @DisplayName("소분류 기본 양식이 바로 적용되고, 칸은 이름이 붙어 양식 순서대로 나온다 · 반품 제한은 화장품만 기본 켬")
    void defaultForm() throws Exception {
        JsonNode cloth = productDetail(created(create(knitwear, null, notice(ProductNoticeType.CLOTHING, null))));
        assertThat(cloth.at("/noticeType").asText()).isEqualTo("CLOTHING");
        assertThat(cloth.at("/noticeTypeOverridden").asBoolean()).isFalse();
        assertThat(cloth.at("/categoryPath").toString()).isEqualTo("[\"여성 의류\",\"니트\"]");
        assertThat(cloth.at("/productNoticeItems")).hasSize(9);
        assertThat(cloth.at("/productNoticeItems/0/label").asText()).isEqualTo("제품 소재");
        assertThat(cloth.at("/openedWithdrawalRestricted").asBoolean()).isFalse();
        assertThat(cloth.at("/withdrawalRestrictionNotice").isNull()).isTrue();

        JsonNode serum = productDetail(created(create(serumLeaf, null, notice(ProductNoticeType.COSMETICS, null))));
        assertThat(serum.at("/openedWithdrawalRestricted").asBoolean()).isTrue();
        assertThat(serum.at("/withdrawalRestrictionNotice").asText()).startsWith("화장품은 포장을");
    }

    @Test
    @DisplayName("필수 칸 누락 · 고시 없음 · 양식에 없는 칸 · 소분류가 아닌 카테고리 · 옛 카테고리는 400")
    void rejects() throws Exception {
        Map<String, String> missing = notice(ProductNoticeType.CLOTHING, null);
        missing.put("color", " ");
        create(knitwear, null, missing).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOTICE_REQUIRED"))
                .andExpect(jsonPath("$.message").value(containsString("「색상」")));
        create(knitwear, null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOTICE_REQUIRED"));
        Map<String, String> unknown = notice(ProductNoticeType.CLOTHING, null);
        unknown.put("ingredients", "정제수");
        create(knitwear, null, unknown).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("ingredients")));
        for (Category wrong : new Category[]{middle, legacy}) {
            create(wrong, null, notice(ProductNoticeType.COSMETICS, null)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CATEGORY_NOT_SELECTABLE"));
        }
    }

    @Test
    @DisplayName("칸 목록 — KC 인증 칸은 모든 양식에 실린다 · 어드민 카테고리에도 소분류 양식이 온다 · 공구에 묶이지 않은 상품은 지울 수 있다(12-26 요청 3-1 · 3-3 · 5-3)")
    void formsAndAdminNotice() throws Exception {
        for (JsonNode form : json(sellerGet(PRODUCTS + "/notice-forms").andExpect(status().isOk())).findParents("ruleFields")) {
            assertThat(form.toString()).contains("KC"); // 기본 칸에 이미 있거나 소분류 규칙 칸으로
        }
        JsonNode admin = json(adminGet("/v1/common/categories/" + knitwear.getCategoryId()).andExpect(status().isOk()));
        assertThat(admin.at("/notice").toString()).contains("CLOTHING");
        assertThat(json(adminGet("/v1/common/categories/" + middle.getCategoryId())).path("notice").isObject()).isFalse();

        long id = created(create(knitwear, null, notice(ProductNoticeType.CLOTHING, null)));
        assertThat(productDetail(id).get("deletable").asBoolean()).isTrue();
        assertThat(productDetail(cream.getProductId()).get("deletable").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("아동복은 의류 양식에 KC 인증이 필수로 붙는다")
    void kcRule() throws Exception {
        create(kids, null, notice(ProductNoticeType.CLOTHING, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("KC 인증")));
        JsonNode d = productDetail(created(create(kids, null, notice(ProductNoticeType.CLOTHING, ProductNoticeExtraRule.KC_REQUIRED))));
        assertThat(d.at("/productNoticeItems")).hasSize(10);
    }

    @Test
    @DisplayName("양식 직접 변경은 기록된다 · 양식이 달라지는데 고시를 안 보내면 400 · 기본 양식으로 돌아오면 기록이 풀린다")
    void override() throws Exception {
        long id = created(create(serumLeaf, ProductNoticeType.ETC_GOODS, notice(ProductNoticeType.ETC_GOODS, null)));
        assertThat(productDetail(id).at("/noticeTypeOverridden").asBoolean()).isTrue();

        update(id, Map.of("categoryId", knitwear.getCategoryId())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOTICE_REQUIRED"));
        assertThat(productDetail(id).at("/noticeType").asText()).isEqualTo("ETC_GOODS");

        update(id, Map.of("categoryId", knitwear.getCategoryId(), "productNotice", notice(ProductNoticeType.CLOTHING, null)))
                .andExpect(status().isOk());
        JsonNode d = productDetail(id);
        assertThat(d.at("/noticeType").asText()).isEqualTo("CLOTHING");
        assertThat(d.at("/noticeTypeOverridden").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("공구 연결 중이면 미진열이어도 카테고리 · 양식은 409 · 같은 값과 고시 내용은 저장된다 · 소비자 상세는 칸 이름을 받는다")
    void lockedWhileConnected() throws Exception {
        long id = cream.getProductId();
        long current = jdbc.queryForObject("SELECT category_id FROM product WHERE product_id = ?", Long.class, id);
        mockMvc.perform(get("/v1/common/products/" + id).header(HttpHeaders.AUTHORIZATION, consumerToken)).andExpect(jsonPath("$.noticeType").value("COSMETICS"));
        jdbc.update("UPDATE product SET display_status = 'HIDDEN' WHERE product_id = ?", id);

        update(id, Map.of("categoryId", knitwear.getCategoryId(), "productNotice", notice(ProductNoticeType.CLOTHING, null)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_CATEGORY_LOCKED"));
        update(id, Map.of("noticeType", "ETC_GOODS", "productNotice", notice(ProductNoticeType.ETC_GOODS, null)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_CATEGORY_LOCKED"));
        update(id, Map.of("categoryId", current, "noticeType", "COSMETICS",
                "productNotice", notice(ProductNoticeType.COSMETICS, null))).andExpect(status().isOk());

        jdbc.update("UPDATE product SET display_status = 'DISPLAY' WHERE product_id = ?", id);
        mockMvc.perform(get("/v1/common/products/" + id).header(HttpHeaders.AUTHORIZATION, consumerToken)).andExpect(status().isOk())
                .andExpect(jsonPath("$.productNoticeItems.length()").value(11))
                .andExpect(jsonPath("$.productNoticeItems[0].label").value("용량 · 중량"))
                .andExpect(jsonPath("$.delivery.withdrawalRestrictionNotice").value(startsWith("화장품은")));
        // 운영팀 계약 상세 — 공구 전 검토
        adminGet("/v1/admin/contracts/" + groupBuy.getContract().getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.productNotices.length()").value(2))
                .andExpect(jsonPath("$.productNotices[0].noticeTypeOverridden").value(false));
    }

    @Test
    @DisplayName("파트너센터 목록 — 옛 카테고리 제외 · 소분류에만 양식 / 양식 22종 / 옛 카테고리 상품 옮기기 뒤 공용 목록에서 사라짐")
    void catalogAndMove() throws Exception {
        long id = created(create(serumLeaf, null, notice(ProductNoticeType.COSMETICS, null)));
        jdbc.update("UPDATE product SET category_id = ? WHERE product_id = ?", legacy.getCategoryId(), id);
        assertThat(productDetail(id).at("/categoryLegacy").asBoolean()).isTrue();

        String leafNotice = "$[?(@.categoryId == %d)].notice.type";
        sellerGet("/v1/seller/category").andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name").value(not(hasItem("옛 화장품"))))
                .andExpect(jsonPath(leafNotice.formatted(knitwear.getCategoryId())).value(hasItem("CLOTHING")))
                .andExpect(jsonPath(leafNotice.formatted(middle.getCategoryId())).isEmpty());
        sellerGet(PRODUCTS + "/notice-forms").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(22));

        mockMvc.perform(get("/v1/common/categories")).andExpect(jsonPath("$[*].name").value(hasItem("옛 화장품")));
        String move = "/v1/admin/categories/" + legacy.getCategoryId() + "/move-products";
        adminPost(move, Map.of("targetCategoryId", middle.getCategoryId())).andExpect(status().isBadRequest());
        adminPost(move, Map.of("targetCategoryId", serumLeaf.getCategoryId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.movedCount").value(1));
        mockMvc.perform(get("/v1/common/categories")).andExpect(jsonPath("$[*].name").value(not(hasItem("옛 화장품"))));

        // 다른 중분류에는 같은 이름을 만들 수 있고, 같은 중분류에는 안 된다
        adminPost("/v1/admin/categories", Map.of("name", "세럼", "parentId", middle.getCategoryId())).andExpect(status().isCreated());
        adminPost("/v1/admin/categories", Map.of("name", "니트", "parentId", middle.getCategoryId())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CATEGORY_NAME"));
    }
}
