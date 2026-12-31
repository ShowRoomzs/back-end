package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.type.ChangeRequestType;
import showroomz.domain.groupbuy.type.GroupBuyActorType;
import showroomz.domain.groupbuy.type.GroupBuyPostReviewStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.inquiry.entity.ProductInquiry;
import showroomz.domain.inquiry.repository.ProductInquiryRepository;
import showroomz.domain.inquiry.type.ProductInquiryType;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 7단계 — 공구 처리할 일 · 글자 줄 · 판매 값(AG-27) · 상세 판매 현황(AG-28) · 해지 기록(AG-12). */
@DisplayName("[통합] 68 7단계 — 공구 처리할 일 · 목록 · 판매 현황")
class Delivery1229Stage7GroupBuyIntegrationTest extends ClaimTestSupport {

    private static final String ADMIN = "/v1/admin/group-buys";

    @Autowired ProductInquiryRepository productInquiries;
    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("stage7@showroomz.test", "김운영"));
    }

    @Test
    @DisplayName("AG-27 ① — 다섯 종류가 기한 순으로 한 표에 · 줄 수 = 메뉴 숫자 · 검색 · 판매 / 준비 물량")
    void todos() throws Exception {
        paidGroup(creamVariant, 2);
        seedPendingRequest(groupBuy.getId(), ChangeRequestType.SUSPEND, GroupBuyActorType.SELLER, "QUALITY_ISSUE");
        GroupBuy open = seedPreparing();
        seedPost(open.getId(), GroupBuyPostReviewStatus.PENDING, false);
        jdbc.update("UPDATE group_buy_post SET submitted_at = ? WHERE group_buy_id = ?", LocalDateTime.now().minusDays(20), open.getId());
        GroupBuy appeal = seedIn(GroupBuyStatus.IN_PROGRESS);
        seedNotice(appeal.getId(), LocalDateTime.now().minusHours(1));

        JsonNode page = json(ADMIN + "/todos");
        assertThat(page.at("/pageInfo/totalResults").asLong()).isEqualTo(3);
        JsonNode rows = page.get("content");
        assertThat(ids(rows)).containsExactly(open.getId(), appeal.getId(), groupBuy.getId());
        assertThat(rows.findValuesAsText("kindLabel")).containsExactly("오픈 승인", "의견 검토", "중단 요청");
        assertThat(rows.get(0).get("overdue").asBoolean()).isTrue();
        assertThat(rows.get(2).get("soldQuantity").asInt()).isEqualTo(2);
        assertThat(rows.get(2).get("minQuantity").asInt()).isEqualTo(500);
        assertThat(json(ADMIN + "/summary").get("actionRequiredCount").asLong()).isEqualTo(3);
        assertThat(json(ADMIN + "/todos?keyword=" + open.getGroupBuyNumber()).at("/pageInfo/totalResults").asLong()).isEqualTo(1);
        assertThat(json(ADMIN + "/todos?keyword=없는공구").get("content")).isEmpty();
    }

    @Test
    @DisplayName("AG-27 ② ③ ④ — 글자 줄 3개 · 탭 숫자는 검색어 반영(메뉴 숫자는 그대로) · 시작 전에 남은 일 · 판매 금액순")
    void tabsAndColumns() throws Exception {
        OrderDeliveryGroup sold = paidGroup(creamVariant, 2);
        GroupBuy submit = seedPreparing();
        GroupBuy approval = seedPreparing();
        seedPost(approval.getId(), GroupBuyPostReviewStatus.PENDING, false);
        GroupBuy resubmit = seedPreparing();
        seedPost(resubmit.getId(), GroupBuyPostReviewStatus.REJECTED, false);
        GroupBuy stock = seedPreparing();
        seedPost(stock.getId(), GroupBuyPostReviewStatus.APPROVED, false);
        GroupBuy ready = seedIn(GroupBuyStatus.READY);
        GroupBuy quiet = seedIn(GroupBuyStatus.IN_PROGRESS);
        GroupBuy ended = seedIn(GroupBuyStatus.ENDED);

        JsonNode before = json(ADMIN + "?tab=BEFORE_OPEN&sort=START_AT_ASC").get("content");
        assertThat(before).hasSize(5);
        assertThat(label(before, submit)).isEqualTo("게시물 등록 대기");
        assertThat(label(before, approval)).isEqualTo("오픈 승인 대기");
        assertThat(label(before, resubmit)).isEqualTo("게시물 다시 등록 대기");
        assertThat(label(before, stock)).isEqualTo("준비 물량 확인 대기");
        assertThat(label(before, ready)).isEqualTo("준비 완료");

        JsonNode selling = json(ADMIN + "?tab=SELLING&sort=SALES_DESC").get("content");
        assertThat(ids(selling)).containsExactly(groupBuy.getId(), quiet.getId());
        assertThat(selling.get(0).get("salesAmount").asLong()).isEqualTo(2L * CREAM_PRICE);
        assertThat(selling.get(0).get("remainingOrders").asInt()).isEqualTo(1);
        assertThat(selling.get(1).get("salesAmount").asLong()).isZero();
        assertThat(selling.get(0).get("beforeOpenStep").isNull()).isTrue();
        assertThat(ids(json(ADMIN + "?tab=FINISHED&sort=END_AT_DESC").get("content"))).containsExactly(ended.getId());

        JsonNode found = json(ADMIN + "/summary?keyword=" + ready.getGroupBuyNumber());
        assertThat(found.at("/tabCounts/BEFORE_OPEN").asLong()).isEqualTo(1);
        assertThat(found.at("/tabCounts/SELLING").asLong()).isZero();
        assertThat(found.at("/tabCounts/ACTION_REQUIRED").asLong()).isZero();
        assertThat(found.get("actionRequiredCount").asLong()).as("메뉴 숫자는 검색과 무관").isEqualTo(1);
        assertThat(sold.getId()).isNotNull();
    }

    @Test
    @DisplayName("AG-28 — 날짜별 주문(0인 날 포함) · 상품별 금액과 남은 재고 · 종료 뒤에도 · 중단 요청 뒤 상품 문의 최근 3건")
    void salesDetail() throws Exception {
        paidGroup(creamVariant, 2);
        seedPendingRequest(groupBuy.getId(), ChangeRequestType.SUSPEND, GroupBuyActorType.SELLER, "QUALITY_ISSUE");
        for (int i = 1; i <= 4; i++) {
            productInquiries.save(ProductInquiry.builder().user(userRepository.findById(consumer.getId()).orElseThrow()).product(cream)
                    .type(ProductInquiryType.OPTION).content("문의 " + i).secret(false).build());
        }
        setStock(creamVariant, 0);

        JsonNode detail = json(ADMIN + "/" + groupBuy.getId());
        JsonNode sales = detail.get("sales");
        assertThat(sales.get("todayOrderCount").asLong()).isEqualTo(1);
        assertThat(sales.get("quantity").asInt()).isEqualTo(2);
        JsonNode days = sales.get("dailyOrders");
        assertThat(days).as("3일 전 시작 ~ 오늘").hasSize(4);
        assertThat(days.get(0).get("date").asText()).isEqualTo(KstDates.toKstDate(groupBuy.getStartAt()).toString());
        assertThat(days.get(0).get("orderCount").asLong()).isZero();
        assertThat(days.get(3).get("orderCount").asLong()).isEqualTo(1);
        JsonNode first = sales.at("/products/0");
        assertThat(first.get("amount").asLong()).isEqualTo(2L * CREAM_PRICE);
        assertThat(first.get("remainingStock").asInt()).isZero();
        assertThat(first.get("soldOut").asBoolean()).isTrue();
        assertThat(sales.at("/products/1/soldOut").asBoolean()).isFalse();
        JsonNode inquiries = detail.at("/activeRequest/decisionBasis/productInquiries");
        assertThat(inquiries.get("count").asLong()).isEqualTo(4);
        assertThat(inquiries.get("latest").findValuesAsText("content")).containsExactly("문의 4", "문의 3", "문의 2");

        moveTo(groupBuy.getId(), GroupBuyStatus.ENDED);
        JsonNode ended = json(ADMIN + "/" + groupBuy.getId()).get("sales");
        assertThat(ended.get("basis").asText()).isEqualTo("ENDED");
        assertThat(ended.get("amount").asLong()).isEqualTo(2L * CREAM_PRICE);
        assertThat(ended.get("todayOrderCount").isNull()).isTrue();
    }

    @Test
    @DisplayName("AG-12 — 요청 없이 운영팀이 해지한 계약도 사유 · 처리 시각이 나온다")
    void terminatedWithoutRequest() throws Exception {
        GroupBuy target = seedPreparing();
        jdbc.update("UPDATE contract SET status = 'TERMINATED', closed_at = ?, close_reason_code = 'TERMINATE_CANNOT_PROCEED', "
                + "close_reason_memo = '공급 일정 차질' WHERE contract_id = (SELECT contract_id FROM group_buy WHERE group_buy_id = ?)",
                LocalDateTime.now().minusHours(1), target.getId());
        perform(ADMIN + "/" + target.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.contractTermination.status").value("HANDLED"))
                .andExpect(jsonPath("$.contractTermination.requesterType").doesNotExist())
                .andExpect(jsonPath("$.contractTermination.reasonLabel").isNotEmpty())
                .andExpect(jsonPath("$.contractTermination.consentConfirmedAt").isNotEmpty());
    }

    // ------------------------------------------------------------------

    private static String label(JsonNode rows, GroupBuy target) {
        for (JsonNode row : rows) {
            if (row.get("groupBuyId").asLong() == target.getId()) {
                return row.get("beforeOpenStepLabel").asText();
            }
        }
        return null;
    }

    private static List<Long> ids(JsonNode rows) {
        List<Long> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("groupBuyId").asLong()));
        return ids;
    }

    private JsonNode json(String url) throws Exception {
        return objectMapper.readTree(perform(url).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions perform(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin));
    }
}
