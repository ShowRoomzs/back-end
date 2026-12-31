package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.api.seller.settlement.service.SellerVatReportService;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.utils.KstDates;
import showroomz.support.BrandFixture;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 68 계획 2단계 — 원천세 신고 자료(AI-32) · 원천징수영수증 비밀번호 확인(AI-35) · 운영자 차단(AI-34) · 부가세 신고 자료(AI-38).
 */
@DisplayName("[통합] 68 2단계 — 원천세 · 부가세 신고 자료 · 비밀번호 다시 확인 · 주민등록번호")
class Delivery1229Stage2IntegrationTest extends SettlementTestSupport {

    private static final String SETTLEMENTS = "/v1/seller/settlements";
    private static final String CONFIRM = "/v1/seller/auth/password-confirm";

    @Autowired
    private SettlementTaxDocumentRepository documentRepository;
    @Autowired
    private showroomz.domain.settlement.service.WithholdingReceiptGenerator receiptGenerator;

    /** 비사업자 · 주민번호 등록 · 크림 1개 → 생성 → 확정 → 지급(인플루언서 몫 PAID). */
    private Settlement paid() {
        registerSellerAccount();
        registerCreatorAccount();
        registerCreatorResidentNumber();
        confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement s = confirm(generate(LocalDateTime.now().withNano(0)));
        Settlement paid = pay(s, s.getPayoutDueDate());
        // 지급 예정일은 영업일 뒤라 지급 시각이 미래다 — 신고 자료는 지급한 달을 보므로 지금으로 당겨 둔다.
        jdbc.update("UPDATE settlement_payout SET paid_at = ? WHERE settlement_id = ?",
                LocalDateTime.now().minusMinutes(5).withNano(0), s.getId());
        return paid;
    }

    private YearMonth paidMonth(Settlement s) {
        SettlementPayout creator = payoutRepository.findBySettlementId(s.getId()).stream()
                .filter(p -> p.getPayee() == SettlementPayee.CREATOR).findFirst().orElseThrow();
        return YearMonth.from(KstDates.toKstDate(creator.getPaidAt()));
    }

    private String confirmToken() throws Exception {
        return json(sellerPost(CONFIRM, Map.of("password", BrandFixture.RAW_PASSWORD)).andExpect(status().isOk()))
                .get("token").asText();
    }

