package showroomz.api.delivery1229;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.entity.OrderShipment;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.domain.order.type.CancelRequestReason;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.OrderProductStatus;
import showroomz.domain.order.type.TrackingAlert;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.TrackSnapshot;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 4단계 AH-15 — 일부만 보낸 하위주문의 취소 · 환불 · 배송 이상 · 반품 신청이 송장(항목) 단위로 도는지. */
@DisplayName("[통합] 68 4단계 — 송장마다 취소 · 환불 · 배송 이상 · 반품")
class Delivery1229Stage4PartialShipmentIntegrationTest extends ClaimTestSupport {

    private static final int CREAM = 27_200;

    @Autowired
    private OrderShipmentRepository shipmentRepository;
    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("stage4-ops@showroomz.test", "김운영"));
    }

    /** 항목 1(크림)만 보낸 상품준비중 하위주문. */
    private OrderDeliveryGroup partlyShipped(String invoice) throws Exception {
        OrderDeliveryGroup group = preparingTwoItemGroup();
        ship(group, invoice, 1);
        return reload(group);
    }

    private void ship(OrderDeliveryGroup group, String invoice, int itemNo) throws Exception {
        registerShipments(List.of(Map.of("deliveryGroupId", group.getId(), "carrier", "CJ", "trackingNumber", invoice,
                "itemNos", List.of(itemNo)))).andExpect(jsonPath("$.succeeded").value(1));
    }

    private OrderShipment shipment(OrderDeliveryGroup group, String invoice) {
        return shipmentRepository.findByDeliveryGroupId(group.getId()).stream()
                .filter(s -> s.getTrackingNumber().equals(invoice)).findFirst().orElseThrow();
    }

    private void trackShipment(OrderDeliveryGroup group, String invoice, TrackSnapshot snapshot) {
        fulfillmentService.applyShipmentTracking(shipment(group, invoice), Optional.of(snapshot), batchNow(), 24, 7, true);
    }

    private void arrive(OrderDeliveryGroup group, String invoice, LocalDateTime at) {
        trackShipment(group, invoice, new TrackSnapshot(at, at, false, false));
    }

    private int priceOf(OrderDeliveryGroup group, int itemNo) {
        OrderProduct item = items(group).get(itemNo - 1);
        return item.getPrice() * item.getQuantity();
    }

    private List<Integer> refunds(OrderDeliveryGroup group) {
        return refundTasks(group).stream().map(row -> ((Number) row.get("REFUND_AMOUNT")).intValue()).toList();
    }

    private ResultActions adminGet(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin));
    }

    @Test
    @DisplayName("[0101 4-1] 주문 목록 · 상세 — 송장마다 · 보낸 상품 수 · 일부만 보내도 송장 수정 · 제외된 행의 상품 · 배송 이상 조건 = 요약 숫자")
    void partnerOrderRows() throws Exception {
        OrderDeliveryGroup group = partlyShipped("619000000001");
        com.fasterxml.jackson.databind.JsonNode row = rowOf(group, "");
        assertThat(row.get("itemCount").asInt()).isEqualTo(2);
        assertThat(row.get("shippedItemCount").asInt()).isEqualTo(1);
        assertThat(row.at("/shipments/0/trackingNumber").asText()).isEqualTo("619000000001");
        orderDetail(group.getId()).andExpect(jsonPath("$.actions.canUpdateInvoice").value(true))
                .andExpect(jsonPath("$.claims").isEmpty());

        // 같은 송장을 다시 — 어느 상품이 빠졌는지 함께 온다
        registerShipments(List.of(Map.of("deliveryGroupId", group.getId(), "carrier", "CJ", "trackingNumber", "619000000009",
                "itemNos", List.of(1)))).andExpect(jsonPath("$.skipped[0].itemNos[0]").value(1));

        OrderDeliveryGroup back = returning(shippingGroup("619000000002"));
        long issues = json(sellerGet("/v1/seller/orders/summary")).findValue("deliveryIssue").asLong();
        assertThat(issues).isEqualTo(1);
        sellerGet("/v1/seller/orders?tab=ALL&deliveryIssue=true").andExpect(status().isOk())
                .andExpect(jsonPath("$.pageInfo.totalResults").value(issues))
                .andExpect(jsonPath("$.content[0].deliveryGroupId").value(back.getId()));
    }

    @Test
    @DisplayName("[0101 4-1] 주문 상세 claims — 이 하위주문에 걸린 반품 · 교환과 진행 상태")
    void partnerOrderClaims() throws Exception {
        OrderDeliveryGroup group = deliveredGroup(creamVariant, 1);
        Long claimId = returnClaim(group);
        orderDetail(group.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.claims.length()").value(1))
                .andExpect(jsonPath("$.claims[0].claimId").value(claimId))
                .andExpect(jsonPath("$.claims[0].type").value("RETURN"))
                .andExpect(jsonPath("$.claims[0].statusLabel").isNotEmpty());
    }

    private com.fasterxml.jackson.databind.JsonNode rowOf(OrderDeliveryGroup group, String query) throws Exception {
        for (com.fasterxml.jackson.databind.JsonNode row : json(sellerGet("/v1/seller/orders?tab=ALL" + query)).get("content")) {
            if (row.get("deliveryGroupId").asLong() == group.getId()) {
                return row;
            }
        }
        throw new AssertionError("목록에 없다: " + group.getId());
    }

    @Test
    @DisplayName("6번 — 판매 취소는 남은 상품만: 보낸 상품은 그대로 · 상품 금액만 환불(배송비 제외) · 하위주문은 배송중으로")
    void sellerCancelsOnlyUnshipped() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000001");
        directCancel(List.of(group.getId()), "DEFECT", "품절이라 남은 상품을 취소했어요").andExpect(status().isOk())
                .andExpect(jsonPath("$.succeeded").value(1));

        OrderDeliveryGroup after = reload(group);
        assertThat(after.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);
        assertThat(after.getTrackingNumber()).isEqualTo("610000000001");
        assertThat(items(group)).extracting(OrderProduct::getStatus)
                .containsExactly(OrderProductStatus.PAID, OrderProductStatus.CANCELLED);
        assertThat(refunds(group)).containsExactly(priceOf(group, 2));

        // 소비자 취소 상세 — 취소 시각은 항목의 것, 환불액에 배송비가 없다.
        Long cancelledItem = items(group).get(1).getId();
        userGet("/v1/user/orders/" + group.getOrder().getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.orderProductId == " + cancelledItem + ")].status").value("CANCELLED"));
    }

    @Test
    @DisplayName("6번 — 운영자 취소도 남은 상품만 환불한다")
    void adminCancelsOnlyUnshipped() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000002");
        jdbc.update("UPDATE order_delivery_group SET ship_due_at = ?, overdue_notice_count = 5 WHERE delivery_group_id = ?",
                LocalDateTime.now().minusDays(10), group.getId());
        mockMvc.perform(post("/v1/admin/orders/groups/" + group.getId() + "/cancel").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("reasonCode", "DEFECT", "consumerMessage", "남은 상품을 취소했어요"))))
                .andExpect(status().isOk());
        assertThat(refunds(group)).containsExactly(priceOf(group, 2));
        assertThat(items(group).get(0).getStatus()).isEqualTo(OrderProductStatus.PAID);
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);
    }

    @Test
    @DisplayName("3 · 5번 — 보낸 상품이 먼저 도착하고 남은 상품의 취소가 승인되면 배송완료 · 구매확정은 취소 시각부터")
    void approveAfterArrival() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000003");
        LocalDateTime arrivedAt = batchNow().minusDays(3);
        arrive(group, "610000000003", arrivedAt);
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.PREPARING);

        var request = seedCancelRequest(group, List.of(items(group).get(1)), CancelRequestReason.CHANGE_OF_MIND, null,
                LocalDateTime.now().withNano(0));
        approve(request.getId()).andExpect(status().isOk());

        OrderDeliveryGroup after = reload(group);
        assertThat(after.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.DELIVERED);
        assertThat(after.getDeliveredAt()).isEqualTo(arrivedAt);
        assertThat(after.confirmBaseAt()).isAfter(arrivedAt.plusDays(2));
    }

    @Test
    @DisplayName("7 · 13번 — 송장 하나만 반송되면 그 송장의 상품만 환불, 마지막 송장까지 반송되면 배송비를 더하고 하위주문을 닫는다")
    void returnedShipments() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000004");
        ship(group, "610000000005", 2);
        LocalDateTime now = batchNow();
        TrackSnapshot detected = new TrackSnapshot(now.minusHours(2), null, true, false);
        TrackSnapshot completed = new TrackSnapshot(now.minusHours(1), null, true, true);

        trackShipment(group, "610000000004", detected);
        adminGet("/v1/admin/orders?tab=DELIVERY_ISSUE").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].groups[0].trackingNumber").value("610000000004"));
        adminGet("/v1/admin/order-exceptions?tab=DELIVERY").andExpect(status().isOk());
        trackShipment(group, "610000000004", completed);
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);
        assertThat(refunds(group)).containsExactly(priceOf(group, 1));
        assertThat(items(group).get(0).getCancelType()).isEqualTo(OrderCancelType.RETURNED_TO_SENDER);

        trackShipment(group, "610000000005", detected);
        trackShipment(group, "610000000005", completed);
        OrderDeliveryGroup closed = reload(group);
        assertThat(closed.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.CANCELLED);
        assertThat(refunds(group)).containsExactly(priceOf(group, 1), priceOf(group, 2) + closed.getDeliveryFee());
    }

    @Test
    @DisplayName("7 · 13번 — 배송 조회 멈춤의 환불 선택과 처리도 그 송장만")
    void stallChoicePerShipment() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000006");
        ship(group, "610000000007", 2);
        LocalDateTime stale = batchNow().minusDays(9);
        trackShipment(group, "610000000006", new TrackSnapshot(stale, null, false, false));
        OrderShipment stalled = shipment(group, "610000000006");
        assertThat(stalled.getTrackingAlert()).isEqualTo(TrackingAlert.STALLED);
        assertThat(reload(group).getTrackingAlert()).isNull();
        adminGet("/v1/admin/orders?trackingAlert=STALLED").andExpect(jsonPath("$.content.length()").value(1));

        String choice = "/v1/user/orders/groups/" + group.getId() + "/stall-choice";
        userPost(choice, Map.of("choice", "REFUND", "shipmentId", stalled.getId())).andExpect(status().isConflict());
        jdbc.update("UPDATE order_shipment SET stall_choice_open_at = ? WHERE shipment_id = ?",
                LocalDateTime.now().minusMinutes(1), stalled.getId());
        userGet(choice).andExpect(jsonPath("$.state").value("OPEN")).andExpect(jsonPath("$.shipmentId").value(stalled.getId()));
        userPost(choice, Map.of("choice", "REFUND", "shipmentId", stalled.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHOSEN"));

        sellerPost(SELLER_ORDERS + "/" + group.getId() + "/stall-refund?shipmentId=" + stalled.getId(), Map.of())
                .andExpect(status().isOk());
        assertThat(refunds(group)).containsExactly(priceOf(group, 1));
        assertThat(items(group)).extracting(OrderProduct::getStatus)
                .containsExactly(OrderProductStatus.CANCELLED, OrderProductStatus.PAID);
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);
    }

    @Test
    @DisplayName("8번 — 송장 지우기: 고른 상품만 상품준비중으로 · 기한 그대로 · 이력 · 남는 상품이 없거나 집화됐으면 409")
    void unship() throws Exception {
        OrderDeliveryGroup group = preparingTwoItemGroup();
        registerShipment(group.getId(), "CJ", "610000000008").andExpect(jsonPath("$.succeeded").value(1));
        Long shipmentId = shipment(group, "610000000008").getId();
        unship(group, shipmentId, "1,2").andExpect(status().isConflict());
        unship(group, shipmentId, "2").andExpect(status().isOk()).andExpect(jsonPath("$.shipments.length()").value(1));

        OrderDeliveryGroup after = reload(group);
        assertThat(after.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.PREPARING);
        assertThat(after.getShipDueAt()).isEqualTo(group.getShipDueAt());
        assertThat(items(group)).extracting(OrderProduct::isShipped).containsExactly(true, false);
        assertThat(historyCount(group, FulfillmentEventType.INVOICE_UPDATED)).isEqualTo(1);

        ship(group, "610000000009", 2);
        jdbc.update("UPDATE order_shipment SET picked_up_at = ? WHERE tracking_number = '610000000009'", LocalDateTime.now());
        unship(group, shipment(group, "610000000009").getId(), "2").andExpect(status().isConflict());
    }

    private ResultActions unship(OrderDeliveryGroup group, Long shipmentId, String itemNos) throws Exception {
        return mockMvc.perform(delete(SELLER_ORDERS + "/" + group.getId() + "/shipments/" + shipmentId + "/items")
                .param("itemNos", itemNos.split(",")).header(HttpHeaders.AUTHORIZATION, brandToken));
    }

    @Test
    @DisplayName("14번 — 먼저 도착한 상품은 하위주문이 상품준비중이어도 반품 신청 · 아직 안 간 상품은 409 · 마지막 도착 때 타이머는 멈춘 채 시작")
    void claimArrivedItem() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000010");
        List<OrderProduct> lines = items(group);
        userPost(USER_CLAIMS, claimBody(group, "RETURN", "DAMAGED_OR_DEFECTIVE", lines.get(0).getId(), 1, null)).andExpect(status().is4xxClientError());
        arrive(group, "610000000010", batchNow().minusHours(3));

        String detail = "/v1/user/orders/" + group.getOrder().getId();
        userGet(detail).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.orderProductId == " + lines.get(0).getId() + ")].status").value("DELIVERED"))
                .andExpect(jsonPath("$.items[?(@.orderProductId == " + lines.get(1).getId() + ")].status").value("PREPARING"));
        userGet(detail + "/items/" + lines.get(1).getId() + "/tracking")
                .andExpect(jsonPath("$.state").value("NOT_SHIPPED")).andExpect(jsonPath("$.trackingNumber").doesNotExist());

        userPost(USER_CLAIMS, claimBody(group, "RETURN", "DAMAGED_OR_DEFECTIVE", lines.get(1).getId(), 1, null)).andExpect(status().isConflict());
        userPost(USER_CLAIMS, claimBody(group, "RETURN", "DAMAGED_OR_DEFECTIVE", lines.get(0).getId(), 1, null)).andExpect(status().is2xxSuccessful());

        ship(group, "610000000011", 2);
        arrive(group, "610000000011", batchNow().minusHours(1));
        OrderDeliveryGroup delivered = reload(group);
        assertThat(delivered.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.DELIVERED);
        assertThat(delivered.getConfirmPausedAt()).isNotNull();
    }

    @Test
    @DisplayName("8 · 9 · 11번 — 배송완료일은 송장마다 고친다 · 대표가 아닌 송장으로도 검색 · 다른 주문의 같은 송장번호는 막는다")
    void adminPerShipment() throws Exception {
        OrderDeliveryGroup group = partlyShipped("610000000012");
        ship(group, "610000000013", 2);
        LocalDateTime first = batchNow().minusHours(1);
        jdbc.update("UPDATE order_shipment SET shipped_at = ? WHERE delivery_group_id = ?", first.minusDays(5), group.getId());
        arrive(group, "610000000012", first.minusDays(2));
        arrive(group, "610000000013", first);
        adminGet("/v1/admin/orders?searchType=TRACKING_NUMBER&keyword=610000000012").andExpect(jsonPath("$.content.length()").value(1));

        String url = "/v1/admin/orders/groups/" + group.getId() + "/delivered-at";
        LocalDateTime corrected = first.minusDays(1);
        mockMvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("deliveredAt", jsonTime(corrected), "reason", "수령일 이의")))).andExpect(status().isBadRequest());
        mockMvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("deliveredAt", jsonTime(corrected), "reason", "수령일 이의",
                        "shipmentId", shipment(group, "610000000013").getId())))).andExpect(status().isOk());
        assertThat(reload(group).getDeliveredAt()).isEqualTo(corrected);

        OrderDeliveryGroup sending = partlyShipped("610000000014");
        ship(sending, "610000000015", 2);
        OrderDeliveryGroup other = preparingGroup();
        registerShipment(other.getId(), "CJ", "610000000014").andExpect(jsonPath("$.succeeded").value(0))
                .andExpect(jsonPath("$.skipped[0].code").value("INVOICE_DUPLICATE"));
    }
}
