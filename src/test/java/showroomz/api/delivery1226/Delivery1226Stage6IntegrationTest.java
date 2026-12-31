package showroomz.api.delivery1226;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.service.GroupBuyPostDeadline;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.CancelRequestReason;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1226 6단계 — 파트너 홈 급한 일(AK-28) · 스튜디오 달력(AK-7) · 상품별 판매(AK-19) · 쇼룸 현황(AK-13). */
@DisplayName("개발전달 1226 6단계 — 파트너 홈 · 스튜디오 현황")
class Delivery1226Stage6IntegrationTest extends SettlementTestSupport {

    @Autowired
    private GroupBuyPostDeadline postDeadline;

    @Test
    @DisplayName("AK-28 — 기한 지난 송장은 공구 · 기한별 한 줄 · 검수는 신청번호 · 처리 대기의 건수와 같다")
    void sellerHomeUrgent() throws Exception {
        LocalDateTime due = LocalDateTime.now().withNano(0).minusDays(1);
        for (int i = 0; i < 2; i++) {
            jdbc.update("UPDATE order_delivery_group SET ship_due_at = ? WHERE delivery_group_id = ?", due, paidGroup().getId());
        }
        paidGroup();

        JsonNode home = json(sellerGet("/v1/seller/home").andExpect(status().isOk()));
        JsonNode shipments = home.at("/urgent/overdueShipments");
        assertThat(shipments).hasSize(1);
        assertThat(shipments.at("/0/groupBuyId").asLong()).isEqualTo(groupBuy.getId());
        assertThat(shipments.at("/0/groupBuyName").asText()).isNotBlank();
        assertThat(shipments.at("/0/count").asLong()).isEqualTo(2)
                .isEqualTo(home.at("/pendingTasks/sales/shipOverdue").asLong());
        assertThat(home.at("/urgent/overdueInspections")).isEmpty();
    }

    @Test
    @DisplayName("AK-28 — 달력에 취소 요청 응답 기한(공구 · 날짜별 건수)과 현금영수증 확인 기한")
    void sellerHomeDeadlines() throws Exception {
        LocalDateTime due = KstDates.endOfDay(KstDates.today()).withNano(0);
        for (int i = 0; i < 2; i++) {
            OrderDeliveryGroup group = paidGroup();
            inTransaction(() -> cancelRequestRepository.save(OrderCancelRequest.builder()
                    .deliveryGroup(deliveryGroupRepository.findById(group.getId()).orElseThrow())
                    .order(deliveryGroupRepository.findById(group.getId()).orElseThrow().getOrder())
                    .requestedBy(consumer.getId()).reasonCode(CancelRequestReason.CHANGE_OF_MIND)
                    .statusAtRequest(FulfillmentStatus.PREPARING).requestedAt(LocalDateTime.now()).respondDueAt(due).build()));
        }
        Settlement settlement = seedSettlement("지난 공구", 1_000_000, SettlementStatus.PAID);
        jdbc.update("INSERT INTO settlement_tax_document (settlement_id, type, status, supply_amount, vat_amount, total_amount, "
                + "auto_confirm_at, created_at) VALUES (?, 'CREATOR_CASH_RECEIPT', 'SUBMITTED', 100000, 0, 100000, ?, ?)",
                settlement.getId(), due, LocalDateTime.now());

        JsonNode deadlines = json(sellerGet("/v1/seller/home/calendar?month=" + YearMonth.from(KstDates.today()))
                .andExpect(status().isOk())).get("deadlines");
        JsonNode cancel = only(deadlines, "CANCEL_RESPOND_DUE");
        assertThat(cancel.get("count").asLong()).isEqualTo(2);
        assertThat(cancel.get("targetId").asLong()).isEqualTo(groupBuy.getId());
        assertThat(cancel.get("date").asText()).isEqualTo(KstDates.today().toString());
        JsonNode receipt = only(deadlines, "CASH_RECEIPT_CONFIRM_DUE");
        assertThat(receipt.get("targetType").asText()).isEqualTo("SETTLEMENT");
        assertThat(receipt.get("targetId").asLong()).isEqualTo(settlement.getId());
        assertThat(receipt.get("counterpartyName").asText()).isEqualTo(creator.getShowroomName());
    }

