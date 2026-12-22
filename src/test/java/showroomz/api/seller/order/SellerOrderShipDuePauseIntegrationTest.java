package showroomz.api.seller.order;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.service.BusinessDayCalculator;
import showroomz.domain.order.service.OrderCancelRequestService;
import showroomz.domain.order.type.CancelRejectReason;
import showroomz.domain.order.type.CancelRequestReason;
import showroomz.support.IntegrationTest;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * 취소 요청 검토 중 발송기한 멈춤(1220 수정계획 3-1 · 요청 L) — 요청에서 멈추고, 거부 · 철회 · 일부 승인으로 발송이 다시 열리면
 * 남은 영업 시간부터 이어서 센다. 시간 계산 자체는 {@code ShipDuePauseTest}가 본다.
 */
@IntegrationTest
class SellerOrderShipDuePauseIntegrationTest extends SellerOrderTestSupport {

    @Autowired private OrderCancelRequestService cancelRequestService;
    @Autowired private BusinessDayCalculator calculator;

    @Test
    @DisplayName("요청 → 멈춤(화면 남은 시간 · 기한 초과에서 빠짐) → 거부 → 멈춘 영업 시간만큼 기한이 밀린다")
    void rejectResumes() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        OrderDeliveryGroup group = preparingGroup();
        LocalDateTime requestedAt = now.minusDays(5);
        LocalDateTime dueAt = now.minusDays(1);
        backdateShipDueAt(group, dueAt);
        sellerGet(SELLER_ORDERS + "/summary").andExpect(jsonPath("$.actionBar.shipOverdue").value(1));

        OrderCancelRequest request = request(group, items(group), requestedAt);

        OrderDeliveryGroup paused = reload(group);
        assertThat(paused.getShipDuePausedAt()).isEqualTo(requestedAt);
        assertThat(paused.getShipDueAt()).isEqualTo(dueAt);
        long remaining = calculator.businessSecondsBetween(requestedAt, dueAt);
        orderDetail(group.getId())
                .andExpect(jsonPath("$.timeline.shipDuePaused").value(true))
                .andExpect(jsonPath("$.timeline.shipDueRemainingMinutes").value(remaining / 60));
        sellerGet(SELLER_ORDERS + "/summary").andExpect(jsonPath("$.actionBar.shipOverdue").value(0));

        cancelRequestService.reject(request.getId(), brand.seller().getId(), CancelRejectReason.values()[0], "이미 포장했어요", now);

        OrderDeliveryGroup resumed = reload(group);
        assertThat(resumed.getShipDuePausedAt()).isNull();
        assertThat(resumed.getShipDueAt()).isEqualTo(calculator.plusBusinessSeconds(now, remaining)).isAfter(now);
        orderDetail(group.getId())
                .andExpect(jsonPath("$.timeline.shipDuePaused").value(false))
                .andExpect(jsonPath("$.timeline.shipDueRemainingMinutes").value(nullValue()));
    }

    @Test
    @DisplayName("철회 · 일부 승인도 다시 센다")
    void withdrawAndPartialApprovalResume() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        LocalDateTime requestedAt = now.minusDays(5);
        LocalDateTime dueAt = now.minusDays(1);
        LocalDateTime expected = calculator.plusBusinessSeconds(now, calculator.businessSecondsBetween(requestedAt, dueAt));

        OrderDeliveryGroup withdrawn = preparingGroup();
        backdateShipDueAt(withdrawn, dueAt);
        OrderCancelRequest first = request(withdrawn, items(withdrawn), requestedAt);
        cancelRequestService.withdraw(consumer.getId(), withdrawn.getOrder().getId(), first.getId(), now);
        assertThat(reload(withdrawn).getShipDuePausedAt()).isNull();
        assertThat(reload(withdrawn).getShipDueAt()).isEqualTo(expected);

        OrderDeliveryGroup partial = preparingTwoItemGroup();
        backdateShipDueAt(partial, dueAt);
        OrderCancelRequest second = request(partial, List.of(itemOf(partial, creamVariant)), requestedAt);
        cancelRequestService.approve(second.getId(), brand.seller().getId(), now);
        assertThat(reload(partial).getShipDuePausedAt()).isNull();
        assertThat(reload(partial).getShipDueAt()).isEqualTo(expected);
    }

    @Test
    @DisplayName("요청할 때 이미 지난 기한은 거부해도 그대로다 — 취소 요청으로 지연이 지워지지 않는다")
    void overdueStaysOverdue() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        OrderDeliveryGroup group = preparingGroup();
        LocalDateTime dueAt = now.minusDays(3);
        backdateShipDueAt(group, dueAt);

        OrderCancelRequest request = request(group, items(group), now.minusDays(1));
        orderDetail(group.getId()).andExpect(jsonPath("$.timeline.shipDueRemainingMinutes").value(0));
        cancelRequestService.reject(request.getId(), brand.seller().getId(), CancelRejectReason.values()[0], "이미 포장했어요", now);

        assertThat(reload(group).getShipDueAt()).isEqualTo(dueAt);
    }

    @Test
    @DisplayName("공구 진행 중에 멈췄는데 공구가 끝나면 — 기한이 생기고 멈춘 시각은 공구 종료로 옮겨 약정 일수를 그대로 쓴다")
    void groupBuyClosesWhilePaused() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        OrderDeliveryGroup group = preparingGroup();
        OrderCancelRequest request = request(group, items(group), now.minusDays(4));
        assertThat(reload(group).getShipDueAt()).isNull();

        LocalDateTime endedAt = now.minusDays(2);
        closeGroupBuy(endedAt);

        OrderDeliveryGroup paused = reload(group);
        LocalDateTime dueAt = calculator.dueAt(endedAt, SHIPPING_LEAD_DAYS);
        assertThat(paused.getShipDueAt()).isEqualTo(dueAt);
        assertThat(paused.getShipDuePausedAt()).isEqualTo(endedAt);

        cancelRequestService.reject(request.getId(), brand.seller().getId(), CancelRejectReason.values()[0], "이미 포장했어요", now);
        assertThat(reload(group).getShipDueAt())
                .isEqualTo(calculator.plusBusinessSeconds(now, calculator.businessSecondsBetween(endedAt, dueAt)));
    }

    private OrderCancelRequest request(OrderDeliveryGroup group, List<OrderProduct> targets, LocalDateTime at) {
        return cancelRequestService.request(consumer.getId(), group.getOrder().getId(), group.getId(),
                targets.stream().map(OrderProduct::getId).toList(), CancelRequestReason.CHANGE_OF_MIND, null, at);
    }
}
