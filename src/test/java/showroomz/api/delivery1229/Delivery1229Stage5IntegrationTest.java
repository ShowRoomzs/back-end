package showroomz.api.delivery1229;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import showroomz.api.scenario.OrderFlowTestSupport;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.order.entity.OrderDeliveryGroup;

import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 5단계 — 운영자 메모(3-10) · 상품 미수령(AH-6) · 신규 표기(AH-9). */
@DisplayName("[통합] 68 5단계 — 어드민 주문 · 반품 · 환불")
class Delivery1229Stage5IntegrationTest extends OrderFlowTestSupport {

    private static final String MEMOS = "/v1/admin/record-memos";
    private String admin;

    @BeforeEach
    void setUpAdmin() {
        Seller operator = fixture.createAdmin("stage5-ops@showroomz.test", "김운영");
        admin = adminToken(operator);
    }

    @Test
    @DisplayName("3-10 — 여러 주문에 같은 메모를 한 행씩 · 목록은 최근 순 · 300자 넘으면 400 · 없는 기록은 404 · 고치는 API 없음")
    void recordMemos() throws Exception {
        OrderDeliveryGroup first = paidGroup();
        OrderDeliveryGroup second = paidGroup();
        post(MEMOS + "/ORDER", Map.of("targetIds", List.of(first.getId(), second.getId()), "content", "브랜드 통화 — 12.31 발송 약속"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memos.length()").value(2))
                .andExpect(jsonPath("$.memos[0].authorName").value("김운영"))
                .andExpect(jsonPath("$.memos[0].mine").value(true));
        post(MEMOS + "/ORDER", Map.of("targetIds", List.of(first.getId()), "content", "두 번째 메모")).andExpect(status().isOk());

        mockMvc.perform(get(MEMOS + "/ORDER/" + first.getId()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].content").value("두 번째 메모"));
        post(MEMOS + "/ORDER", Map.of("targetIds", List.of(first.getId()), "content", "가".repeat(301)))
                .andExpect(status().isBadRequest());
        post(MEMOS + "/REFUND", Map.of("targetIds", List.of(999_999L), "content", "없는 환불"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ADMIN_RECORD_MEMO_TARGET_NOT_FOUND"));
    }

    @Test
    @DisplayName("AH-9 — 어드민 응답의 신규는 「신규」 · 정보색")
    void newLabel() throws Exception {
        OrderDeliveryGroup group = paidGroup();
        mockMvc.perform(get("/v1/admin/orders/" + group.getOrder().getId()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].statusLabel").value("신규"))
                .andExpect(jsonPath("$.groups[0].statusTone").value("INFO"));
    }

    @Test
    @DisplayName("AH-19 — 공구별 발송 현황: 기한이 남고 남은 주문이 있는 공구만 · 보낸 수 / 남은 수")
    void groupBuyShipping() throws Exception {
        OrderDeliveryGroup waiting = paidGroup();
        OrderDeliveryGroup other = paidGroup();
        jdbc.update("UPDATE order_delivery_group SET ship_due_at = ? WHERE delivery_group_id IN (?, ?)",
                java.time.LocalDateTime.now().plusDays(2), waiting.getId(), other.getId());
        jdbc.update("UPDATE order_delivery_group SET fulfillment_status = 'SHIPPING' WHERE delivery_group_id = ?", other.getId());
        mockMvc.perform(get("/v1/admin/orders/group-buy-shipping").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].shippedCount").value(1))
                .andExpect(jsonPath("$[0].remainingCount").value(1));
        jdbc.update("UPDATE order_delivery_group SET ship_due_at = ? WHERE delivery_group_id = ?",
                java.time.LocalDateTime.now().minusHours(1), waiting.getId());
        mockMvc.perform(get("/v1/admin/orders/group-buy-shipping").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.length()").value(0));
    }

    private org.springframework.test.web.servlet.ResultActions post(String url, Object body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }
}
