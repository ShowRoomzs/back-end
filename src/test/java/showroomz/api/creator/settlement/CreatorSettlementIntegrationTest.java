package showroomz.api.creator.settlement;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.PayoutBlockReason;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 쇼룸 스튜디오 정산 관리(12) 조회 — 44 스튜디오 설계서 7-2 C-01 · C-02(세금계산서 항목 제외) · C-03 · C-09 · C-08(지급 부분).
 * 산식 · 상태 전이는 정산 도메인 테스트가 소유하고 여기서는 <b>스튜디오 응답</b>만 본다.
 */
@DisplayName("쇼룸 스튜디오 정산 관리(12) — 목록 · 요약 · 상세 · 명세")
class CreatorSettlementIntegrationTest extends SettlementTestSupport {

    private static final String SETTLEMENTS = "/v1/creator/settlements";

    private Settlement reviewing() {
        confirmedGroup(creamVariant, 1);
        confirmedGroup(serumVariant, 1);
        endGroupBuy();
        return generate(LocalDateTime.now().withNano(0));
    }

    private String otherCreatorToken() {
        Creator other = createCreator("다른_쇼룸", "other-creator");
        return bearerToken(other.getUser().getUsername(), RoleType.CREATOR, other.getUser().getId());
    }

    @Test
    @DisplayName("C-01 목록 — 남의 정산 404 · 내 몫 실패는 PAYOUT_FAILED 「지급 실패」(Z-8) · 「상품별」 리워드율 · 사업자 내 행 보류면 payoutDate = null")
    void list() throws Exception {
        makeCreatorBusiness();
        registerSellerAccount();
        Settlement mine = confirm(reviewing());
        pay(mine, mine.getPayoutDueDate());   // 브랜드 먼저 지급 · 내 행은 보류
        Settlement failed = seedSettlement("두 번째 앵콜 공구", 10_000, SettlementStatus.PAYOUT_FAILED);
        failPayout(failed, SettlementPayee.CREATOR);

        JsonNode page = json(creatorGet(SETTLEMENTS).andExpect(status().isOk()));
        assertThat(page.at("/content")).hasSize(2);
        JsonNode seeded = page.at("/content/1");
        assertThat(seeded.at("/settlementId").asLong()).isEqualTo(failed.getId());
        assertThat(seeded.at("/status").asText()).isEqualTo("PAYOUT_FAILED");
        assertThat(seeded.at("/statusLabel").asText()).isEqualTo("지급 실패");
        JsonNode real = page.at("/content/0");
        // 목록 열 축소(2026-12-09) — 리워드율 · 원천징수 · 정산 대상 기간 · 차감은 목록에 없다(상세에만).
        assertThat(real.at("/rewardRateLabel").isMissingNode()).isTrue();
        assertThat(real.at("/withholdingAmount").isMissingNode()).isTrue();
        assertThat(real.at("/periodStartAt").isMissingNode()).isTrue();
        assertThat(real.at("/rewardClawbackAmount").isMissingNode()).isTrue();
        assertThat(real.at("/brandName").asText()).isEqualTo("글로우랩");
        assertThat(real.at("/payoutDate").isNull()).isTrue();
        assertThat(real.at("/creatorVatAmount").asLong()).isEqualTo(mine.getCreatorVatAmount());

        creatorGet(SETTLEMENTS + "?keyword=글로우랩").andExpect(jsonPath("$.content.length()").value(2));
        creatorGet(SETTLEMENTS + "?status=PAYOUT_FAILED").andExpect(jsonPath("$.content.length()").value(1));
        String other = otherCreatorToken();
        mockMvc.perform(get(SETTLEMENTS + "/" + mine.getId()).header("Authorization", other))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SETTLEMENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("C-02 요약 — 빈 상태 amount = null · attentionCount = 요청 가능 창이 열린 정산 확인 중 · 조정 협의는 세지 않음")
    void summaryKpi() throws Exception {
        Settlement s = reviewing();

        creatorGet(SETTLEMENTS + "/summary").andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPaid.amount").doesNotExist())
                .andExpect(jsonPath("$.totalPaid.count").value(0))
                .andExpect(jsonPath("$.payoutScheduled.amount").doesNotExist())
                .andExpect(jsonPath("$.reviewing.count").value(1))
                .andExpect(jsonPath("$.reviewing.nearestDueAt").exists())
                .andExpect(jsonPath("$.attentionCount").value(1));

        jdbc.update("UPDATE settlement SET status = 'ADJUSTING' WHERE settlement_id = ?", s.getId());
        creatorGet(SETTLEMENTS + "/summary")
                .andExpect(jsonPath("$.attentionCount").value(0))
                .andExpect(jsonPath("$.adjusting.count").value(1))
                .andExpect(jsonPath("$.statusCounts.ADJUSTING").value(1));
    }

    @Test
    @DisplayName("C-03 상세 REVIEWING — 요청 가능 · 상한 · 브랜드 몫 비공개 · 분배 행 「확인 기간 후 지급」 · 세금계산서 null · 지급 예정일 null · 마감 뒤 요청 불가")
    void reviewingDetail() throws Exception {
        Settlement s = reviewing();

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/settlement/status").asText()).isEqualTo("REVIEWING");
        assertThat(detail.at("/review/canRequestAdjustment").asBoolean()).isTrue();
        // 조정 상한 · 브랜드 몫 · 결제 수수료는 스튜디오에 내리지 않는다(2026-12-09) — 지급 경로 행은 내 행만 금액이 있다.
        assertThat(detail.at("/review/maxRewardAmount").isMissingNode()).isTrue();
        assertThat(detail.at("/payouts/rows/0/amount").asLong()).isEqualTo(s.getCreatorPayoutAmount());
        assertThat(detail.at("/payouts/rows/1/payee").asText()).isEqualTo("BRAND");
        assertThat(detail.at("/payouts/rows/1/amount").isNull()).isTrue();
        assertThat(detail.at("/payouts/rows/2/amount").isNull()).isTrue();
        assertThat(detail.at("/clawbacks").isMissingNode()).isTrue();
        assertThat(detail.at("/timeline/payoutDueDate").isNull()).isTrue();
        assertThat(detail.at("/payouts/shownAfterConfirm").asBoolean()).isTrue();
        assertThat(detail.at("/payouts/rows/0/payee").asText()).isEqualTo("CREATOR");
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo("확인 기간 후 지급");
        assertThat(detail.at("/taxInvoice").isNull()).isTrue();
        assertThat(detail.at("/withholding/receiptLabel").asText()).isEqualTo("징수 예정액");
        assertThat(detail.at("/breakdown/rewardRateLabel").asText()).isEqualTo("상품별");
        assertThat(detail.at("/breakdown/rewardRates")).hasSize(2);
        assertThat(detail.at("/breakdown/rewardAmount").asLong()).isEqualTo(s.getRewardAmount());
        assertThat(detail.at("/breakdown/rewardAfterClawback").isMissingNode()).isTrue();
        assertThat(detail.at("/breakdown/rewardClawbackAmount").isMissingNode()).isTrue();
        assertThat(detail.at("/breakdown/pgFee").isMissingNode()).isTrue();
        assertThat(detail.at("/items/downloadAvailable").asBoolean()).isFalse();
        assertThat(detail.at("/items/preview/0/consumerNameMasked").isMissingNode()).isTrue();

        jdbc.update("UPDATE settlement SET review_due_at = ? WHERE settlement_id = ?",
                LocalDateTime.now().minusMinutes(1), s.getId());
        creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(jsonPath("$.review.canRequestAdjustment").value(false));
    }

    @Test
    @DisplayName("C-08(지급) 인플루언서 몫만 FAILED — 정산 라벨 지급 실패 · 내 행 「지급 실패 · 재지급 예정」 · payoutDate = null · 브랜드 행 지급 완료")
    void creatorPayoutFailed() throws Exception {
        registerSellerAccount();
        registerCreatorAccount();
        registerCreatorResidentNumber();
        Settlement s = confirm(reviewing());
        payoutGateway.failFor(SettlementPayee.CREATOR, "BANK_REJECTED", "예금주 불일치");
        pay(s, s.getPayoutDueDate());

        creatorGet(SETTLEMENTS).andExpect(jsonPath("$.content[0].status").value("PAYOUT_FAILED"))
                .andExpect(jsonPath("$.content[0].payoutDate").doesNotExist());
        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()));
        assertThat(detail.at("/settlement/status").asText()).isEqualTo("PAYOUT_FAILED");
        assertThat(detail.at("/payouts/rows/0/status").asText()).isEqualTo("FAILED");
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo("지급 실패 · 재지급 예정");
        assertThat(detail.at("/payouts/rows/1/status").asText()).isEqualTo("PAID");
        assertThat(detail.at("/payouts/rows/1/statusLabel").asText()).endsWith("지급 완료");
        assertThat(detail.at("/payment/accountNumberMasked").asText()).isEqualTo("******789012");
        assertThat(detail.at("/payment/accountHolder").asText()).isEqualTo("김지민");
        assertThat(detail.at("/timeline/payoutDueNote").asText()).startsWith("자동 확정 ");
    }

    @Test
    @DisplayName("C-09 명세 — 페이지 · 확정 전 다운로드 409 · xlsx 에 소비자 열 없음")
    void items() throws Exception {
        Settlement s = reviewing();

        creatorGet(SETTLEMENTS + "/" + s.getId() + "/items").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].consumerNameMasked").doesNotExist())
                .andExpect(jsonPath("$.content[0].subOrderNumber").doesNotExist());
        creatorGet(SETTLEMENTS + "/" + s.getId() + "/items/download").andExpect(status().isConflict());

        confirm(s);
        byte[] xlsx = creatorGet(SETTLEMENTS + "/" + s.getId() + "/items/download").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        List<List<String>> rows = readSheet(xlsx);
        assertThat(rows.get(0)).contains("주문번호", "상품", "리워드").doesNotContain("주문자", "하위주문번호", "정산번호");
        assertThat(rows.size()).isGreaterThanOrEqualTo(2 + 1 + 3);
    }

    @Test
    @DisplayName("C-04 상세 ADJUSTING — adjustment.turn · 내 요청 금액 · review = null · 수취자 행 「보류 중」")
    void adjustingDetail() throws Exception {
        Settlement s = reviewing();
        mockMvc.perform(post(SETTLEMENTS + "/" + s.getId() + "/adjustment")
                        .header(HttpHeaders.AUTHORIZATION, creatorToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("rewardAmount", s.getRewardAmount() + 5_000, "reason", "추가 콘텐츠"))))
                .andExpect(status().isCreated());

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.get("settlement").get("status").asText()).isEqualTo("ADJUSTING");
        assertThat(detail.get("review").isNull()).isTrue();
        JsonNode adjustment = detail.get("adjustment");
        assertThat(adjustment.get("turn").asText()).isEqualTo("THEIR_TURN");
        assertThat(adjustment.get("requesterType").asText()).isEqualTo("CREATOR");
        assertThat(adjustment.get("myLatestAmount").asLong()).isEqualTo(s.getRewardAmount() + 5_000);
        assertThat(adjustment.get("proposals").get(0).get("mine").asBoolean()).isTrue();
        assertThat(adjustment.get("remainingBusinessDays").asInt()).isPositive();
        assertThat(detail.get("payouts").get("shownAfterConfirm").asBoolean()).isTrue();
        detail.get("payouts").get("rows").forEach(row ->
                assertThat(row.get("statusLabel").asText()).isEqualTo("보류 중"));
    }

    // ------------------------------------------------------------------ 증빙(단계 7)

    private static final byte[] PDF = "%PDF-1.4 invoice".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    private static org.springframework.mock.web.MockMultipartFile pdf() {
        return new org.springframework.mock.web.MockMultipartFile("attachment", "invoice.pdf", "application/pdf", PDF);
    }

    /** 세금계산서 파일 제출(2026-12-09 — 승인번호 입력 폐기) — PDF 를 올린다. */
    private org.springframework.test.web.servlet.ResultActions submitInvoice(Settlement s) throws Exception {
        return submitInvoice(s, pdf());
    }

    private org.springframework.test.web.servlet.ResultActions submitInvoice(Settlement s,
                                                                            org.springframework.mock.web.MockMultipartFile file)
            throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart(SETTLEMENTS + "/" + s.getId() + "/tax-invoice");
        if (file != null) {
            request.file(file);
        }
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, creatorToken));
    }

    @Test
    @DisplayName("C-06 사업자 확정 직후 — 세금계산서 카드 PENDING_INPUT · 공급받는자 = 공구 브랜드 · 품목 · 내 행 BLOCKED 「발행 필요」 · 문장 「발행 확인 후 + 3영업일」 · 요약 attentionCount 가산")
    void businessCardAfterConfirm() throws Exception {
        makeCreatorBusiness();
        Settlement waiting = reviewing();
        // 확인 기간에도 확정일이 아니라 발행 확인일부터 센다 — 날짜는 아직 모른다(2027-01-01 요청 4-2 7번)
        String forecast = json(creatorGet(SETTLEMENTS + "/" + waiting.getId())).findValue("payoutForecast").toString();
        assertThat(forecast).contains("TAX_INVOICE_VERIFIED").contains("발행 확인일 + 3영업일").contains("\"date\":null");
        Settlement s = confirm(waiting);

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/taxInvoice/cardStatus").asText()).isEqualTo("PENDING_INPUT");
        // 공급받는자 = 공구 브랜드의 사업자 정보(2026-12-08 리워드 세무 구조) · 품목 「공동구매 리워드 (공동구매명)」.
        assertThat(detail.at("/taxInvoice/supplier").isMissingNode()).isTrue();
        assertThat(detail.at("/taxInvoice/recipient/name").asText()).isNotBlank().isNotEqualTo("쇼룸즈");
        assertThat(detail.at("/taxInvoice/itemName").asText())
                .isEqualTo("공동구매 리워드 (" + detail.at("/settlement/groupBuyTitle").asText() + ")");
        assertThat(detail.at("/taxInvoice/approvalNumber").isMissingNode()).isTrue();
        assertThat(detail.at("/taxInvoice/supplyAmount").asLong()).isEqualTo(s.getRewardAfterClawback());
        assertThat(detail.at("/taxInvoice/vatAmount").asLong()).isEqualTo(s.getCreatorVatAmount());
        assertThat(detail.at("/timeline/payoutDueDate").isNull()).isTrue();
        assertThat(detail.at("/timeline/payoutDueNote").asText()).isEqualTo("발행 확인 후 + 3영업일");
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo("발행 필요");
        assertThat(detail.at("/withholding").isNull()).isTrue();
        creatorGet(SETTLEMENTS + "/summary").andExpect(jsonPath("$.attentionCount").value(1));
    }

    @Test
    @DisplayName("[56 A1] 계좌 확인 중 확정 — 사유 코드 없이 보류된 내 행도 목록 · 상세 · 분배 행에 「정산 계좌 확인 중」 · 「계좌 확인 후 지급」 · 정지 아님")
    void accountCheckHoldAtConfirm() throws Exception {
        registerCreatorAccount();
        jdbc.update("UPDATE creator SET account_verification_status = 'VERIFYING' WHERE creator_id = ?", creator.getId());
        Settlement s = confirm(reviewing());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.BLOCKED);
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getFailCode()).isNull();

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/settlement/payoutHold/reason").asText()).isEqualTo("CREATOR_ACCOUNT_UNVERIFIED");
        assertThat(detail.at("/settlement/payoutHold/label").asText()).isEqualTo("정산 계좌 확인 중");
        assertThat(detail.at("/settlement/payoutHold/scheduleLabel").asText()).isEqualTo("계좌 확인 후 지급");
        assertThat(detail.at("/settlement/payoutHold/sanction").asBoolean()).isFalse();
        assertThat(detail.at("/payouts/rows/0/hold/reason").asText()).isEqualTo("CREATOR_ACCOUNT_UNVERIFIED");
        creatorGet(SETTLEMENTS)
                .andExpect(jsonPath("$.content[0].settlementId").value(s.getId()))
                .andExpect(jsonPath("$.content[0].payoutHold.reason").value("CREATOR_ACCOUNT_UNVERIFIED"));
    }

    @Test
    @DisplayName("[56 A2] 사업자 · 계산서 확인 뒤 정지 — 내 행 「발행 필요」 대신 정지 사유 라벨 · 지급 예정일 「정지 해제 다음 영업일 지급」")
    void businessSuspendedAfterInvoiceVerified() throws Exception {
        makeCreatorBusiness();
        registerCreatorAccount();
        Settlement s = confirm(reviewing());
        submitInvoice(s).andExpect(status().isOk());
        Long invoiceId = jdbc.queryForObject("SELECT document_id FROM settlement_tax_document WHERE settlement_id = ? "
                + "AND type = 'CREATOR_TAX_INVOICE'", Long.class, s.getId());
        adminPost("/v1/admin/settlements/" + s.getId() + "/tax-documents/" + invoiceId + "/verify",
                Map.of("result", "APPROVE")).andExpect(status().isOk());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.SCHEDULED);
        adminPost("/v1/admin/creators/" + creator.getId() + "/suspend", Map.of("reason", "SETTLEMENT_INFO_MISMATCH"))
                .andExpect(status().isOk());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getFailCode()).isEqualTo("CREATOR_SUSPENDED");

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/taxInvoice/cardStatus").asText()).isEqualTo("VERIFIED");
        assertThat(detail.at("/timeline/payoutDueNote").asText()).isEqualTo("정지 해제 다음 영업일 지급");
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText())
                .isEqualTo(PayoutBlockReason.CREATOR_SUSPENDED.getLabel());
        assertThat(detail.at("/payment/dueNote").asText()).isEqualTo("정지 해제 다음 영업일 지급");
    }

    @Test
    @DisplayName("[56 A3] 사업자 원래 예정일 — 계산서 확인 전 보류는 null · 확인 뒤 정지로 보류되면 확인일 + 3영업일(보류 전 행 예정일)")
    void businessOriginalDueDate() throws Exception {
        makeCreatorBusiness();
        Settlement s = confirm(reviewing());
        creatorGet(SETTLEMENTS + "/" + s.getId())
                .andExpect(jsonPath("$.settlement.payoutHold.reason").value("TAX_INVOICE_UNVERIFIED"))
                .andExpect(jsonPath("$.settlement.payoutHold.originalDueDate").value(org.hamcrest.Matchers.nullValue()));

        submitInvoice(s).andExpect(status().isOk());
        Long invoiceId = jdbc.queryForObject("SELECT document_id FROM settlement_tax_document WHERE settlement_id = ? "
                + "AND type = 'CREATOR_TAX_INVOICE'", Long.class, s.getId());
        adminPost("/v1/admin/settlements/" + s.getId() + "/tax-documents/" + invoiceId + "/verify",
                Map.of("result", "APPROVE")).andExpect(status().isOk());
        java.time.LocalDate scheduled = payout(s.getId(), SettlementPayee.CREATOR).getDueDate();
        assertThat(scheduled).isNotNull().isNotEqualTo(s.getPayoutDueDate());
        adminPost("/v1/admin/creators/" + creator.getId() + "/suspend", Map.of("reason", "SETTLEMENT_INFO_MISMATCH"))
                .andExpect(status().isOk());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getDueDate()).isNull();

        creatorGet(SETTLEMENTS + "/" + s.getId())
                .andExpect(jsonPath("$.settlement.payoutHold.reason").value("CREATOR_SUSPENDED"))
                .andExpect(jsonPath("$.settlement.payoutHold.originalDueDate").value(scheduled.toString()))
                .andExpect(jsonPath("$.payouts.rows[0].hold.originalDueDate").value(scheduled.toString()));
    }

    @Test
    @DisplayName("[56 A2] 사업자 · 계산서 제출 전 계좌 확인 중 — 내 행 「정산 계좌 확인 중」 · 「계좌 확인 후 지급」 · 세금계산서 카드는 그대로 발행 필요")
    void businessAccountCheckBeforeInvoice() throws Exception {
        makeCreatorBusiness();
        registerCreatorAccount();
        jdbc.update("UPDATE creator SET account_verification_status = 'VERIFYING' WHERE creator_id = ?", creator.getId());
        Settlement s = confirm(reviewing());

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/taxInvoice/cardStatus").asText()).isEqualTo("PENDING_INPUT");
        assertThat(detail.at("/timeline/payoutDueNote").asText()).isEqualTo("계좌 확인 후 지급");
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo("정산 계좌 확인 중");

        // 계좌 확인이 끝나면 남은 사유(세금계산서)로 돌아간다.
        jdbc.update("UPDATE creator SET account_verification_status = 'VERIFIED' WHERE creator_id = ?", creator.getId());
        creatorGet(SETTLEMENTS + "/" + s.getId())
                .andExpect(jsonPath("$.timeline.payoutDueNote").value("발행 확인 후 + 3영업일"))
                .andExpect(jsonPath("$.payouts.rows[0].statusLabel").value("발행 필요"));
    }

    @Test
    @DisplayName("[56 A2-04] 비사업자 · 정지 중 확정 — 내 행 「지급 보류」 대신 정지 사유 라벨 · 지급 예정일 「정지 해제 다음 영업일 지급」 · 해제 뒤 정지 문구가 사라진다")
    void nonBusinessSuspendedLabels() throws Exception {
        registerCreatorAccount();
        adminPost("/v1/admin/creators/" + creator.getId() + "/suspend", Map.of("reason", "SETTLEMENT_INFO_MISMATCH"))
                .andExpect(status().isOk());
        Settlement s = confirm(reviewing());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.BLOCKED);

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo(PayoutBlockReason.CREATOR_SUSPENDED.getLabel());
        assertThat(detail.at("/timeline/payoutDueNote").asText()).isEqualTo("정지 해제 다음 영업일 지급");
        assertThat(detail.at("/payment/dueNote").asText()).isEqualTo("정지 해제 다음 영업일 지급");
        assertThat(detail.at("/settlement/payoutHold/sanction").asBoolean()).isTrue();
        assertThat(detail.toString()).doesNotContain("지급 보류", "보류 사유 해소 후 지급");

        adminPost("/v1/admin/creators/" + creator.getId() + "/release", Map.of("reason", "RESOLVED"))
                .andExpect(status().isOk());
        JsonNode released = json(creatorGet(SETTLEMENTS + "/" + s.getId()));
        assertThat(released.at("/settlement/payoutHold").isNull() || released.at("/settlement/payoutHold").isMissingNode()).isTrue();
        assertThat(released.at("/payouts/rows/0/statusLabel").asText()).isNotEqualTo(PayoutBlockReason.CREATOR_SUSPENDED.getLabel());
    }

    @Test
    @DisplayName("[56 A2-05] 사업자 · 계산서 제출 전 정지 — 사유 우선순위(정지 → 계좌 → 계산서)로 지급 예정일 문구는 정지 기준 · 세금계산서 카드는 그대로 발행 필요")
    void businessSuspendedBeforeInvoice() throws Exception {
        makeCreatorBusiness();
        registerCreatorAccount();
        adminPost("/v1/admin/creators/" + creator.getId() + "/suspend", Map.of("reason", "SETTLEMENT_INFO_MISMATCH"))
                .andExpect(status().isOk());
        Settlement s = confirm(reviewing());

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/taxInvoice/cardStatus").asText()).isEqualTo("PENDING_INPUT");
        assertThat(detail.at("/settlement/payoutHold/reason").asText()).isEqualTo("CREATOR_SUSPENDED");
        assertThat(detail.at("/timeline/payoutDueNote").asText()).isEqualTo("정지 해제 다음 영업일 지급");
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo(PayoutBlockReason.CREATOR_SUSPENDED.getLabel());
    }

    /** 56 수정 기록 5-1 — 행에 사유 코드가 이미 있으면 판정보다 코드가 이긴다. */
    @Test
    @DisplayName("[56 A1-05] 계좌 확인 사유 코드로 보류된 뒤 정지 — 코드가 이긴다: 「정산 계좌 확인 중」 · sanction false")
    void codedHoldWinsOverLaterSuspension() throws Exception {
        registerCreatorAccount();
        Settlement s = confirm(reviewing());
        jdbc.update("UPDATE settlement_payout SET status = 'BLOCKED', fail_code = 'CREATOR_ACCOUNT_UNVERIFIED', due_date = NULL "
                + "WHERE settlement_id = ? AND payee = 'CREATOR'", s.getId());
        adminPost("/v1/admin/creators/" + creator.getId() + "/suspend", Map.of("reason", "SETTLEMENT_INFO_MISMATCH"))
                .andExpect(status().isOk());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getFailCode()).isEqualTo("CREATOR_ACCOUNT_UNVERIFIED");

        creatorGet(SETTLEMENTS + "/" + s.getId())
                .andExpect(jsonPath("$.settlement.payoutHold.reason").value("CREATOR_ACCOUNT_UNVERIFIED"))
                .andExpect(jsonPath("$.settlement.payoutHold.sanction").value(false))
                .andExpect(jsonPath("$.payouts.rows[0].statusLabel").value("정산 계좌 확인 중"));
    }

    @Test
    @DisplayName("[56 A1-06] 원인이 풀렸는데 재판정 전인 코드 없는 보류 — payoutHold null · 예전 문구 「지급 보류」 · 「보류 사유 해소 후 지급」")
    void uncodedHoldWithoutCurrentReason() throws Exception {
        registerCreatorAccount();
        jdbc.update("UPDATE creator SET account_verification_status = 'VERIFYING' WHERE creator_id = ?", creator.getId());
        Settlement s = confirm(reviewing());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getFailCode()).isNull();
        // 배치가 다시 판정하기 전 — 계좌 확인만 끝났다(행은 아직 BLOCKED).
        jdbc.update("UPDATE creator SET account_verification_status = 'VERIFIED' WHERE creator_id = ?", creator.getId());
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.BLOCKED);

        JsonNode detail = json(creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(status().isOk()));
        assertThat(detail.at("/settlement/payoutHold").isNull() || detail.at("/settlement/payoutHold").isMissingNode()).isTrue();
        assertThat(detail.at("/payouts/rows/0/statusLabel").asText()).isEqualTo("지급 보류");
        assertThat(detail.at("/timeline/payoutDueNote").asText()).isEqualTo("보류 사유 해소 후 지급");
    }

    @Test
    @DisplayName("C-07 제출 검증 — 비사업자 409 · 확정 전 409 · 파일 없음 400 · PDF/JPG/PNG 아님 400 · 정상(JPG) → 「확인 중」 · 반려 뒤 새 파일(PNG)로 교체 · 이력 보존")
    void submitValidation() throws Exception {
        Settlement individual = confirm(seedSettlement("가을 립밤 공구", 1_000_000, SettlementStatus.REVIEWING));
        submitInvoice(individual).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_TAX_INVOICE_NOT_REQUIRED"));

        makeCreatorBusiness();
        Settlement s = reviewing();
        submitInvoice(s).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_TAX_INVOICE_NOT_OPEN"));
        confirm(s);
        submitInvoice(s, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        submitInvoice(s, new org.springframework.mock.web.MockMultipartFile("attachment", "invoice.png", "image/png",
                new byte[]{1, 2, 3})).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        submitInvoice(otherSettlementOf(s)).andExpect(status().isNotFound());

        byte[] jpg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
        submitInvoice(s, new org.springframework.mock.web.MockMultipartFile("attachment", "invoice.jpg", "image/jpeg", jpg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settlementId").value(s.getId()))
                .andExpect(jsonPath("$.taxInvoice.cardStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.taxInvoice.attachmentName").value("invoice.jpg"))
                .andExpect(jsonPath("$.taxInvoice.attachmentContentType").value("image/jpeg"))
                .andExpect(jsonPath("$.taxInvoice.recipient.name").isNotEmpty());
        creatorGet(SETTLEMENTS + "/" + s.getId()).andExpect(jsonPath("$.payouts.rows[0].statusLabel").value("확인 중"))
                .andExpect(jsonPath("$.timeline.payoutDueNote").value("확인 후 + 3영업일"));
        creatorGet(SETTLEMENTS + "/" + s.getId() + "/tax-invoice/attachment").andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType("image/jpeg"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes(jpg));
        submitInvoice(s).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_TAX_INVOICE_NOT_OPEN"));

        // 반려(사유 텍스트) → 새 파일로 재제출 — 같은 행 · 파일 교체 · 이전 파일은 제출 이력에 남는다.
        Long invoiceId = jdbc.queryForObject("SELECT document_id FROM settlement_tax_document WHERE settlement_id = ? "
                + "AND type = 'CREATOR_TAX_INVOICE'", Long.class, s.getId());
        adminPost("/v1/admin/settlements/" + s.getId() + "/tax-documents/" + invoiceId + "/verify",
                Map.of("result", "REJECT", "rejectReason", "공급받는자 상호가 다릅니다")).andExpect(status().isOk());
        creatorGet(SETTLEMENTS + "/" + s.getId())
                .andExpect(jsonPath("$.taxInvoice.cardStatus").value("REJECTED"))
                .andExpect(jsonPath("$.taxInvoice.rejectReason").value("공급받는자 상호가 다릅니다"))
                .andExpect(jsonPath("$.payouts.rows[0].statusLabel").value("반려 · 재제출 필요"));
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 9};
        submitInvoice(s, new org.springframework.mock.web.MockMultipartFile("attachment", "invoice2.png", "image/png", png))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxInvoice.cardStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.taxInvoice.rejectReason").doesNotExist())
                .andExpect(jsonPath("$.taxInvoice.attachmentName").value("invoice2.png"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM settlement_tax_document_file WHERE document_id = ?",
                Integer.class, invoiceId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM settlement_tax_document WHERE settlement_id = ? "
                + "AND type = 'CREATOR_TAX_INVOICE'", Integer.class, s.getId())).isEqualTo(1);
    }

    /** 다른 크리에이터의 정산 — 내 토큰으로 제출하면 404. */
    private Settlement otherSettlementOf(Settlement mine) {
        Creator other = createCreator("다른_쇼룸2", "other-creator2");
        jdbc.update("UPDATE settlement SET creator_id = ? WHERE settlement_id = ?", other.getId(),
                seedSettlement("다른 공구", 1_000_000, SettlementStatus.PAYOUT_SCHEDULED).getId());
        return settlementRepository.findAll().stream()
                .filter(x -> other.getId().equals(x.getCreatorId())).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("C-10 연간 지급 내역 — 비사업자 원천징수 열 · 데이터 없는 해 404")
    void annualStatement() throws Exception {
        registerSellerAccount();
        registerCreatorAccount();
        registerCreatorResidentNumber();
        Settlement s = pay(confirm(reviewing()), java.time.LocalDate.now().plusDays(30));
        assertThat(s.getStatus()).isEqualTo(SettlementStatus.PAID);
        int year = payout(s.getId(), SettlementPayee.CREATOR).getPaidAt().getYear();

        byte[] xlsx = creatorGet(SETTLEMENTS + "/annual-statement?year=" + year).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        List<List<String>> rows = readSheet(xlsx);
        assertThat(rows.get(0)).contains("소득세", "지방소득세").doesNotContain("부가세");
        assertThat(rows.get(1)).contains(s.getSettlementNumber());
        assertThat(rows.get(rows.size() - 1).get(0)).isEqualTo("합계");
        creatorGet(SETTLEMENTS + "/annual-statement?year=" + (year - 1)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("C-10 연간 지급 내역(사업자) — 부가세 · 세금계산서 승인번호 열 · 원천징수 열 없음 · 합계 행 부가세 = 행 합")
    void annualStatementForBusiness() throws Exception {
        makeCreatorBusiness();
        registerSellerAccount();
        registerCreatorAccount();
        Settlement s = confirm(reviewing());
        submitInvoice(s).andExpect(status().isOk());
        Long invoiceId = jdbc.queryForObject("SELECT document_id FROM settlement_tax_document WHERE settlement_id = ? "
                + "AND type = 'CREATOR_TAX_INVOICE'", Long.class, s.getId());
        adminPost("/v1/admin/settlements/" + s.getId() + "/tax-documents/" + invoiceId + "/verify",
                java.util.Map.of("result", "APPROVE", "approvalNumber", "20261007-41000012-38475920"))
                .andExpect(status().isOk());
        Settlement paid = pay(s, java.time.LocalDate.now().plusDays(30));
        assertThat(paid.getStatus()).isEqualTo(SettlementStatus.PAID);
        int year = payout(s.getId(), SettlementPayee.CREATOR).getPaidAt().getYear();

        List<List<String>> rows = readSheet(creatorGet(SETTLEMENTS + "/annual-statement?year=" + year)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());

        assertThat(rows.get(0)).contains("부가세", "세금계산서 승인번호").doesNotContain("소득세", "지방소득세");
        assertThat(rows).hasSize(3);
        List<String> line = rows.get(1);
        assertThat(line.get(0)).isEqualTo(s.getSettlementNumber());
        assertThat(line).contains("20261007-41000012-38475920");
        int vatColumn = rows.get(0).indexOf("부가세");
        assertThat(Long.parseLong(line.get(vatColumn).replace(",", ""))).isEqualTo(paid.getCreatorVatAmount()).isPositive();
        assertThat(rows.get(2).get(0)).isEqualTo("합계");
        assertThat(Long.parseLong(rows.get(2).get(vatColumn).replace(",", ""))).isEqualTo(paid.getCreatorVatAmount());
    }
}
