package showroomz.api.seller.product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import showroomz.api.seller.order.SellerOrderTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.support.IntegrationTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 상품 삭제 = 숨김(1220 수정계획 6-1 · 요청 Y-1) — 주문이 있어도 지울 수 있고, 거래 기록은 그대로 남는다. */
@IntegrationTest
class SellerProductDeleteIntegrationTest extends SellerOrderTestSupport {

    private static final String PRODUCTS = "/v1/seller/products";
    private static final String ADMIN_PRODUCTS = "/v1/admin/products";
    private static final String WISHLIST = "/v1/user/wishlist";

    @Autowired private ProductRepository productRepository;

    private Long cream;
    private Long serum;
    private String admin;

    @BeforeEach
    void setUpProducts() {
        cream = creamVariant.getProduct().getProductId();
        serum = serumVariant.getProduct().getProductId();
        admin = adminToken(fixture.createAdmin("product-ops@showroomz.test", "운영자"));
    }

    @Test
    @DisplayName("공구에 연결된 상품은 409 · 연결이 풀려도 검토 ~ 공구 생성 대기 계약에 담겨 있으면 409 · 작성 중 계약은 막지 않는다")
    void blockedWhileConnected() throws Exception {
        call(brandToken, delete(PRODUCTS + "/" + cream), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_DELETE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("공구에 연결된 상품은 삭제할 수 없어요"));

        disconnect();
        for (String contractStatus : List.of("REVIEW_PENDING", "SIGNING", "CONCLUSION_PENDING")) {
            jdbc.update("UPDATE contract SET status = ?", contractStatus);
            call(brandToken, delete(PRODUCTS + "/" + cream), null).andExpect(status().isConflict());
        }
        assertThat(deletedAt(cream)).isNull();

        jdbc.update("UPDATE contract SET status = 'DRAFT'");
        call(brandToken, delete(PRODUCTS + "/" + cream), null).andExpect(status().isOk());
        assertThat(deletedAt(cream)).isNotNull();
    }

    @Test
    @DisplayName("일괄 삭제 — 막힌 상품이 하나라도 있으면 아무것도 지우지 않고 막힌 번호를 알려 준다")
    void batchIsAllOrNothing() throws Exception {
        jdbc.update("UPDATE product SET group_buy_status = 'NOT_CONNECTED' WHERE product_id = ?", serum);

        call(brandToken, delete(PRODUCTS), Map.of("productIds", List.of(cream, serum))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_DELETE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value(containsString("productId: " + cream + ")")));
        assertThat(deletedAt(serum)).isNull();

        disconnect();
        call(brandToken, delete(PRODUCTS), Map.of("productIds", List.of(cream, serum))).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        // 이미 지운 상품은 없는 상품이다.
        call(brandToken, delete(PRODUCTS), Map.of("productIds", List.of(cream))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("주문 · 계약 · 장바구니 · 찜이 있는 상품을 지운다 — 거래 화면은 그대로 · 목록과 소비자 화면에서는 사라지고 살 수 없다")
    void hiddenEverywhereButRecords() throws Exception {
        OrderDeliveryGroup group = paidGroup();
        cartItem(creamVariant, 1);
        call(consumerToken, post(WISHLIST + "/" + cream), null).andExpect(status().is2xxSuccessful());
        disconnect();
        long before = listed();

        call(brandToken, delete(PRODUCTS + "/" + cream), null).andExpect(status().isOk());

        // 브랜드 — 목록 · 상세 · 수정 · 다시 진열 모두 없는 상품이다.
        assertThat(listed()).isEqualTo(before - 1);
        call(brandToken, get(PRODUCTS + "/" + cream), null).andExpect(status().isNotFound());
        call(brandToken, post(PRODUCTS + "/batch/display-status"), Map.of("productIds", List.of(cream), "displayStatus", "DISPLAY"))
                .andExpect(status().isNotFound());
        // 거래 기록.
        orderDetail(group.getId()).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].productName").value("글로우 크림 50ml"));
        detail(group.getOrder().getId()).andExpect(status().isOk());
        Long contractId = jdbc.queryForObject("SELECT contract_id FROM group_buy WHERE group_buy_id = ?", Long.class, groupBuy.getId());
        sellerGet("/v1/seller/contracts/" + contractId).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productName").isNotEmpty());
        // 소비자 — 찜에서 빠지고 새로 찜 · 문의할 수 없다. 장바구니는 열리지만 결제되지 않는다.
        assertThat(call(consumerToken, get(WISHLIST), null).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString()).doesNotContain("\"productId\":" + cream + ",");
        call(consumerToken, post(WISHLIST + "/" + cream), null).andExpect(status().isNotFound());
        mockMvc.perform(get("/v1/common/products/" + cream + "/inquiries")).andExpect(status().isNotFound());
        call(consumerToken, get("/v1/user/cart"), null).andExpect(status().isOk());
        createOrder(directOrder(newKey(), creamVariant, 1)).andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("어드민 — 삭제 시각과 이력이 보이고 다시 진열할 수 없다 · 마켓이 정지됐다 풀려도 되살아나지 않는다")
    void adminSeesDeletedButCannotRevive() throws Exception {
        disconnect();
        call(brandToken, delete(PRODUCTS + "/" + cream), null).andExpect(status().isOk());

        call(admin, get(ADMIN_PRODUCTS + "/" + cream), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").isNotEmpty())
                .andExpect(jsonPath("$.processingHistory[0].historyType").value("PRODUCT_DELETED"));
        call(admin, patch(ADMIN_PRODUCTS + "/" + cream + "/display-status"), Map.of("displayStatus", "DISPLAY"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_ALREADY_DELETED"));
        call(admin, patch(ADMIN_PRODUCTS + "/display-status"),
                Map.of("productIds", List.of(cream, serum), "displayStatus", "DISPLAY")).andExpect(status().isConflict());

        assertThat(productRepository.findAllByMarket(brand.market())).extracting("productId").contains(serum).doesNotContain(cream);
        assertThat(productRepository.countByMarket_Id(brand.marketId())).isEqualTo(productRepository.count() - 1);
    }

    // ------------------------------------------------------------------ helpers

    /** 공구가 끝나 연결이 풀린 상태 — 상태 동기화가 하는 일을 그대로 심는다. */
    private void disconnect() {
        jdbc.update("UPDATE product SET group_buy_status = 'NOT_CONNECTED'");
    }

    private Object deletedAt(Long productId) {
        return jdbc.queryForMap("SELECT deleted_at FROM product WHERE product_id = ?", productId).get("deleted_at");
    }

    private long listed() throws Exception {
        return objectMapper.readTree(call(brandToken, get(PRODUCTS), null).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString()).at("/displayStatusCounts/all").asLong();
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request, Object body) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(toJson(body));
        }
        return mockMvc.perform(request);
    }
}
