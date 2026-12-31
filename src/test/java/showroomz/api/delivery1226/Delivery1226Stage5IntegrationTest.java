package showroomz.api.delivery1226;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.member.brand.service.BrandWithdrawalService;
import showroomz.domain.member.user.entity.Users;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.support.BrandFixture;
import showroomz.support.ChangeRequestSteps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1226 5단계 — 회원 목록의 할 일(AF-30 · 33) · 사업자 유형 변경(AF-22) · 과세유형 확인(AF-46) · 이력(AF-13) · 선택 동의(AF-53). */
@DisplayName("개발전달 1226 5단계 — 회원 할 일 · 변경 요청 · 과세유형 확인 · 선택 동의")
class Delivery1226Stage5IntegrationTest extends SettlementTestSupport {

    private static final String BRANDS = "/v1/admin/brands";
    private static final String QUEUE = "/v1/admin/change-requests";
    private static final String MAIL_ORDER_URL = "https://cdn.test/uploads/seller_document/mail-order.pdf";
    /** 할 일 target → 어드민 목록 API. */
    private static final Map<String, String> LISTS = Map.of("CHANGE_REQUESTS", QUEUE, "PRODUCTS", "/v1/admin/products",
            "CONTRACTS", "/v1/admin/contracts", "GROUP_BUYS", "/v1/admin/group-buys");

    @Autowired private BrandWithdrawalService brandWithdrawals;

    @Test
    @DisplayName("브랜드 목록 — 확인할 일 먼저 · 대표 할 일과 상세의 할 일이 같다 · 할 일이 알려 준 조건으로 목록을 열면 같은 건수")
    void brandTodos() throws Exception {
        BrandFixture.Brand quiet = fixture.createBrand("quiet@showroomz.test", "조용한브랜드");
        BrandFixture.Brand leaving = fixture.createBrand("leaving@showroomz.test", "떠나는브랜드");
        brandWithdrawals.request(leaving.marketId(), null, null, LocalDateTime.now().minusDays(10));
        changeRequests.createBusinessInfo(brandToken, "이전", Map.of("BUSINESS_ADDRESS", "서울특별시 성동구 성수이로 10"));
        Long productId = createProduct(brand, "재검토 상품", 10_000).getProductId();
        jdbc.update("UPDATE product SET display_status = 'PENDING_REVIEW', brand_edited_at = ? WHERE product_id = ?",
                LocalDateTime.now(), productId);

        JsonNode rows = json(adminGet(BRANDS).andExpect(status().isOk())).get("content");
        assertThat(rows.get(0).get("marketId").asLong()).isEqualTo(leaving.marketId());   // 기한이 가장 이르다
        assertThat(rows.get(rows.size() - 1).get("marketId").asLong()).isEqualTo(quiet.marketId());

        JsonNode todos = json(adminGet(BRANDS + "/" + brand.marketId())).at("/rail/pendingChips");
        assertThat(todos).extracting(t -> t.get("key").asText()).contains("BUSINESS_INFO_CHANGE", "PRODUCT_REVIEW");
        int opened = 0;
        for (JsonNode todo : todos) {
            String list = LISTS.get(todo.get("target").asText());
            if (list == null) {
                continue;
            }
            StringBuilder url = new StringBuilder(list).append("?size=50");
            todo.get("query").fields().forEachRemaining(e -> url.append('&').append(e.getKey()).append('=').append(e.getValue().asText()));
            JsonNode content = json(adminGet(url.toString()).andExpect(status().isOk())).get("content");
            assertThat(content.size()).as(url.toString()).isEqualTo(todo.get("count").asInt());
            opened++;
        }
        assertThat(opened).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("AF-22 — 간이 → 일반: 신고번호 · 신고증이 없으면 400 · 서류 2개로 접수 · 승인하면 유형 · 등록증 · 신고증이 함께 바뀐다")
    void businessTypeChange() throws Exception {
        Long sellerId = brand.seller().getId();
        jdbc.update("UPDATE SELLER SET business_type = '간이과세자', mail_order_reg_num = NULL WHERE seller_id = ?", sellerId);
        Map<String, Object> payload = ChangeRequestSteps.payload("BUSINESS_INFO", "과세유형 전환", Map.of("BUSINESS_TYPE", "일반과세자"));
        changeRequests.request(brandToken, payload).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_ITEMS_REQUIRED"));
        changeRequests.request(brandToken, ChangeRequestSteps.payload("BUSINESS_INFO", "전환", Map.of("BUSINESS_TYPE", "법인사업자")))
                .andExpect(status().isBadRequest());

        Map<String, String> items = new LinkedHashMap<>();
        items.put("BUSINESS_TYPE", "일반과세자");
        items.put("MAIL_ORDER_REG_NUMBER", "2026-서울강남-01234");
        payload = ChangeRequestSteps.payload("BUSINESS_INFO", "과세유형 전환", items);
        payload.put("mailOrderFileUrl", MAIL_ORDER_URL);
        payload.put("mailOrderFileName", "통신판매업신고증.pdf");
        payload.put("mailOrderFileSize", 845_120L);
        long id = changeRequests.create(brandToken, payload);

        adminGet(QUEUE + "/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.typeLabel").value("사업자 정보 변경"))
                .andExpect(jsonPath("$.evidences.length()").value(2));
        JsonNode list = json(adminGet(QUEUE + "?marketId=" + brand.marketId()));
        assertThat(list.get("content")).hasSize(1);
        adminPost(QUEUE + "/" + id + "/approve", Map.of()).andExpect(status().isOk());
        assertThat(jdbc.queryForMap("SELECT business_type, mail_order_reg_num, mail_order_reg_url, business_license_url "
                + "FROM SELLER WHERE seller_id = ?", sellerId).values())
                .containsExactly("일반과세자", "2026-서울강남-01234", MAIL_ORDER_URL, ChangeRequestSteps.EVIDENCE_FILE_URL);
    }