    private org.springframework.test.web.servlet.ResultActions withToken(String url, String token) throws Exception {
        var request = get(url).header(HttpHeaders.AUTHORIZATION, brandToken);
        if (token != null) {
            request = request.header("X-Password-Confirm-Token", token);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("AI-32 — 달 목록 · 한 달 자료(업종코드 940306 · 인원 · 기한) · 화면 응답에 실명 · 주민등록번호 없음 · 엑셀은 비밀번호 확인 뒤 · 기록")
    void withholdingReport() throws Exception {
        Settlement s = paid();
        assertThat(s.getWithholdingAmount()).isPositive();
        YearMonth month = paidMonth(s);

        sellerGet(SETTLEMENTS + "/withholding-reports").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].month").value(month.toString()))
                .andExpect(jsonPath("$[0].peopleCount").value(1))
                .andExpect(jsonPath("$[0].withholdingTotal").value(s.getWithholdingAmount()));
        String body = sellerGet(SETTLEMENTS + "/withholding-reports/" + month).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.rows[0].industryCode").value("940306"))
                .andExpect(jsonPath("$.rows[0].settlementNumber").value(s.getSettlementNumber()))
                .andExpect(jsonPath("$.rows[0].incomeTaxAmount").value(s.getWithholdingIncomeAmount()))
                .andExpect(jsonPath("$.rows[0].localTaxAmount").value(s.getWithholdingLocalAmount()))
                .andExpect(jsonPath("$.totals.peopleCount").value(1))
                .andExpect(jsonPath("$.totals.withholdingAmount").value(s.getWithholdingAmount()))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("900101", "김지민");
        java.time.LocalDate due = java.time.LocalDate.parse(
                json(sellerGet(SETTLEMENTS + "/withholding-reports/" + month)).get("dueDate").asText());
        assertThat(YearMonth.from(due)).isEqualTo(month.plusMonths(1));
        assertThat(due.getDayOfMonth()).isGreaterThanOrEqualTo(10);

        String excelUrl = SETTLEMENTS + "/withholding-reports/" + month + "/excel";
        withToken(excelUrl, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELLER_PASSWORD_CONFIRM_REQUIRED"));
        withToken(excelUrl, "not-a-token").andExpect(status().isForbidden());
        assertThat(count("tax_document_download_log")).isZero();

        byte[] xlsx = withToken(excelUrl, confirmToken()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        List<String> cells = cells(xlsx);
        assertThat(cells).contains("900101-1234567", "김지민", "940306", "인원 1명");
        assertThat(jdbc.queryForMap("SELECT kind, target_ref FROM tax_document_download_log"))
                .containsEntry("KIND", "WITHHOLDING_REPORT").containsEntry("TARGET_REF", month.toString());

        // 다른 브랜드에게는 보이지 않는다.
        BrandFixture.Brand other = fixture.createBrand("other-wh@showroomz.test", "다른브랜드");
        sellerGet(SETTLEMENTS + "/withholding-reports", sellerToken(other.seller()))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("비밀번호 다시 확인 — 틀리면 400 · 5번째에 429 잠금 · 잠긴 동안은 맞아도 429")
    void passwordConfirmLock() throws Exception {
        for (int i = 0; i < 4; i++) {
            sellerPost(CONFIRM, Map.of("password", "wrong")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("SELLER_PASSWORD_CONFIRM_MISMATCH"));
        }
        sellerPost(CONFIRM, Map.of("password", "wrong")).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("SELLER_PASSWORD_CONFIRM_LOCKED"));
        sellerPost(CONFIRM, Map.of("password", BrandFixture.RAW_PASSWORD)).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("AI-35 · AI-34 — 원천징수영수증: 파트너는 토큰이 있어야 · 기록 / 운영자는 403 · 상세에 파일 이름 없음")
    void withholdingReceipt() throws Exception {
        Settlement s = paid();
        SettlementTaxDocument receipt = documentRepository
                .findBySettlementIdAndTypeAndClawbackIdIsNull(s.getId(), TaxDocumentType.WITHHOLDING_RECEIPT).orElseThrow();
        org.mockito.Mockito.doReturn("%PDF-1.4 test".getBytes(java.nio.charset.StandardCharsets.US_ASCII))
                .when(renderer).render(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        receiptGenerator.generate(receipt.getId()); // 지급 뒤 비동기 생성 — 테스트는 직접 부른다
        String url = SETTLEMENTS + "/" + s.getId() + "/tax-documents/" + receipt.getId() + "/download";

        withToken(url, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELLER_PASSWORD_CONFIRM_REQUIRED"));
        withToken(url, confirmToken()).andExpect(status().isOk());
        assertThat(jdbc.queryForMap("SELECT kind, target_ref FROM tax_document_download_log"))
                .containsEntry("KIND", "WITHHOLDING_RECEIPT").containsEntry("TARGET_REF", String.valueOf(s.getId()));

        adminGet("/v1/admin/settlements/" + s.getId() + "/tax-documents/" + receipt.getId() + "/download")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_WITHHOLDING_RECEIPT_ADMIN_FORBIDDEN"));
        JsonNode detail = json(adminGet("/v1/admin/settlements/" + s.getId()).andExpect(status().isOk()));
        for (JsonNode d : detail.at("/taxDocuments")) {
            if ("WITHHOLDING_RECEIPT".equals(d.get("type").asText())) {
                assertThat(d.get("fileName").isNull()).isTrue();
            }
        }
    }

    @Test
    @DisplayName("AI-31 — 파트너 정산 상세: 원천세로 낼 돈 · 입금 금액 = 브랜드 몫 + 원천징수액 · 브랜드 지급 행도 같은 금액")
    void brandDeposit() throws Exception {
        Settlement s = paid();
        sellerGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.breakdown.withholdingAmount").value(s.getWithholdingAmount()))
                .andExpect(jsonPath("$.breakdown.depositAmount").value(s.getBrandPayoutAmount() + s.getWithholdingAmount()))
                .andExpect(jsonPath("$.payouts[0].payee").value("BRAND"))
                .andExpect(jsonPath("$.payouts[0].amount").value(s.getBrandDepositAmount()));
    }

    @Test
    @DisplayName("AI-38 — 부가세 자료: 구매확정 매출(배송비 포함) · 결제수단별 · 공급가액 ÷ 1.1 버림 · 시트 3장 · 지나지 않은 기간 표시 · 기간 오류 400")
    void vatReport() throws Exception {
        confirmedGroup(creamVariant, 1);
        String period = KstDates.today().getYear() + "";
        JsonNode report = json(sellerGet(SETTLEMENTS + "/vat-reports?period=" + period).andExpect(status().isOk()));
        assertThat(report.get("closed").asBoolean()).isFalse();
        // 오늘 구매확정된 건은 어제까지의 값에 들어가지 않는다.
        assertThat(report.get("availablePeriods").get(0).asText()).isEqualTo(period);

        sellerGet(SETTLEMENTS + "/vat-reports?period=2019Q1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_REPORT_PERIOD_INVALID"));
        sellerGet(SETTLEMENTS + "/vat-reports?period=2027Q5").andExpect(status().isBadRequest());

        // 지난 기간으로 옮겨 본다 — 구매확정 시각을 작년 말로.
        jdbc.update("UPDATE order_delivery_group SET confirmed_at = ? WHERE market_id = ?",
                LocalDateTime.of(KstDates.today().getYear() - 1, 11, 20, 3, 0), brand.marketId());
        String last = (KstDates.today().getYear() - 1) + "Q4";
        JsonNode closed = json(sellerGet(SETTLEMENTS + "/vat-reports?period=" + last).andExpect(status().isOk()));
        assertThat(closed.get("closed").asBoolean()).isTrue();
        assertThat(closed.get("hasSales").asBoolean()).isTrue();
        long total = closed.at("/salesTotal/totalAmount").asLong();
        assertThat(total).isPositive();
        assertThat(closed.at("/salesTotal/supplyAmount").asLong()).isEqualTo(total * 10 / 11);
        assertThat(closed.at("/sales/0/paymentMethod").asText()).isIn("CARD", "EASY_PAY");

        byte[] xlsx = sellerGet(SETTLEMENTS + "/vat-reports/excel?period=" + last).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(3);
        }
        byte[] open = sellerGet(SETTLEMENTS + "/vat-reports/excel?period=" + period).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(cells(open).get(0)).startsWith("기간이 종료되지 않음");
        assertThat(SellerVatReportService.class).isNotNull();
    }

    private static List<String> cells(byte[] xlsx) throws Exception {
        List<String> values = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            for (Row row : workbook.getSheetAt(0)) {
                row.forEach(cell -> values.add(formatter.formatCellValue(cell)));
            }
        }
        return values;
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }
}