    @Test
    @DisplayName("AK-7 — 게시물 등록 마감일이 할 일 · 달력 · 공구 상세에서 같은 날이다")
    void postDeadlineEverywhere() throws Exception {
        GroupBuy preparing = seedIn(GroupBuyStatus.PREPARING);
        LocalDate due = postDeadline.dateOf(preparing);

        JsonNode todos = json(creatorGet("/v1/creator/home").andExpect(status().isOk())).get("todos");
        JsonNode write = null;
        for (JsonNode todo : todos) {
            if ("GROUP_BUY_POST_WRITE".equals(todo.get("kind").asText())) {
                write = todo;
            }
        }
        assertThat(write).isNotNull();
        assertThat(write.get("dueLabel").asText()).isEqualTo("등록 마감 %02d.%02d".formatted(due.getMonthValue(), due.getDayOfMonth()));

        JsonNode deadlines = json(creatorGet("/v1/creator/home/calendar?month=" + YearMonth.from(due))
                .andExpect(status().isOk())).get("deadlines");
        assertThat(only(deadlines, "POST_DUE").get("date").asText()).isEqualTo(due.toString());
    }

    @Test
    @DisplayName("AK-19 — 상품별 판매액 · 리워드를 더하면 전체와 같다(옵션가 포함)")
    void perProductSales() throws Exception {
        purchase(creamVariant, 2);
        purchase(serumVariant, 1);

        JsonNode sales = json(creatorGet("/v1/creator/group-buys/" + groupBuy.getId()).andExpect(status().isOk())).get("sales");
        assertThat(sales.get("itemQuantities")).hasSize(2);
        long amount = 0;
        long reward = 0;
        for (JsonNode item : sales.get("itemQuantities")) {
            assertThat(item.get("amount").asLong()).isPositive();
            assertThat(item.get("myReward").asLong()).isPositive();
            amount += item.get("amount").asLong();
            reward += item.get("myReward").asLong();
        }
        assertThat(amount).isEqualTo(sales.get("amount").asLong());
        assertThat(reward).isEqualTo(sales.get("myReward").asLong());
    }

    @Test
    @DisplayName("AK-13 — 팔로워 구매 경험은 비율만 · 방문 시간대는 한국 시각 요일 × 시간대 · 팔로워와 주문이 없으면 null")
    void showroomStats() throws Exception {
        String url = "/v1/creator/showroom/stats";
        JsonNode empty = json(creatorGet(url).andExpect(status().isOk()));
        assertThat(empty.at("/purchaseExperience/followerPurchaseRate").isNull()).isTrue();
        assertThat(empty.at("/purchaseExperience/followerOrderShare").isNull()).isTrue();
        assertThat(empty.at("/visitHeatmap/rows")).hasSize(7);
        assertThat(empty.at("/visitHeatmap/totalVisits").asLong()).isZero();

        // 팔로워 2명 가운데 1명이 두 번 산다 — 구매 경험 50% · 주문은 모두 팔로워.
        follow(consumer.getId());
        follow(createConsumer("other", "다른팔로워").getId());
        purchase(creamVariant, 1);
        purchase(serumVariant, 1);
        LocalDate day = KstDates.today().minusDays(3);
        for (LocalTime time : List.of(LocalTime.of(5, 59), LocalTime.of(6, 0), LocalTime.of(21, 0), LocalTime.of(23, 59))) {
            jdbc.update("INSERT INTO SHOWROOM_VISIT (CREATOR_ID, VISITOR_KEY, SOURCE, VISITED_AT) VALUES (?, ?, 'APP_SEARCH', ?)",
                    creator.getId(), "v-" + time, KstDates.at(day, time));
        }

        JsonNode stats = json(creatorGet(url).andExpect(status().isOk()));
        assertThat(stats.at("/purchaseExperience/followerPurchaseRate").asDouble()).isEqualTo(50.0);
        assertThat(stats.at("/purchaseExperience/followerOrderShare").asDouble()).isEqualTo(100.0);
        JsonNode row = stats.at("/visitHeatmap/rows/" + day.getDayOfWeek().ordinal());
        assertThat(row.get("weekday").asText()).isEqualTo(day.getDayOfWeek().name());
        List<Long> visits = new ArrayList<>();
        row.get("visits").forEach(v -> visits.add(v.asLong()));
        assertThat(visits).containsExactly(1L, 1L, 0L, 0L, 0L, 0L, 2L);
        assertThat(stats.at("/visitHeatmap/totalVisits").asLong()).isEqualTo(4);
    }

    private void follow(Long userId) {
        jdbc.update("INSERT INTO creator_follow (user_id, creator_id, created_at) VALUES (?, ?, ?)", userId, creator.getId(),
                LocalDateTime.now().minusDays(1));
    }

    private static JsonNode only(JsonNode deadlines, String kind) {
        List<JsonNode> found = new ArrayList<>();
        deadlines.forEach(d -> {
            if (kind.equals(d.get("kind").asText())) {
                found.add(d);
            }
        });
        assertThat(found).as(kind).hasSize(1);
        return found.get(0);
    }
}
