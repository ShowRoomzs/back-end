package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 6단계 — 정산 관리 첫 화면 · 수정세금계산서 · 현금영수증 요청 · 계좌 변경(AI-24 · 25 · 26 · 27 · 4). */
@DisplayName("1229 6단계 — 정산 처리할 일 · 지급할 정산 · 지급 내역 · 수정세금계산서 · 현금영수증 요청")
class Delivery1229Stage6SettlementIntegrationTest extends SettlementTestSupport {

    private static final String SETTLEMENTS = "/v1/admin/settlements";
    private static final String TODO = SETTLEMENTS + "/todo";

    @Autowired private SettlementTaxDocumentRepository documents;
    @Autowired private AdminDuePolicy duePolicy;

    @Test
    @DisplayName("AI-25 — 정산 뒤 환불마다 수정세금계산서 한 장(음수 · ÷ 1.1 버림 · 다음 달 10일) · 처음 세금계산서 정보 · 등록하면 브랜드 증빙에 나온다")
    void creditInvoice() throws Exception {
        OrderDeliveryGroup group = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement s = confirm(generate(LocalDateTime.now().withNano(0)));
        SettlementTaxDocument fee = document(s, TaxDocumentType.BRAND_TAX_INVOICE);
        issue(s, fee.getId(), "20261010-41000099-00001234").andExpect(status().isOk());

        operatorRefund(group, "POST_CONFIRM_DEFECT", 27_200);

        SettlementTaxDocument credit = document(s, TaxDocumentType.BRAND_TAX_INVOICE_CREDIT);
        // 돌려준 결제 수수료 27,200 × 3.52% = 957 → 공급가액 870 · 세액 87
        assertThat(credit.getTotalAmount()).isEqualTo(-957);
        assertThat(credit.getSupplyAmount()).isEqualTo(-870);
        assertThat(credit.getVatAmount()).isEqualTo(-87);
        assertThat(credit.getStatus()).isEqualTo(TaxDocumentStatus.PENDING_ISSUE);
        assertThat(credit.getDueDate()).isEqualTo(YearMonth.now().plusMonths(1).atDay(10));
        assertThat(credit.getCounterpartyName()).isEqualTo(fee.getCounterpartyName());

        JsonNode row = json(adminGet(TODO).andExpect(status().isOk())).at("/content/0");
        assertThat(row.get("kind").asText()).isEqualTo("CREDIT_INVOICE_ISSUE");
        assertThat(row.get("kindLabel").asText()).isEqualTo("수정세금계산서 등록");
        assertThat(row.get("amount").asLong()).isEqualTo(-957);
        assertThat(row.get("documentId").asLong()).isEqualTo(credit.getId());

        JsonNode detail = json(adminGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        JsonNode view = taxDocument(detail, "BRAND_TAX_INVOICE_CREDIT");
        assertThat(view.get("typeLabel").asText()).isEqualTo("수정세금계산서");
        assertThat(view.at("/creditBasis/originalApprovalNumber").asText()).startsWith("20261010");
        assertThat(view.at("/creditBasis/originalIssuedDate").asText()).isEqualTo("2026-10-10");
        assertThat(view.at("/creditBasis/clawbackNumber").asText()).isEqualTo("CLW-0001");
        assertThat(view.at("/creditBasis/refundedOn").asText()).isEqualTo(LocalDate.now().toString());

        issue(s, credit.getId(), "20261110-41000099-00005678").andExpect(status().isOk());
        adminGet(TODO).andExpect(jsonPath("$.content.length()").value(0));
        JsonNode partner = json(sellerGet("/v1/seller/settlements/" + s.getId()).andExpect(status().isOk()));
        assertThat(partner.toString()).contains("BRAND_TAX_INVOICE_CREDIT");
    }

    @Test
    @DisplayName("AI-25 — 탈퇴해 파기된 브랜드(상호 없음 · 사업자등록번호 해시)도 처음 세금계산서의 공급받는자로 만든다")
    void creditInvoiceOfPurgedBrand() {
        OrderDeliveryGroup group = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        jdbc.update("UPDATE seller SET company_name = '글로우랩', business_reg_number = '123-45-67890', tax_email = 'tax@glow.test' "
                + "WHERE seller_id = ?", brand.seller().getId());
        Settlement s = confirm(generate(LocalDateTime.now().withNano(0)));
        jdbc.update("UPDATE seller SET company_name = NULL, business_reg_number = ?, tax_email = NULL WHERE seller_id = ?",
                "a".repeat(64), brand.seller().getId());

        operatorRefund(group, "POST_CONFIRM_DEFECT", 27_200);

        SettlementTaxDocument credit = document(s, TaxDocumentType.BRAND_TAX_INVOICE_CREDIT);
        assertThat(credit.getCounterpartyName()).isEqualTo("글로우랩");
        assertThat(credit.getCounterpartyRegNumber()).isEqualTo("123-45-67890");
        assertThat(credit.getCounterpartyEmail()).isEqualTo("tax@glow.test");
    }

    @Test
    @DisplayName("AI-24 ① · AI-26 · AI-4 — 지급 실패가 맨 위 · 실패일 + 3영업일 · 3번 실패하면 지급 완료 처리 · 계좌가 바뀌면 처음부터 · 메뉴 숫자 = 홈")
    void failedPayoutTodo() throws Exception {
        Settlement s = failedOnCreator();
        LocalDateTime failedAt = payout(s.getId(), SettlementPayee.CREATOR).getFailedAt();

        JsonNode todo = json(adminGet(TODO).andExpect(status().isOk()));
        assertThat(kinds(todo)).containsExactly("PAYOUT_RESEND", "FEE_INVOICE_ISSUE");
        assertThat(todo.at("/content/0/payee").asText()).isEqualTo("CREATOR");
        assertThat(todo.at("/content/0/dueAt").asText()).startsWith(seconds(duePolicy.reviewDueAt(failedAt)));

        JsonNode summary = json(adminGet(SETTLEMENTS + "/summary"));
        assertThat(summary.at("/viewCounts/TODO").asLong()).isEqualTo(2);
        assertThat(summary.at("/viewCounts/UPCOMING").asLong()).isEqualTo(1);
        assertThat(summary.at("/gnbBadge").asLong()).isEqualTo(2);
        adminGet(SETTLEMENTS + "/summary?marketId=999999").andExpect(jsonPath("$.viewCounts.TODO").value(0))
                .andExpect(jsonPath("$.gnbBadge").value(2));
        assertThat(homeSettlementRows()).isEqualTo(2);

        jdbc.update("UPDATE settlement_payout SET attempt = 3 WHERE settlement_id = ? AND payee = 'CREATOR'", s.getId());
        assertThat(kinds(json(adminGet(TODO)))).containsExactly("PAYOUT_MANUAL", "FEE_INVOICE_ISSUE");
        adminGet(TODO + "?kind=PAYOUT_MANUAL").andExpect(jsonPath("$.content.length()").value(1));

        LocalDateTime changedAt = failedAt.plusDays(10);
        inTransaction(() -> payoutRepository.restartFailedOfBrand(brand.marketId(), changedAt));
        assertThat(kinds(json(adminGet(TODO)))).startsWith("PAYOUT_MANUAL");   // 브랜드 몫은 이미 지급됐다
        inTransaction(() -> payoutRepository.restartFailedOfCreator(creator.getId(), changedAt));
        JsonNode restarted = json(adminGet(TODO));
        assertThat(kinds(restarted)).startsWith("PAYOUT_RESEND");
        assertThat(restarted.at("/content/0/dueAt").asText()).startsWith(seconds(duePolicy.reviewDueAt(changedAt)));
    }

    @Test
    @DisplayName("AI-27 · AI-7 — 기한이 지난 현금영수증 요청 → 운영팀 채널 글 · 알림 · 이력 · 할 일에서 빠짐 → 14일이 지나면 다시 나온다")
    void cashReceiptRequest() throws Exception {
        makeCreatorBusiness();
        jdbc.update("UPDATE creator SET tax_type = 'SIMPLIFIED_RECEIPT'");
        Settlement s = paidOn(LocalDate.now().minusDays(5));
        Long documentId = document(s, TaxDocumentType.CREATOR_CASH_RECEIPT).getId();
        String url = SETTLEMENTS + "/" + s.getId() + "/tax-documents/" + documentId + "/cash-receipt-request";
        adminGet(TODO + "?kind=CASH_RECEIPT_REQUEST").andExpect(jsonPath("$.content.length()").value(0));
        adminPost(url, Map.of("message", "올려 주세요")).andExpect(status().isConflict());   // 오늘까지는 기한 안

        jdbc.update("UPDATE settlement_tax_document SET due_date = ? WHERE document_id = ?", LocalDate.now().minusDays(1), documentId);
        adminGet(TODO + "?kind=CASH_RECEIPT_REQUEST").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].overdue").value(true));
        assertThat(json(adminGet("/v1/admin/home")).toString()).contains("현금영수증 요청");
        adminPost(url, Map.of("message", " ")).andExpect(status().isBadRequest());
        adminPost(url, Map.of("message", "가".repeat(501))).andExpect(status().isBadRequest());

        JsonNode detail = json(adminPost(url, Map.of("message", "선쿠션 공구의 현금영수증 파일을 올려 주세요.")).andExpect(status().isOk()));
        assertThat(taxDocument(detail, "CREATOR_CASH_RECEIPT").get("receiptRequestedAt").isNull()).isFalse();
        adminGet(TODO + "?kind=CASH_RECEIPT_REQUEST").andExpect(jsonPath("$.content.length()").value(0));
        assertThat(settlementEvents(s.getId())).contains(SettlementEventType.CASH_RECEIPT_REQUESTED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message WHERE content = ? AND sender_type = 'ADMIN'", Long.class,
                "선쿠션 공구의 현금영수증 파일을 올려 주세요.")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE type = 'CASH_RECEIPT_NEEDED' "
                + "AND title = '현금영수증 파일을 올려 주세요'", Long.class)).isEqualTo(1);

        jdbc.update("UPDATE settlement_tax_document SET receipt_requested_at = ? WHERE document_id = ?",
                LocalDateTime.now().minusDays(14), documentId);
        adminGet(TODO + "?kind=CASH_RECEIPT_REQUEST").andExpect(jsonPath("$.content.length()").value(0));
        jdbc.update("UPDATE settlement_tax_document SET receipt_requested_at = ? WHERE document_id = ?",
                LocalDateTime.now().minusDays(15), documentId);
        adminGet(TODO + "?kind=CASH_RECEIPT_REQUEST").andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    @DisplayName("AI-24 ② — 지급할 정산은 지급일별 합계 · 확정 전은 예정일 · 지급일이 없는 건은 맨 뒤")
    void upcoming() throws Exception {
        registerSellerAccount();
        registerCreatorAccount();
        registerCreatorResidentNumber();
        confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement generated = generate(LocalDateTime.now().withNano(0));

        JsonNode before = json(adminGet(SETTLEMENTS + "/upcoming").andExpect(status().isOk()));
        long both = generated.getBrandDepositAmount() + generated.getCreatorPayoutAmount();
        assertThat(before.get("settlementCount").asLong()).isEqualTo(1);
        assertThat(before.at("/groups/0/totalAmount").asLong()).isEqualTo(both);
        assertThat(before.at("/groups/0/items/0/status").asText()).isEqualTo("REVIEWING");
        String projected = before.at("/groups/0/payDate").asText();

        Settlement s = confirm(generated);
        JsonNode after = json(adminGet(SETTLEMENTS + "/upcoming"));
        assertThat(after.at("/groups/0/payDate").asText()).isEqualTo(projected)
                .isEqualTo(payout(s.getId(), SettlementPayee.BRAND).getDueDate().toString());

        payoutGateway.failFor(SettlementPayee.CREATOR, "BANK_REJECTED", "예금주 불일치");
        pay(s, payout(s.getId(), SettlementPayee.BRAND).getDueDate());
        JsonNode failed = json(adminGet(SETTLEMENTS + "/upcoming"));
        assertThat(failed.get("groups").size()).isEqualTo(1);
        assertThat(failed.at("/groups/0/payDate").isNull()).isTrue();
        assertThat(failed.at("/groups/0/totalAmount").asLong()).isEqualTo(s.getCreatorPayoutAmount());
        assertThat(failed.at("/groups/0/items/0/brand/paidAt").isNull()).isFalse();
        adminGet(SETTLEMENTS + "/upcoming?marketId=999999").andExpect(jsonPath("$.settlementCount").value(0));
    }

    @Test
    @DisplayName("AI-24 ③ ④ — 지급 내역의 달 · 합계 5개 · 한 칸 검색(정산번호 · 공구 · 주문번호 · 차감번호 · 두 글자부터)")
    void paidAndSearch() throws Exception {
        OrderDeliveryGroup group = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement s = confirm(generate(LocalDateTime.now().withNano(0)));
        Settlement paid = seedSettlement("가을 토너 공구", 1_000_000, SettlementStatus.PAID);
        jdbc.update("UPDATE settlement SET paid_at = ? WHERE settlement_id = ?", LocalDateTime.of(2026, 9, 14, 10, 0), paid.getId());

        adminGet(SETTLEMENTS + "/paid?month=2026-09").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].settlementId").value(paid.getId()))
                .andExpect(jsonPath("$.totals.count").value(1))
                .andExpect(jsonPath("$.totals.brandAmount").value(paid.getBrandDepositAmount()))
                .andExpect(jsonPath("$.totals.creatorAmount").value(paid.getCreatorPayoutAmount()))
                .andExpect(jsonPath("$.totals.withholdingAmount").value(paid.getWithholdingAmount()))
                .andExpect(jsonPath("$.totals.pgFeeAmount").value(paid.getPgFeeAmount()))
                .andExpect(jsonPath("$.totals.confirmedSalesAmount").value(1_000_000));
        adminGet(SETTLEMENTS + "/paid?month=2026-08").andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totals.brandAmount").value(0));
        adminGet(SETTLEMENTS + "/paid?creatorId=999999").andExpect(jsonPath("$.totals.count").value(0));

        operatorRefund(group, "POST_CONFIRM_DEFECT", 27_200);
        for (String q : List.of(s.getSettlementNumber(), "CLW-0001", group.getOrder().getOrderNumber())) {
            adminGet(SETTLEMENTS + "/search?q=" + q).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].settlementId").value(s.getId()));
        }
        adminGet(SETTLEMENTS + "/search?q=토너").andExpect(jsonPath("$.content[0].settlementId").value(paid.getId()));
        adminGet(SETTLEMENTS + "/search?q=토").andExpect(jsonPath("$.content.length()").value(0));
        adminGet(SETTLEMENTS + "?tab=CLAWBACK&marketId=" + brand.marketId()).andExpect(jsonPath("$.content.length()").value(1));
        adminGet(SETTLEMENTS + "?tab=CLAWBACK&marketId=999999").andExpect(jsonPath("$.content.length()").value(0));
    }

    // ------------------------------------------------------------------ 도우미

    private Settlement failedOnCreator() {
        registerSellerAccount();
        registerCreatorAccount();
        registerCreatorResidentNumber();
        confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement s = confirm(generate(LocalDateTime.now().withNano(0)));
        payoutGateway.failFor(SettlementPayee.CREATOR, "BANK_REJECTED", "예금주 불일치");
        return pay(s, payout(s.getId(), SettlementPayee.BRAND).getDueDate());
    }

    private Settlement paidOn(LocalDate date) {
        registerSellerAccount();
        registerCreatorAccount();
        confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement s = confirm(generate(LocalDateTime.now().withNano(0)));
        jdbc.update("UPDATE settlement SET payout_due_date = ? WHERE settlement_id = ?", date, s.getId());
        jdbc.update("UPDATE settlement_payout SET due_date = ? WHERE settlement_id = ? AND status = 'SCHEDULED'", date, s.getId());
        return pay(s, date);
    }

    /** 홈 할 일 가운데 정산 메뉴의 건수 합 — 왼쪽 메뉴 숫자와 같아야 한다. */
    private long homeSettlementRows() throws Exception {
        long sum = 0;
        for (JsonNode row : json(adminGet("/v1/admin/home").andExpect(status().isOk())).findParents("queue")) {
            if ("SETTLEMENTS".equals(row.path("menu").asText())) {
                sum += row.get("count").asLong();
            }
        }
        return sum;
    }

    private SettlementTaxDocument document(Settlement s, TaxDocumentType type) {
        return documents.findBySettlementIdOrderByIdAsc(s.getId()).stream().filter(d -> d.getType() == type).findFirst().orElseThrow();
    }

    private static JsonNode taxDocument(JsonNode detail, String type) {
        for (JsonNode row : detail.get("taxDocuments")) {
            if (type.equals(row.get("type").asText())) {
                return row;
            }
        }
        throw new AssertionError(type + " 없음");
    }

    private static List<String> kinds(JsonNode page) {
        List<String> kinds = new ArrayList<>();
        page.get("content").forEach(row -> kinds.add(row.get("kind").asText()));
        return kinds;
    }

    private static String seconds(LocalDateTime at) {
        return at.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString();
    }

    private ResultActions issue(Settlement s, Long documentId, String approvalNumber) throws Exception {
        return mockMvc.perform(multipart(SETTLEMENTS + "/" + s.getId() + "/tax-documents/" + documentId + "/issue")
                .file(new MockMultipartFile("file", "invoice.pdf", "application/pdf",
                        "%PDF-1.4 invoice".getBytes(StandardCharsets.UTF_8)))
                .param("approvalNumber", approvalNumber).param("issuedDate", "2026-10-10")
                .header(HttpHeaders.AUTHORIZATION, adminToken));
    }
}
