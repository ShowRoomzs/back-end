package showroomz.api.delivery1229;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.seller.order.SellerOrderTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderShipmentRepository;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.TrackSnapshot;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 68 계획 4단계 — 상품마다 다른 송장(AH-15) · 송장 입력 양식(AH-16).
 */
@DisplayName("[통합] 68 4단계 — 상품마다 다른 송장")
class Delivery1229Stage4ShipmentIntegrationTest extends SellerOrderTestSupport {

    @Autowired
    private OrderShipmentRepository shipmentRepository;

    private Map<String, Object> row(Long groupId, String carrier, String trackingNumber, List<Integer> itemNos) {
        return Map.of("deliveryGroupId", groupId, "carrier", carrier, "trackingNumber", trackingNumber, "itemNos", itemNos);
    }

    @Test
    @DisplayName("요청서 2 · 3 · 11번 — 항목 하나만 보내면 상품준비중 그대로 · 나머지까지 보내면 배송중 · 상세에 송장 2장과 「보낸 수 / 전체」")
    void partialThenFull() throws Exception {
        OrderDeliveryGroup group = preparingTwoItemGroup();

        registerShipments(List.of(row(group.getId(), "CJ", "611122223333", List.of(1))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeeded").value(1));
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.PREPARING);
        orderDetail(group.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.shippedItemCount").value(1))
                .andExpect(jsonPath("$.shipments.length()").value(1))
                .andExpect(jsonPath("$.shipments[0].items[0].itemNo").value(1))
                .andExpect(jsonPath("$.shipments[0].items[0].productOrderNumber").value(group.getSubOrderNumber() + "-1"));

        // 같은 항목을 다시 보내면 거부 — 줄 단위 사유.
        registerShipments(List.of(row(group.getId(), "CJ", "622233334444", List.of(1))))
                .andExpect(jsonPath("$.succeeded").value(0))
                .andExpect(jsonPath("$.skipped[0].code").value("ITEM_ALREADY_SHIPPED"));

        registerShipments(List.of(row(group.getId(), "HANJIN", "512345678901", List.of(2))))
                .andExpect(jsonPath("$.succeeded").value(1));
        OrderDeliveryGroup shipped = reload(group);
        assertThat(shipped.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);
        assertThat(shipped.getTrackingNumber()).isEqualTo("512345678901"); // 대표 송장 = 마지막 송장
        orderDetail(group.getId())
                .andExpect(jsonPath("$.shippedItemCount").value(2))
                .andExpect(jsonPath("$.shipments.length()").value(2));
        assertThat(items(group)).allMatch(OrderProduct::isShipped);
    }

    @Test
    @DisplayName("요청서 9번 — 같은 하위주문의 두 항목이 같은 송장번호면 한 장으로 묶는다 · 항목 번호를 비우면 보내지 않은 항목 전부")
    void sameInvoiceMerges() throws Exception {
        OrderDeliveryGroup group = preparingTwoItemGroup();
        registerShipments(List.of(row(group.getId(), "CJ", "633344445555", List.of(1))));
        registerShipment(group.getId(), "CJ", "633344445555").andExpect(jsonPath("$.succeeded").value(1));
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);
        assertThat(shipmentRepository.findByDeliveryGroupId(group.getId())).hasSize(1);
    }

    @Test
    @DisplayName("요청서 3 · 5번 — 송장이 2장이면 둘 다 도착해야 배송완료 · 배송완료 시각은 마지막 도착")
    void deliveredWhenAllArrive() throws Exception {
        OrderDeliveryGroup group = preparingTwoItemGroup();
        registerShipments(List.of(row(group.getId(), "CJ", "644455556666", List.of(1))));
        registerShipments(List.of(row(group.getId(), "CJ", "655566667777", List.of(2))));
        OrderDeliveryGroup shipping = reload(group);

        LocalDateTime later = batchNow().minusHours(1);
        LocalDateTime earlier = batchNow().minusHours(5);
        // 송장이 여러 장이면 대표 송장을 포함해 송장마다 추적한다.
        assertThat(fulfillmentService.findTrackingTargets(0L, 10)).extracting(OrderDeliveryGroup::getId)
                .doesNotContain(group.getId());
        assertThat(fulfillmentService.findShipmentTrackingTargets(0L, 10)).extracting(s -> s.getTrackingNumber())
                .containsExactly("644455556666", "655566667777");
        track(shipping, new TrackSnapshot(later, later, false, false), batchNow()); // 대표 송장 먼저 도착
        assertThat(reload(group).getFulfillmentStatus()).isEqualTo(FulfillmentStatus.SHIPPING);

        var remaining = fulfillmentService.findShipmentTrackingTargets(0L, 10);
        assertThat(remaining).extracting(s -> s.getTrackingNumber()).containsExactly("644455556666");
        fulfillmentService.applyShipmentTracking(remaining.get(0),
                java.util.Optional.of(new TrackSnapshot(earlier, earlier, false, false)), batchNow(), 24, 7, true);
        OrderDeliveryGroup delivered = reload(group);
        assertThat(delivered.getFulfillmentStatus()).isEqualTo(FulfillmentStatus.DELIVERED);
        assertThat(delivered.getDeliveredAt()).isEqualTo(later);
    }

    @Test
    @DisplayName("요청서 8번 — 송장 수정에서 고른 항목만 새 송장으로 옮긴다 · 등록 시각(발송 기한 판정값)은 그대로")
    void moveItemToNewInvoice() throws Exception {
        OrderDeliveryGroup group = preparingTwoItemGroup();
        registerShipment(group.getId(), "CJ", "666677778888").andExpect(jsonPath("$.succeeded").value(1));
        var before = shipmentRepository.findByDeliveryGroupId(group.getId()).get(0);

        sellerPatch(SELLER_ORDERS + "/" + group.getId() + "/shipment", Map.of("carrier", "HANJIN",
                "trackingNumber", "523456789012", "shipmentId", before.getId(), "itemNos", List.of(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipments.length()").value(2));
        var after = shipmentRepository.findByDeliveryGroupId(group.getId());
        assertThat(after).hasSize(2);
        assertThat(after).allMatch(s -> s.getShippedAt().equals(before.getShippedAt()));
        assertThat(reload(group).getTrackingNumber()).isIn("666677778888", "523456789012");
    }

    @Test
    @DisplayName("요청서 10번 · AH-16 — 상품주문번호로 적은 줄은 항목마다 · 같은 주문 같은 송장은 합침 · 한 주문에 송장 2개는 모두 제외 · 빈 줄 건너뜀")
    void uploadClassification() throws Exception {
        OrderDeliveryGroup items = preparingTwoItemGroup();
        OrderDeliveryGroup merged = preparingGroup();
        OrderDeliveryGroup conflict = preparingGroup();
        String itemsNo = items.getSubOrderNumber();
        byte[] file = shipmentXlsx(List.of(
                new String[]{itemsNo + "-1", "CJ대한통운", "677788889999"},
                new String[]{itemsNo + "-2", "CJ대한통운", "688899990000"},
                new String[]{itemsNo + "-3", "CJ대한통운", "699900001111"},
                new String[]{merged.getSubOrderNumber(), "CJ대한통운", "700011112222"},
                new String[]{merged.getSubOrderNumber(), "CJ대한통운", "700011112222"},
                new String[]{conflict.getSubOrderNumber(), "CJ대한통운", "711122223333"},
                new String[]{conflict.getSubOrderNumber(), "CJ대한통운", "722233334444"},
                new String[]{itemsNo + "-9", "", ""}));
        uploadShipments(brandToken, file).andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedRows").value(1))
                .andExpect(jsonPath("$.skippedBlankRows").value(1))
                .andExpect(jsonPath("$.validRows").value(3))
                .andExpect(jsonPath("$.rows[0].itemNos[0]").value(1))
                .andExpect(jsonPath("$.rows[1].itemNos[0]").value(2))
                .andExpect(jsonPath("$.rows[2].errorCode").value("ITEM_NOT_IN_ORDER"))
                .andExpect(jsonPath("$.rows[3].itemNos").doesNotExist())
                .andExpect(jsonPath("$.rows[4].errorCode").value("MULTIPLE_INVOICES"))
                .andExpect(jsonPath("$.rows[5].errorCode").value("MULTIPLE_INVOICES"));
    }
}
