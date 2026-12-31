package showroomz.api.delivery1226;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.common.AdminDuePolicy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1226 4단계 — 상품 재검토(AG-2 · AF-55 · 56) · 홈 숫자 · 기간 일정(AI-18 · 19) · 기한(AJ-1). 67 수정계획 3-7 ~ 3-9. */
@DisplayName("개발전달 1226 4단계 — 상품 재검토 · 홈 · 일정 · 기한")
class Delivery1226Stage4IntegrationTest extends SettlementTestSupport {

    private static final String PRODUCTS = "/v1/admin/products";

    @Autowired private AdminDuePolicy duePolicy;

    @Test
    @DisplayName("상품 재검토 — 미진열 → 브랜드 수정 → 달라진 칸 · 기한 · 홈 · 메뉴 숫자 → 미진열 유지 → 또 고치면 유지한 때와 견준다")
    void productRecheck() throws Exception {
        Long id = createProduct(brand, "데일리 선크림", 21_000).getProductId();
        createProduct(brand, "나중에 등록한 상품", 9_000);
        adminDisplay(id, Map.of("displayStatus", "HIDDEN", "hideReasonType", "AD_DISPLAY_VIOLATION", "hideDetail", "효능 과장"))
                .andExpect(status().isOk());
        keepHidden(id, Map.of("hideReasonType", "PRODUCT_NOTICE_ERROR")).andExpect(status().isConflict());   // 아직 고치지 않았다
        assertThat(json(adminGet("/v1/admin/badges")).get("products").asLong()).isZero();

        edit(id, Map.of("name", "데일리 선크림 SPF50", "regularPrice", 23_000)).andExpect(status().isOk());
        JsonNode detail = json(adminGet(PRODUCTS + "/" + id).andExpect(status().isOk()));
        assertThat(detail.get("displayStatus").asText()).isEqualTo("PENDING_REVIEW");
        assertThat(detail.get("changes")).extracting(c -> c.get("field").asText()).containsExactly("NAME", "REGULAR_PRICE");
        assertThat(detail.at("/changes/0/before").asText()).isEqualTo("데일리 선크림");
        assertThat(detail.at("/changes/1/after").asText()).isEqualTo("23,000원");
        assertThat(detail.get("reviewDueAt").isNull()).isFalse();
        assertThat(detail.get("reviewOverdue").asBoolean()).isFalse();

        JsonNode badges = json(adminGet("/v1/admin/badges"));
        assertThat(badges.get("products").asLong()).isEqualTo(1);
        assertThat(badges.at("/urgent/PRODUCTS").asBoolean()).isFalse();
        assertThat(homeRows("PRODUCT_REVIEW")).isEqualTo(1);
        assertThat(json(adminGet(PRODUCTS + "?sortType=REVIEW_FIRST")).at("/content/0/productId").asLong()).isEqualTo(id);

        // 고친 지 7일이 지나면 급한 일이다.
        jdbc.update("UPDATE product SET brand_edited_at = ? WHERE product_id = ?", LocalDateTime.now().minusDays(9), id);
        assertThat(json(adminGet("/v1/admin/badges")).at("/urgent/PRODUCTS").asBoolean()).isTrue();

        keepHidden(id, Map.of("hideReasonType", "OTHER")).andExpect(status().isBadRequest());
        keepHidden(id, Map.of("hideReasonType", "BRAND_REQUEST")).andExpect(status().isBadRequest());
        keepHidden(id, Map.of("hideReasonType", "PRODUCT_NOTICE_ERROR", "hideDetail", "성분 표기가 빠져 있어요"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayStatus").value("HIDDEN"))
                .andExpect(jsonPath("$.hideReasonType").value("PRODUCT_NOTICE_ERROR"));
        assertThat(json(adminGet("/v1/admin/badges")).get("products").asLong()).isZero();
        assertThat(json(adminGet(PRODUCTS + "/" + id)).path("changes").isEmpty()).isTrue();

        edit(id, Map.of("regularPrice", 24_000)).andExpect(status().isOk());
        JsonNode again = json(adminGet(PRODUCTS + "/" + id));
        assertThat(again.get("changes")).hasSize(1);
        assertThat(again.at("/changes/0/before").asText()).isEqualTo("23,000원");
    }

    @Test
    @DisplayName("기간 일정 — 시각순 · 종류 · 지금 결과 · 오늘 일정과 같은 계산 · 42일까지 · 거꾸로면 400")
    void schedule() throws Exception {
        LocalDate today = LocalDate.now();
        jdbc.update("UPDATE group_buy SET end_at = ? WHERE group_buy_id = ?",
                today.plusDays(2).atTime(LocalTime.of(23, 59)), groupBuy.getId());
        JsonNode body = json(adminGet(scheduleUrl(today.minusDays(20), today.plusDays(21))).andExpect(status().isOk()));
        JsonNode items = body.get("items");
        List<String> times = items.findValuesAsText("time");
        assertThat(times).isNotEmpty().isSorted();
        JsonNode ending = item(items, "GROUP_BUY_END", groupBuy.getId());
        assertThat(ending.get("result").asText()).isEqualTo("SCHEDULED");
        assertThat(ending.at("/target/id").asLong()).isEqualTo(groupBuy.getId());

        // 당일이면 판매 중인 수량이 붙고, 홈의 오늘 일정과 같다.
        jdbc.update("UPDATE group_buy SET end_at = ? WHERE group_buy_id = ?", today.atTime(23, 59), groupBuy.getId());
        JsonNode todayItems = json(adminGet(scheduleUrl(today, today))).get("items");
        assertThat(item(todayItems, "GROUP_BUY_END", groupBuy.getId()).get("resultLabel").asText()).endsWith("개 판매");
        assertThat(json(adminGet("/v1/admin/home")).toString()).contains("GROUP_BUY_END");

        adminGet(scheduleUrl(today, today.plusDays(42))).andExpect(status().isBadRequest());
        adminGet(scheduleUrl(today, today.minusDays(1))).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("기한 규칙 — 해지는 공구 시작이 더 이르면 그때까지 · 상품 재검토는 고친 날 + 7일 밤 · 심사 · 이의는 3영업일로 같다")
    void duePolicy() {
        LocalDateTime requested = LocalDateTime.now().withNano(0);
        LocalDateTime review = duePolicy.reviewDueAt(requested);
        assertThat(review.toLocalTime()).isEqualTo(LocalTime.of(23, 59, 59));
        assertThat(review.toLocalDate()).isAfterOrEqualTo(requested.toLocalDate().plusDays(3));
        assertThat(duePolicy.terminationDueAt(requested, requested.plusHours(5))).isEqualTo(requested.plusHours(5));
        assertThat(duePolicy.terminationDueAt(requested, requested.plusDays(60))).isEqualTo(review);
        assertThat(duePolicy.inquiryDueAt(requested, true)).isEqualTo(review);
        assertThat(duePolicy.inquiryDueAt(requested, false)).isBefore(review);
        assertThat(duePolicy.productReviewDueAt(Instant.now()).toLocalDate()).isEqualTo(LocalDate.now().plusDays(7));
        assertThat(AdminDuePolicy.isOverdue(null, requested)).isFalse();
    }

    // ------------------------------------------------------------------ 도우미

    private long homeRows(String queue) throws Exception {
        long count = 0;
        for (JsonNode row : json(adminGet("/v1/admin/home")).at("/todo/rows")) {
            count += queue.equals(row.path("queue").asText()) ? row.path("count").asLong() : 0;
        }
        return count;
    }

    private static JsonNode item(JsonNode items, String kind, Long id) {
        for (JsonNode item : items) {
            if (kind.equals(item.path("kind").asText()) && item.at("/target/id").asLong() == id) {
                return item;
            }
        }
        throw new AssertionError(kind + " 없음: " + items);
    }

    private static String scheduleUrl(LocalDate from, LocalDate to) {
        return "/v1/admin/home/schedule?from=" + from + "&to=" + to;
    }

    private ResultActions keepHidden(Long id, Map<String, Object> body) throws Exception {
        return adminPost(PRODUCTS + "/" + id + "/keep-hidden", body);
    }

    private ResultActions adminDisplay(Long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(patch(PRODUCTS + "/" + id + "/display-status").header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions edit(Long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(put("/v1/seller/products/" + id).header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(new HashMap<>(body))));
    }
}