    @Test
    @DisplayName("AF-22 — 법인은 사업자 유형 칸이 없고 보내도 400")
    void corporateCannotChangeType() throws Exception {
        jdbc.update("UPDATE SELLER SET business_type = '법인사업자' WHERE seller_id = ?", brand.seller().getId());
        changeRequests.request(brandToken, ChangeRequestSteps.payload("BUSINESS_INFO", "전환", Map.of("BUSINESS_TYPE", "간이과세자")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHANGE_REQUEST_FIELD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("AF-46 — 확인할 때 홈택스에서 본 유형을 고른다 · 신고한 유형과 다르면 바꿔 저장하고 이력에 전후 · 같은 확인을 두 번 하면 409 · 반려는 없다")
    void verifyTaxType() throws Exception {
        makeCreatorBusiness();
        jdbc.update("UPDATE creator SET tax_type = 'GENERAL', tax_type_status = 'PENDING' WHERE creator_id = ?", creator.getId());
        String url = "/v1/admin/creators/" + creator.getId();
        assertThat(json(adminGet(url)).toString()).contains("TAX_TYPE_CHECK");
        adminPost(url + "/tax-type/verify", Map.of()).andExpect(status().isBadRequest());
        adminPost(url + "/tax-type/verify", Map.of("taxType", "SIMPLIFIED_RECEIPT")).andExpect(status().isOk());
        assertThat(jdbc.queryForMap("SELECT tax_type, tax_type_status FROM creator WHERE creator_id = ?", creator.getId()).values())
                .containsExactly("SIMPLIFIED_RECEIPT", "VERIFIED");
        assertThat(historyTypes(url)).contains("TAX_TYPE_CHANGED").doesNotContain("TAX_TYPE_VERIFIED");
        adminPost(url + "/tax-type/verify", Map.of("taxType", "GENERAL")).andExpect(status().isConflict());
        adminPost(url + "/tax-type/reject", Map.of()).andExpect(status().is4xxClientError());
        assertThat(json(adminGet(url)).toString()).doesNotContain("TAX_TYPE_CHECK");
    }

    @Test
    @DisplayName("AF-13 — 업무 이메일을 바꾸면 이력에 남고 주소는 적지 않는다 · 같은 값이면 남기지 않는다")
    void contactChangeHistory() throws Exception {
        String url = "/v1/admin/creators/" + creator.getId();
        businessEmail("new-biz@jimin.test").andExpect(status().is2xxSuccessful());
        businessEmail("new-biz@jimin.test");
        JsonNode histories = json(adminGet(url + "/histories?size=50")).get("content");
        assertThat(histories.findValuesAsText("eventType")).containsOnlyOnce("BUSINESS_EMAIL_CHANGED");
        assertThat(histories.toString()).doesNotContain("new-biz@jimin.test");
    }

    @Test
    @DisplayName("AF-53 — 선택 동의 2개는 따로 켜고 끈다 · 어드민 동의 내역에 각각 시각이 남는다")
    void splitConsents() throws Exception {
        Users mia = createConsumer("mia1226", "미아");
        String token = bearerToken(mia.getUsername(), RoleType.USER, mia.getId());
        mockMvc.perform(patch("/v1/user/settings/notifications").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("marketingPrivacyAgree", true))))
                .andExpect(status().is2xxSuccessful());
        JsonNode rows = json(adminGet("/v1/admin/users/" + mia.getId() + "/consents").andExpect(status().isOk())).get("content");
        Map<String, Boolean> agreed = new LinkedHashMap<>();
        rows.forEach(r -> agreed.put(r.get("termsType").asText(), r.get("agreed").asBoolean()));
        assertThat(agreed.keySet()).containsExactly("TERMS_OF_SERVICE", "PRIVACY_POLICY", "ADVERTISING_CONSENT", "MARKETING_CONSENT");
        assertThat(agreed).containsEntry("MARKETING_CONSENT", true).containsEntry("ADVERTISING_CONSENT", false);
        assertThat(rows.get(3).get("agreedAt").isNull()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM terms_consent WHERE terms_type = 'MARKETING_CONSENT' AND member_id = ?",
                Integer.class, mia.getId())).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 도우미

    private List<String> historyTypes(String creatorUrl) throws Exception {
        return json(adminGet(creatorUrl + "/histories?size=50")).get("content").findValuesAsText("eventType");
    }

    private ResultActions businessEmail(String email) throws Exception {
        return mockMvc.perform(patch("/v1/creator/basic-info/account/business-email").header(HttpHeaders.AUTHORIZATION, creatorToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("businessEmail", email))));
    }
}
