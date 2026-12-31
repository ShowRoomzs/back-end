package showroomz.api.delivery1226;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.SettlementStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1226 3단계 — 어드민 응답의 가림(AF-2 · 41) · 정산 계좌 마스킹 해제(AF-2) · 개인정보 접근 기록(AF-42). 67 수정계획 3-6. */
@DisplayName("개발전달 1226 3단계 — 가림 · 마스킹 해제 · 접근 기록")
class Delivery1226Stage3IntegrationTest extends SettlementTestSupport {

    private static final String ACCOUNT = "110-123-456789";

    @Test
    @DisplayName("AF-2 — 정산 상세 계좌는 뒤 4자리만 · 해제하면 그 운영자만 10분 동안 전체 · 잠그면 다시 가림")
    void settlementAccountUnmask() throws Exception {
        String url = settlementWithAccount();
        String masked = adminGet(url).andExpect(status().isOk())
                .andExpect(jsonPath("$.unmask.allowed").value(true)).andExpect(jsonPath("$.unmask.unmasked").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(masked).doesNotContain(ACCOUNT).doesNotContain("110123").contains("6789");

        adminPost(url + "/privacy-unmask", Map.of()).andExpect(status().isBadRequest());
        adminPost(url + "/privacy-unmask", Map.of("reason", "SETTLEMENT_WITHHOLDING_CHECK")).andExpect(status().isOk())
                .andExpect(jsonPath("$.unmask.unmasked").value(true))
                .andExpect(jsonPath("$.payouts.rows[?(@.payee == 'CREATOR')].currentProfileAccount.accountNumber").value(ACCOUNT));
        adminPost(url + "/privacy-unmask", Map.of("reason", "CS_RESPONSE")).andExpect(status().isOk());
        assertThat(count("settlement_privacy_access_log")).isEqualTo(1);   // 해제 중에는 새 기록을 만들지 않는다
        adminGet(url).andExpect(jsonPath("$.unmask.unmasked").value(true));

        mockMvc.perform(post(url + "/privacy-lock").header(HttpHeaders.AUTHORIZATION, adminToken)).andExpect(status().isNoContent());
        assertThat(adminGet(url).andReturn().getResponse().getContentAsString()).doesNotContain(ACCOUNT);

        jdbc.update("DELETE FROM settlement_privacy_access_log");
        adminPost(url + "/privacy-unmask", Map.of("reason", "CS_RESPONSE")).andExpect(status().isOk());
        jdbc.update("UPDATE settlement_privacy_access_log SET expires_at = DATEADD('MINUTE', -11, expires_at)");
        adminGet(url).andExpect(jsonPath("$.unmask.unmasked").value(false));
    }

    @Test
    @DisplayName("AF-2 — 주문 상세 · 목록은 이름 · 연락처 · 주소를 가리고 이메일 · 상세 주소 · 우편번호를 내리지 않는다")
    void orderDetailMasked() throws Exception {
        OrderDeliveryGroup group = confirmedGroup(creamVariant, 1);
        Long orderId = jdbc.queryForObject("SELECT order_id FROM order_delivery_group WHERE delivery_group_id = ?", Long.class,
                group.getId());
        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM orders WHERE order_id = ?", orderId);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE user_id = ?", String.class, order.get("user_id"));

        String detail = adminGet("/v1/admin/orders/" + orderId).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String list = adminGet("/v1/admin/orders").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        for (String column : List.of("recipient_name", "recipient_phone", "detail_address", "zip_code")) {
            String raw = String.valueOf(order.get(column));
            assertThat(detail).as(column).doesNotContain("\"" + raw + "\"");
            assertThat(list).as(column).doesNotContain("\"" + raw + "\"");
        }
        assertThat(detail).doesNotContain(String.valueOf(order.get("address")));
        if (email != null) {
            assertThat(detail).doesNotContain(email);
        }
    }

    @Test
    @DisplayName("AF-42 — 상세 · 목록 조회와 수정이 운영자 · IP · 대상과 함께 남는다 · 선택지 조회와 거절된 요청은 남지 않는다")
    void privacyAccessLogged() throws Exception {
        String url = "/v1/admin/creators/" + creator.getId();
        mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, adminToken).header("X-Forwarded-For", "203.0.113.7, 10.0.0.1"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForMap("SELECT * FROM admin_privacy_access_log")).satisfies(row -> {
            assertThat(row.get("operator_id")).isEqualTo(operator.getId());
            assertThat(row.get("ip")).isEqualTo("203.0.113.7");
            assertThat(row.get("action")).isEqualTo("VIEW");
            assertThat(row.get("target_type")).isEqualTo("CREATOR");
            assertThat(row.get("target_ids")).isEqualTo(String.valueOf(creator.getId()));
            assertThat(row.get("request_path")).isEqualTo(url);
            assertThat(row.get("accessed_at")).isNotNull();
        });

        jdbc.update("DELETE FROM admin_privacy_access_log");
        adminGet("/v1/admin/creators").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT target_ids FROM admin_privacy_access_log", String.class))
                .contains(String.valueOf(creator.getId()));

        jdbc.update("DELETE FROM admin_privacy_access_log");
        adminPost(url + "/memos", Map.of("content", "메모")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT action FROM admin_privacy_access_log", String.class)).isEqualTo("UPDATE");

        jdbc.update("DELETE FROM admin_privacy_access_log");
        adminGet("/v1/admin/creators/reason-options").andExpect(status().isOk());
        adminGet("/v1/admin/creators/99999999").andExpect(status().isNotFound());
        adminPost(url + "/memos", Map.of("content", "")).andExpect(status().isBadRequest());
        assertThat(count("admin_privacy_access_log")).isZero();
    }

    @Test
    @DisplayName("AF-42 — 원천세 자료처럼 여러 사람의 값이 든 파일은 내려받기로 남는다")
    void downloadLogged() throws Exception {
        adminGet("/v1/admin/settlements/withholding-report?month=2026-10").andExpect(status().isOk());
        assertThat(jdbc.queryForMap("SELECT action, target_type FROM admin_privacy_access_log"))
                .containsEntry("ACTION", "DOWNLOAD").containsEntry("TARGET_TYPE", "SETTLEMENT");
    }

    // ------------------------------------------------------------------ 도우미

    private String settlementWithAccount() {
        jdbc.update("UPDATE creator SET bank_name = '신한은행', account_number = ?, real_name = '김지민' WHERE creator_id = ?", ACCOUNT,
                creator.getId());
        Settlement settlement = seedSettlement("가림 공구", 1_000_000, SettlementStatus.PAYOUT_SCHEDULED);
        return "/v1/admin/settlements/" + settlement.getId();
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }
}
