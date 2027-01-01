package showroomz.api.scenario;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.service.SettlementTaxDocumentService;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1220 5단계 — 간이과세자(세금계산서 발급 불가) 현금영수증을 지급 뒤에 받는다(S절) · 지급 실패 건만 있으면 계좌를 바꿀 수 있다(Z-8 ④). */
@DisplayName("[통합] 1220 5단계 — 현금영수증은 지급 뒤에 · 자동 확인 알림 · 지급 실패와 계좌 변경")
class Delivery1220CashReceiptIntegrationTest extends SettlementTestSupport {

    private static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);

    @Autowired private SettlementTaxDocumentRepository documents;
    @Autowired private SettlementTaxDocumentService taxDocuments;

    @Test
    @DisplayName("확정은 지급을 막지 않고 문서도 없다 → 지급 완료가 문서 · 알림을 만든다 → 제출 · 반려 · 재제출 · 브랜드 확인 내내 정산은 지급 완료")
    void receiptComesAfterPayout() throws Exception {
        Settlement confirmed = confirmedSimplified();
        assertThat(payout(confirmed.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.SCHEDULED);
        assertThat(payout(confirmed.getId(), SettlementPayee.CREATOR).getDueDate())
                .isEqualTo(payout(confirmed.getId(), SettlementPayee.BRAND).getDueDate());
        assertThat(receipt(confirmed)).isEmpty();
        assertThat(notified("CASH_RECEIPT_NEEDED")).isZero();
        submit(confirmed).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_TAX_INVOICE_NOT_OPEN"));

        Settlement paid = pay(confirmed, payout(confirmed.getId(), SettlementPayee.BRAND).getDueDate());
        assertThat(paid.getStatus()).isEqualTo(SettlementStatus.PAID);
        SettlementTaxDocument document = receipt(paid).orElseThrow();
        assertThat(document.getStatus()).isEqualTo(TaxDocumentStatus.PENDING_INPUT);
        assertThat(document.getTotalAmount()).isEqualTo(paid.getRewardAfterClawback());
        assertThat(notified("CASH_RECEIPT_NEEDED")).isEqualTo(1);
        // 간이과세자는 원천징수 대상이 아니다
        assertThat(documents.findBySettlementIdAndTypeAndClawbackIdIsNull(paid.getId(), TaxDocumentType.WITHHOLDING_RECEIPT))
                .isEmpty();

        submit(paid).andExpect(status().isOk()).andExpect(jsonPath("$.cashReceipt.cardStatus").value("SUBMITTED"));
        assertThat(notified("CASH_RECEIPT_SUBMITTED")).isEqualTo(1);
        sellerPost("/v1/seller/settlements/" + paid.getId() + "/cash-receipt/reject", Map.of("reason", "금액이 달라요"))
                .andExpect(status().isOk());
        submit(paid).andExpect(status().isOk());
        // 확인할 현금영수증은 메뉴 배지에도 잡히고, 확인하면 빠진다(12-26 요청 3-10)
        sellerGet("/v1/seller/badges").andExpect(jsonPath("$.settlements").value(1));
        sellerPost("/v1/seller/settlements/" + paid.getId() + "/cash-receipt/confirm", Map.of()).andExpect(status().isOk());
        sellerGet("/v1/seller/badges").andExpect(jsonPath("$.settlements").value(0));

        assertThat(receipt(paid).orElseThrow().getStatus()).isEqualTo(TaxDocumentStatus.VERIFIED);
        assertThat(settlement(paid.getId()).getStatus()).isEqualTo(SettlementStatus.PAID);
        assertThat(payout(paid.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.PAID);
        assertThat(notified("CASH_RECEIPT_AUTO_CONFIRMED")).isZero(); // 브랜드가 직접 확인했다
    }

    @Test
    @DisplayName("브랜드가 답하지 않으면 자동 확인 — 브랜드에게도 「자동으로 확인됐어요」")
    void autoConfirmNotifiesBrand() throws Exception {
        Settlement confirmed = confirmedSimplified();
        Settlement paid = pay(confirmed, payout(confirmed.getId(), SettlementPayee.BRAND).getDueDate());
        submit(paid).andExpect(status().isOk());
        Long documentId = receipt(paid).orElseThrow().getId();
        LocalDateTime dueAt = receipt(paid).orElseThrow().getAutoConfirmAt();

        assertThat(taxDocuments.autoConfirmCashReceipt(documentId, dueAt.minusMinutes(1))).isFalse();
        assertThat(taxDocuments.autoConfirmCashReceipt(documentId, dueAt.plusMinutes(1))).isTrue();

        assertThat(receipt(paid).orElseThrow().getStatus()).isEqualTo(TaxDocumentStatus.VERIFIED);
        String row = "$.taxDocuments[?(@.type == 'CREATOR_CASH_RECEIPT')]";
        adminGet("/v1/admin/settlements/" + paid.getId()).andExpect(status().isOk())
                .andExpect(jsonPath(row + ".confirmedBy").value("AUTO"))
                .andExpect(jsonPath(row + ".autoConfirmAt").isNotEmpty())
                .andExpect(jsonPath(row + ".supplierRegistrationNumber").value((Object) null));
        assertThat(notified("CASH_RECEIPT_AUTO_CONFIRMED")).isEqualTo(1);
        assertThat(notified("CASH_RECEIPT_CONFIRMED")).isEqualTo(1);
    }

    @Test
    @DisplayName("옛 규칙으로 보류된 지급은 배치 앞단이 푼다")
    void oldRuleBlockIsReleased() {
        Settlement confirmed = confirmedSimplified();
        jdbc.update("UPDATE settlement_payout SET status = 'BLOCKED', fail_code = 'CASH_RECEIPT_UNCONFIRMED' "
                + "WHERE settlement_id = ? AND payee = 'CREATOR'", confirmed.getId());

        assertThat(payoutService.releaseBlocked(LocalDate.now())).isEqualTo(1);
        assertThat(payout(confirmed.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.SCHEDULED);
    }

    @Test
    @DisplayName("Z-8 ④ 지급 실패 건만 있으면 계좌 변경이 잠기지 않는다 · 지급 예정이 하나라도 있으면 잠긴다")
    void failedPayoutDoesNotLockAccount() throws Exception {
        Settlement failed = seedSettlement("돌아온 정산", 1_000_000, SettlementStatus.PAYOUT_FAILED);
        jdbc.update("UPDATE settlement_payout SET status = 'FAILED' WHERE settlement_id = ? AND payee = 'CREATOR'", failed.getId());
        creatorGet("/v1/creator/basic-info/settlement").andExpect(status().isOk())
                .andExpect(jsonPath("$.accountChangeLock").doesNotExist())
                .andExpect(jsonPath("$.actions.accountChange").value(true));

        Settlement scheduled = seedSettlement("예정 정산", 1_000_000, SettlementStatus.PAYOUT_SCHEDULED);
        jdbc.update("UPDATE settlement_payout SET status = 'SCHEDULED', due_date = ? WHERE settlement_id = ? AND payee = 'CREATOR'",
                LocalDate.now().plusDays(2), scheduled.getId());
        creatorGet("/v1/creator/basic-info/settlement").andExpect(jsonPath("$.accountChangeLock.payoutCount").value(1));
    }

    // ------------------------------------------------------------------

    private Settlement confirmedSimplified() {
        makeCreatorBusiness();
        jdbc.update("UPDATE creator SET tax_type = 'SIMPLIFIED_RECEIPT'");
        registerSellerAccount();
        registerCreatorAccount();
        confirmedGroup(creamVariant, 1);
        confirmedGroup(serumVariant, 1);
        endGroupBuy();
        return confirm(generate(LocalDateTime.now().withNano(0)));
    }

    private Optional<SettlementTaxDocument> receipt(Settlement s) {
        return documents.findBySettlementIdAndTypeAndClawbackIdIsNull(s.getId(), TaxDocumentType.CREATOR_CASH_RECEIPT);
    }

    private long notified(String type) {
        List<Long> ids = jdbc.queryForList("SELECT notification_id FROM notification WHERE type = ?", Long.class, type);
        return ids.size();
    }

    private ResultActions submit(Settlement s) throws Exception {
        return mockMvc.perform(multipart("/v1/creator/settlements/" + s.getId() + "/cash-receipt")
                .file(new MockMultipartFile("attachment", "receipt.pdf", "application/pdf", PDF))
                .header(HttpHeaders.AUTHORIZATION, creatorToken));
    }
}
