package showroomz.api.delivery1229;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 5단계 — 주문 · 반품·교환 「처리할 일」 · 한 칸 검색 · 받는 사람 마스킹 해제(AH-18 · AH-21 · AH-28). */
@DisplayName("[통합] 68 5단계 — 처리할 일 · 한 칸 검색 · 마스킹 해제")
class Delivery1229Stage5TodoIntegrationTest extends ClaimTestSupport {

    private static final String ORDERS = "/v1/admin/orders";
    private static final String REFUNDS = "/v1/admin/refunds";
    private static final String CLAIMS = "/v1/admin/claims";
    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("stage5-todo@showroomz.test", "김운영"));
    }

    @Test
    @DisplayName("AH-18 ② — 주문 처리할 일: 알림 3회 뒤의 발송 기한 · 응답 없는 취소 요청 · 고른 지 3영업일 지난 환불, 기한 순 · 요약 · 홈과 같은 건수")
    void orderTodos() throws Exception {
        OrderDeliveryGroup late = paidGroup();
        jdbc.update("UPDATE order_delivery_group SET ship_due_at = ?, overdue_notice_count = 2 WHERE delivery_group_id = ?",
                LocalDateTime.now().minusDays(5), late.getId());
        adminGet(ORDERS + "/todo").andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
        jdbc.update("UPDATE order_delivery_group SET overdue_notice_count = 3 WHERE delivery_group_id = ?", late.getId());

        OrderDeliveryGroup stalled = shippingGroup(newInvoice());
        jdbc.update("UPDATE order_delivery_group SET tracking_alert = 'STALLED', stall_choice = 'REFUND', stall_choice_at = ? "
                + "WHERE delivery_group_id = ?", LocalDateTime.now().minusDays(1), stalled.getId());
        adminGet(ORDERS + "?tab=DELIVERY_ISSUE").andExpect(jsonPath("$.content.length()").value(1));
        adminGet(ORDERS + "/todo").andExpect(jsonPath("$.content.length()").value(1));
        jdbc.update("UPDATE order_delivery_group SET stall_choice_at = ? WHERE delivery_group_id = ?",
                LocalDateTime.now().minusDays(30), stalled.getId());
        adminPost("/v1/admin/record-memos/ORDER", Map.of("targetIds", List.of(late.getId()), "content", "브랜드와 통화"))
                .andExpect(status().isOk());

        adminGet(ORDERS + "/todo").andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].kind").value("STALL_CHOICE_OVERDUE"))
                .andExpect(jsonPath("$.content[0].stallChoiceLabel").value("환불"))
                .andExpect(jsonPath("$.content[1].kind").value("SHIP_OVERDUE"))
                .andExpect(jsonPath("$.content[1].overdueBusinessDays").isNumber())
                .andExpect(jsonPath("$.content[1].groupBuyTitle").isNotEmpty())
                .andExpect(jsonPath("$.content[1].lastMemo.content").value("브랜드와 통화"));
        adminGet(ORDERS + "/todo?kind=SHIP_OVERDUE").andExpect(jsonPath("$.content.length()").value(1));
        adminGet(ORDERS + "/todo?marketId=999999").andExpect(jsonPath("$.content.length()").value(0));
        // 처리할 일로 넘어간 건은 배송 이상 탭에서 빠진다.
        adminGet(ORDERS + "?tab=DELIVERY_ISSUE").andExpect(jsonPath("$.content.length()").value(0));
        adminGet(ORDERS + "/summary").andExpect(jsonPath("$.todoCount").value(2))
                .andExpect(jsonPath("$.tabCounts.DELIVERY_ISSUE").value(0));
        adminGet("/v1/admin/badges").andExpect(status().isOk()).andExpect(jsonPath("$.transactions").value(2));
    }

    @Test
    @DisplayName("AH-21 ① ② — 한 칸 검색은 기간 · 탭을 무시하고 두 글자부터 · 연락처 뒤 4자리 · 송장 · 취소 종류 조건")
    void orderOneBoxAndCancelType() throws Exception {
        String invoice = newInvoice();
        OrderDeliveryGroup shipped = shippingGroup(invoice);
        jdbc.update("UPDATE orders SET recipient_phone = '01011118842', recipient_name = '남궁민지', paid_at = ? WHERE order_id = ?",
                LocalDateTime.now().minusYears(2), shipped.getOrder().getId());
        OrderDeliveryGroup cancelled = paidGroup();
        directCancel(List.of(cancelled.getId()), "SOLD_OUT", "품절이라 보낼 수 없어요").andExpect(status().isOk());

        String recent = "&tab=CANCEL&from=" + java.time.LocalDate.now().minusDays(7) + "&to=" + java.time.LocalDate.now();
        for (String q : List.of("궁민", "8842", invoice, shipped.getOrder().getOrderNumber())) {
            adminGet(ORDERS + "?q=" + q + recent).andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].orderId").value(shipped.getOrder().getId()));
        }
        adminGet(ORDERS + "?q=남").andExpect(jsonPath("$.content.length()").value(0));

        adminGet(ORDERS + "?cancelType=SELLER_DIRECT").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].groups[0].cancel.cancelTypeLabel").value("브랜드 취소"))
                .andExpect(jsonPath("$.content[0].groups[0].cancel.cancelledAt").isNotEmpty())
                .andExpect(jsonPath("$.content[0].groups[0].refund.statusLabel").isNotEmpty());
        adminGet(ORDERS + "?cancelType=CONSUMER").andExpect(jsonPath("$.content.length()").value(0));
        adminGet(ORDERS + "?q=8842").andExpect(jsonPath("$.content[0].groups[0].purchaseConfirm.basis").value("SHIPPED"))
                .andExpect(jsonPath("$.content[0].groups[0].shippedItemCount").value(1))
                .andExpect(jsonPath("$.content[0].groups[0].shipments.length()").value(0));
    }

    @Test
    @DisplayName("AH-21 ④ ⑤ — 받는 사람 정보는 메모까지 가리고, 사유를 골라 열면 이 운영자에게만 · 이력에 남고 · 잠그면 다시 가린다")
    void unmaskRecipient() throws Exception {
        OrderDeliveryGroup group = paidGroup();
        Long orderId = group.getOrder().getId();
        jdbc.update("UPDATE orders SET recipient_phone = '01011118842', delivery_memo = '문 앞에 두세요' WHERE order_id = ?", orderId);
        String detail = ORDERS + "/" + orderId;

        adminGet(detail).andExpect(jsonPath("$.recipient.memo").doesNotExist())
                .andExpect(jsonPath("$.recipient.hasMemo").value(true))
                .andExpect(jsonPath("$.recipient.detailAddress").doesNotExist())
                .andExpect(jsonPath("$.recipient.privacy.unmasked").value(false))
                .andExpect(jsonPath("$.groups[0].deliveryFee").isNumber());
        adminPost(detail + "/privacy-unmask", Map.of()).andExpect(status().isBadRequest());
        adminPost(detail + "/privacy-unmask", Map.of("reason", "DELIVERY_ACCIDENT")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recipient.phone").value("010-1111-8842"))
                .andExpect(jsonPath("$.recipient.memo").value("문 앞에 두세요"))
                .andExpect(jsonPath("$.recipient.privacy.unmasked").value(true))
                .andExpect(jsonPath("$.recipient.privacy.operatorName").value("김운영"));
        String other = adminToken(fixture.createAdmin("stage5-other@showroomz.test", "이운영"));
        mockMvc.perform(get(detail).header(HttpHeaders.AUTHORIZATION, other))
                .andExpect(jsonPath("$.recipient.privacy.unmasked").value(false))
                .andExpect(jsonPath("$.recipient.memo").doesNotExist());

        adminPost(detail + "/privacy-lock", Map.of()).andExpect(status().isNoContent());
        adminGet(detail).andExpect(jsonPath("$.recipient.privacy.unmasked").value(false))
                .andExpect(jsonPath("$.groups[0].history[?(@.eventType == 'RECIPIENT_UNMASKED')].actorName").value("김운영"))
                .andExpect(jsonPath("$.groups[0].history[?(@.eventType == 'RECIPIENT_UNMASKED')].detail").value("배송 사고"));
        adminPost(ORDERS + "/999999/privacy-unmask", Map.of("reason", "CS_RESPONSE")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("AH-28 ① — 반품·교환 처리할 일: 교환 검수 무응답은 알림 3회 뒤 · 탈퇴 브랜드 검수 · 반려 이의, 요약 · 메뉴 숫자와 같다")
    void claimTodos() throws Exception {
        OrderDeliveryGroup group = deliveredGroup(creamVariant, 1);
        Long exchange = received(exchangeClaim(group, addSamePriceVariant(creamVariant, 5)));
        jdbc.update("UPDATE order_claim SET inspect_due_at = ?, inspect_notice_count = 2 WHERE claim_id = ?",
                LocalDateTime.now().minusDays(4), exchange);
        adminGet(CLAIMS + "/todo").andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
        jdbc.update("UPDATE order_claim SET inspect_notice_count = 3 WHERE claim_id = ?", exchange);

        OrderDeliveryGroup returned = deliveredGroup(creamVariant, 1);
        Long rejected = rejectedClaim(returnClaim(returned));
        dispute(rejected).andExpect(status().isCreated());

        adminGet(CLAIMS + "/todo").andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].kind").value("EXCHANGE_UNANSWERED"))
                .andExpect(jsonPath("$.content[0].overdue").value(true))
                .andExpect(jsonPath("$.content[1].kind").value("REJECT_DISPUTE"))
                .andExpect(jsonPath("$.content[1].claimId").value(rejected));
        adminGet(CLAIMS + "/summary").andExpect(jsonPath("$.todoCount").value(2));
        adminGet("/v1/admin/badges").andExpect(jsonPath("$.transactions").value(2));

        jdbc.update("UPDATE market SET status = 'WITHDRAWN' WHERE market_id = ?", group.getMarketId());
        adminGet(CLAIMS + "/todo").andExpect(jsonPath("$.content.length()").value(2)) // 한 건은 한 줄
                .andExpect(jsonPath("$.content[0].kind").value("WITHDRAWN_INSPECTION"));
    }

    @Test
    @DisplayName("AH-28 ② ④ ⑤ — 진행 중인 단계는 신청일과 상관없이 기한 순 · 완료와 전체만 기간 · 한 칸 검색")
    void claimStages() throws Exception {
        OrderDeliveryGroup first = deliveredGroup(creamVariant, 1);
        Long later = received(requestClaim(first, ClaimType.RETURN, ClaimReason.CHANGE_OF_MIND, allItems(first), newInvoice())
                .claimIds().get(0));
        OrderDeliveryGroup second = deliveredGroup(creamVariant, 1);
        String invoice = newInvoice();
        Long overdue = received(requestClaim(second, ClaimType.RETURN, ClaimReason.CHANGE_OF_MIND, allItems(second), invoice)
                .claimIds().get(0));
        jdbc.update("UPDATE order_claim SET requested_at = ?, inspect_due_at = ? WHERE claim_id = ?",
                LocalDateTime.now().minusDays(90), LocalDateTime.now().minusDays(1), overdue);

        adminGet(CLAIMS + "?tab=INSPECTION").andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].claim.claimId").value(overdue))
                .andExpect(jsonPath("$.content[0].stageOverdue").value(true))
                .andExpect(jsonPath("$.content[1].claim.claimId").value(later))
                .andExpect(jsonPath("$.content[1].stageOverdue").value(false))
                .andExpect(jsonPath("$.content[1].stageDueAt").isNotEmpty());
        adminGet(CLAIMS + "?tab=ALL").andExpect(jsonPath("$.content.length()").value(1));
        adminGet(CLAIMS + "/summary").andExpect(jsonPath("$.tabCounts.INSPECTION").value(2))
                .andExpect(jsonPath("$.tabCounts.ALL").value(1));
        adminGet(CLAIMS + "/summary?types=EXCHANGE").andExpect(jsonPath("$.tabCounts.INSPECTION").value(0));

        for (String q : List.of("CLM-" + overdue, invoice, second.getOrder().getOrderNumber())) {
            adminGet(CLAIMS + "?tab=DONE&q=" + q).andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].claim.claimId").value(overdue));
        }
        adminGet(CLAIMS + "?q=C").andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("AH-30 — 환불 처리할 일 · 기다리는 중 · 완료 · 거절 묶음, 줄마다 기한 · 처리한 사람 · 거절 사유, 메뉴 = 홈")
    void refundViews() throws Exception {
        long waiting = operatorRefund(deliveredGroup(creamVariant, 1), 1_000);
        jdbc.update("UPDATE order_refund_task SET status = 'EXECUTING' WHERE refund_task_id = ?", waiting);
        long recent = operatorRefund(deliveredGroup(creamVariant, 1), 2_000);
        OrderDeliveryGroup lateGroup = deliveredGroup(creamVariant, 1);
        long late = operatorRefund(lateGroup, 3_000);
        jdbc.update("UPDATE order_refund_task SET created_at = ? WHERE refund_task_id = ?", LocalDateTime.now().minusDays(20), late);
        long done = operatorRefund(deliveredGroup(creamVariant, 1), 4_000);
        adminPost(REFUNDS + "/" + done + "/execute", Map.of()).andExpect(status().isOk());
        long rejected = operatorRefund(deliveredGroup(creamVariant, 1), 5_000);
        adminPost(REFUNDS + "/" + rejected + "/void", Map.of("reason", "금액을 다시 계산")).andExpect(status().isOk());
        passed(returnClaim(deliveredGroup(creamVariant, 1)));   // 자동 환불
        adminPost("/v1/admin/record-memos/REFUND", Map.of("targetIds", List.of(late), "content", "고객과 통화"))
                .andExpect(status().isOk());

        adminGet(REFUNDS + "?view=TODO").andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].refundTaskId").value(late))
                .andExpect(jsonPath("$.content[0].todoKind").value("EXECUTE"))
                .andExpect(jsonPath("$.content[0].overdue").value(true))
                .andExpect(jsonPath("$.content[0].lastMemo.content").value("고객과 통화"))
                .andExpect(jsonPath("$.content[1].refundTaskId").value(recent))
                .andExpect(jsonPath("$.content[1].overdue").value(false));
        adminGet(REFUNDS + "?view=TODO&route=RETURN").andExpect(jsonPath("$.content.length()").value(0));
        adminGet(REFUNDS + "?view=TODO&marketId=999999").andExpect(jsonPath("$.content.length()").value(0));
        adminGet(REFUNDS + "?view=WAITING").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].todoKind").value("PG_CHECKING"));
        adminGet(REFUNDS + "?view=DONE&route=OPERATOR").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].processedByName").value("김운영"))
                .andExpect(jsonPath("$.content[0].processedAt").isNotEmpty())
                .andExpect(jsonPath("$.content[0].dueAt").doesNotExist());
        adminGet(REFUNDS + "?view=DONE&route=RETURN").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].processedByName").value("자동"));
        adminGet(REFUNDS + "?view=REJECTED").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].statusLabel").value("환불 거절"))
                .andExpect(jsonPath("$.content[0].rejection.reason").value("금액을 다시 계산"))
                .andExpect(jsonPath("$.content[0].rejection.operatorName").value("김운영"));
        adminGet(REFUNDS + "/" + rejected).andExpect(jsonPath("$.rejection.reason").value("금액을 다시 계산"))
                .andExpect(jsonPath("$.rejection.rejectedAt").isNotEmpty());
        adminGet(REFUNDS + "?view=ALL").andExpect(jsonPath("$.content.length()").value(6));
        // 처리한 날은 끝난 환불에만 건다 — 20일 전에 생긴 대기도 남는다.
        adminGet(REFUNDS + "?view=ALL&from=2020-01-01&to=2020-01-31").andExpect(jsonPath("$.content.length()").value(3));

        adminGet(REFUNDS + "/summary").andExpect(jsonPath("$.todoCount").value(2))
                .andExpect(jsonPath("$.viewCounts.TODO").value(2)).andExpect(jsonPath("$.viewCounts.WAITING").value(1))
                .andExpect(jsonPath("$.viewCounts.DONE").value(2)).andExpect(jsonPath("$.viewCounts.REJECTED").value(1))
                .andExpect(jsonPath("$.viewCounts.ALL").value(6));
        adminGet("/v1/admin/badges").andExpect(jsonPath("$.transactions").value(2));

        String number = lateGroup.getOrder().getOrderNumber();
        for (String q : List.of(number, "RFD-" + late)) {
            adminGet(REFUNDS + "?view=REJECTED&route=RETURN&q=" + q).andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].refundTaskId").value(late));
        }
        adminGet(REFUNDS + "/summary?q=" + number).andExpect(jsonPath("$.viewCounts.TODO").value(1))
                .andExpect(jsonPath("$.viewCounts.DONE").value(0)).andExpect(jsonPath("$.todoCount").value(2));
        adminGet(REFUNDS + "?q=R").andExpect(jsonPath("$.content.length()").value(0));
    }

    private long operatorRefund(OrderDeliveryGroup group, int amount) throws Exception {
        adminPost(ORDERS + "/groups/" + group.getId() + "/refund-tasks",
                Map.of("reason", "RECALL", "amount", amount, "detail", "위해성 리콜")).andExpect(status().isOk());
        return refundTaskIds(group).getLast();
    }

    private ResultActions dispute(Long claimId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("type", "CANCEL_EXCHANGE_RETURN");
        body.put("content", "받았을 때부터 그랬어요.");
        body.put("imageUrls", List.of());
        body.put("claimId", claimId);
        return userPost("/v1/user/inquiries", body);
    }

    private ResultActions adminGet(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin));
    }

    private ResultActions adminPost(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }
}
