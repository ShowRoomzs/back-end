package showroomz.api.scenario;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.message.type.ThreadEventCode;
import showroomz.domain.notification.service.NotificationDeadlineNoticeService;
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
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1222 — 현금영수증 제출 기한(입금일 + 5일) · 안내 3번 · 「미제출」 표시와 어드민 모아 보기(S-4). 계획은 dev/65. */
@DisplayName("[통합] 1222 — 현금영수증 제출 기한 · 미제출")
class Delivery1222CashReceiptDeadlineIntegrationTest extends SettlementTestSupport {

    private static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);
    private static final LocalDate PAID_ON = LocalDate.of(2026, 10, 14);
    private static final LocalDate DUE_ON = LocalDate.of(2026, 10, 19);
    private static final String ADMIN = "/v1/admin/settlements";
    private static final String OVERDUE_TAB = ADMIN + "?tab=CASH_RECEIPT_OVERDUE";

    @Autowired private SettlementTaxDocumentRepository documents;
    @Autowired private SettlementTaxDocumentService taxDocuments;
    @Autowired private NotificationDeadlineNoticeService notices;

    // ------------------------------------------------------------------ 기한

    @Test
    @DisplayName("10.14 입금 → 기한 10.19(주말 포함) · 10.19 에는 미제출 아님 · 10.20 부터 미제출")
    void dueDateIsFiveCalendarDays() {
        SettlementTaxDocument document = receipt(paidOn(PAID_ON));

        assertThat(document.getDueDate()).isEqualTo(DUE_ON);
        assertThat(document.isSubmitOverdue(DUE_ON)).isFalse();
        assertThat(document.isSubmitOverdue(DUE_ON.plusDays(1))).isTrue();
    }

    @Test
    @DisplayName("공휴일이 끼어도 달력 5일 · UTC 서버에서도 한국 날짜로 센다")
    void holidaysCountAndUtcServer() {
        fixHolidays(); // 09.24 · 09.25 추석
        assertThat(taxDocuments.cashReceiptSubmitDueDate(LocalDate.of(2026, 9, 23).atTime(10, 0)))
                .isEqualTo(LocalDate.of(2026, 9, 28));

        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            // UTC 10.13 16:00 = 한국 10.14 01:00
            assertThat(taxDocuments.cashReceiptSubmitDueDate(LocalDate.of(2026, 10, 13).atTime(16, 0))).isEqualTo(DUE_ON);
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    @DisplayName("PG 송금 결과를 다음 날 확인해도 기한은 송금일 기준")
    void dueDateFollowsRemittanceDay() {
        payoutGateway.inicisMode();
        partnerGateway.inicisMode();
        fixture.createBank("004", "국민은행");
        fixture.createBank("088", "신한은행");
        // PG 수취인 등록에 필요한 회원 정보 — 확정 전에 채운다.
        jdbc.update("UPDATE seller SET representative_birthdate_enc = ? WHERE seller_id = ?",
                personalDataCipher.encrypt("19850314"), brand.seller().getId());
        jdbc.update("UPDATE creator SET phone_number = ?, business_email = ?, birthday = ?, business_registration_number = ? "
                + "WHERE creator_id = ?", "010-9876-5432", "jimin@example.com", "1997-05-05", "123-45-67890", creator.getId());
        Settlement s = confirmedSimplified();
        dueOn(s, PAID_ON);
        payoutService.distributeDue(PAID_ON.minusDays(1), PAID_ON.minusDays(1).atTime(10, 0), 200);
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.REQUESTED);
        payoutGateway.completeFor(SettlementPayee.BRAND);
        payoutGateway.completeFor(SettlementPayee.CREATOR);

        payoutService.pollResults(PAID_ON.plusDays(1).atTime(17, 0));

        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getPaidAt().toLocalDate()).isEqualTo(PAID_ON);
        assertThat(receipt(s).getDueDate()).isEqualTo(DUE_ON);
    }

    @Test
    @DisplayName("지급 실패에는 문서 · 기한이 없다 → 재지급된 날부터 5일")
    void retriedPayoutStartsOver() {
        Settlement s = confirmedSimplified();
        dueOn(s, PAID_ON);
        payoutGateway.failFor(SettlementPayee.CREATOR, "BANK_REJECTED", "은행 거절");
        pay(s, PAID_ON);
        assertThat(payout(s.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.FAILED);
        assertThat(documents.findBySettlementIdAndTypeAndClawbackIdIsNull(s.getId(), TaxDocumentType.CREATOR_CASH_RECEIPT)).isEmpty();

        payoutGateway.succeedFor(SettlementPayee.CREATOR);
        LocalDate retriedOn = PAID_ON.plusDays(6);
        jdbc.update("UPDATE settlement_payout SET status = 'SCHEDULED', due_date = ? WHERE settlement_id = ? AND payee = 'CREATOR'",
                retriedOn, s.getId());
        pay(s, retriedOn);

        assertThat(receipt(s).getDueDate()).isEqualTo(retriedOn.plusDays(5));
        assertThat(needed()).hasSize(1);
    }

    // ------------------------------------------------------------------ 알림

    @Test
    @DisplayName("안내 3번 — 지급일 · 3일째 · 5일째 문구 · 그 밖의 날은 없음 · 배치가 두 번 돌아도 한 건")
    void threeNotices() {
        Settlement s = paidOn(PAID_ON);
        String groupBuyName = title(s);
        assertThat(needed()).singleElement().satisfies(n -> {
            assertThat(n.get("title")).isEqualTo("현금영수증을 오늘 발급해 주세요");
            assertThat(n.get("body")).isEqualTo(groupBuyName + " · 파일은 10.19까지 올려요");
            assertThat(n.get("target_type")).isEqualTo("SETTLEMENT");
            assertThat(((Number) n.get("target_id")).longValue()).isEqualTo(s.getId());
        });

        for (int day = 1; day <= 8; day++) {
            morning(day);
            morning(day);
        }

        List<Map<String, Object>> all = needed();
        assertThat(all).extracting(n -> n.get("title")).containsExactly("현금영수증을 오늘 발급해 주세요",
                "현금영수증 제출이 2일 남았어요", "오늘까지 현금영수증을 올려 주세요");
        assertThat(all).extracting(n -> n.get("body")).containsExactly(groupBuyName + " · 파일은 10.19까지 올려요",
                groupBuyName + " · 10.19까지", groupBuyName);
        assertThat(all).allSatisfy(n -> assertThat(n.get("recipient_type")).isEqualTo("CREATOR"));
        // 3일째 · 5일째가 정확히 그날 나간다
        assertThat(notices.noticeCashReceiptDue(PAID_ON.plusDays(2).atTime(10, 0))).isZero();
        assertThat(notices.noticeCashReceiptDue(PAID_ON.plusDays(3).atTime(10, 0))).isEqualTo(1);
        assertThat(notices.noticeCashReceiptDue(PAID_ON.plusDays(4).atTime(10, 0))).isZero();
        assertThat(notices.noticeCashReceiptDue(PAID_ON.plusDays(5).atTime(10, 0))).isEqualTo(1);
        assertThat(notices.noticeCashReceiptDue(PAID_ON.plusDays(6).atTime(10, 0))).isZero();
    }

    @Test
    @DisplayName("파일을 올리면 안내가 멈춘다 — 반려된 뒤에도 기한 안내는 다시 나가지 않는다")
    void noticesStopAfterSubmit() throws Exception {
        Settlement s = paidOn(PAID_ON);
        submit(s).andExpect(status().isOk());
        morning(3);
        reject(s);
        morning(5);
        assertThat(needed()).hasSize(1);
    }

    @Test
    @DisplayName("스레드 안내 문장 — 「{공구명} 현금영수증을 10.19까지 올려 주세요」")
    void threadSentence() {
        assertThat(ThreadEventCode.CASH_RECEIPT_REQUESTED.text("촉촉 앰플 공구", "10.19까지"))
                .isEqualTo("촉촉 앰플 공구 현금영수증을 10.19까지 올려 주세요");
    }

    // ------------------------------------------------------------------ 옛 규칙 문서

    @Test
    @DisplayName("옛 규칙으로 확정 때 생긴 문서 — 이미 확인된 건은 요청 알림이 없고, 아직 올리지 않은 건은 기한이 채워지고 요청된다")
    void documentsFromOldRule() {
        Settlement s = confirmedSimplified();
        dueOn(s, PAID_ON);
        Long documentId = oldRuleDocument(s, TaxDocumentStatus.VERIFIED);
        pay(s, PAID_ON);
        assertThat(needed()).isEmpty();
        assertThat(documents.findById(documentId).orElseThrow().getDueDate()).isNull();

        jdbc.update("UPDATE settlement_tax_document SET status = 'PENDING_INPUT' WHERE document_id = ?", documentId);
        inTransaction(() -> {
            taxDocuments.onCreatorPaid(s.getId(), PAID_ON.atTime(10, 0), PAID_ON.atTime(10, 0));
            return null;
        });
        assertThat(receipt(s).getId()).isEqualTo(documentId);
        assertThat(receipt(s).getDueDate()).isEqualTo(DUE_ON);
        assertThat(needed()).hasSize(1);
    }

    @Test
    @DisplayName("옛 규칙 문서가 아직 요청 전(지급 전)이면 목록에 현금영수증을 내리지 않는다")
    void oldRuleDocumentBeforePayoutIsHiddenInList() throws Exception {
        Settlement s = confirmedSimplified();
        oldRuleDocument(s, TaxDocumentStatus.PENDING_INPUT);
        creatorGet("/v1/creator/settlements").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].cashReceipt").value(nullValue()));
        adminGet(OVERDUE_TAB).andExpect(jsonPath("$.content.length()").value(0));
    }

    // ------------------------------------------------------------------ 화면

    @Test
    @DisplayName("기한 마지막 날 — 스튜디오 · 파트너 목록 · 상세 · 홈 할 일에 기한 · 아직 미제출 아님")
    void lastDayIsNotOverdue() throws Exception {
        LocalDate today = LocalDate.now();
        Settlement s = paidOn(today.minusDays(5));

        for (ResultActions list : List.of(creatorGet("/v1/creator/settlements"), sellerGet("/v1/seller/settlements"))) {
            list.andExpect(status().isOk()).andExpect(jsonPath("$.content[0].status").value("PAID"))
                    .andExpect(jsonPath("$.content[0].cashReceipt.status").value("PENDING_INPUT"))
                    .andExpect(jsonPath("$.content[0].cashReceipt.submitDueDate").value(today.toString()))
                    .andExpect(jsonPath("$.content[0].cashReceipt.submitOverdue").value(false))
                    .andExpect(jsonPath("$.content[0].cashReceipt.autoConfirmAt").value(nullValue()));
        }
        creatorGet("/v1/creator/settlements/" + s.getId())
                .andExpect(jsonPath("$.cashReceipt.submitDueDate").value(today.toString()))
                .andExpect(jsonPath("$.cashReceipt.submitOverdue").value(false));
        sellerGet("/v1/seller/settlements/" + s.getId())
                .andExpect(jsonPath("$.cashReceipt.statusLabel").value("인플루언서 발급 대기"))
                .andExpect(jsonPath("$.cashReceipt.submitDueDate").value(today.toString()))
                .andExpect(jsonPath("$.payouts[?(@.payee == 'CREATOR')].note").value("리워드 전액 · 사업자라 원천징수 없음"));
        creatorGet("/v1/creator/home").andExpect(jsonPath("$.todos[0].dueAt").isNotEmpty())
                .andExpect(jsonPath("$.todos[0].dueLabel").value("%02d.%02d까지".formatted(today.getMonthValue(), today.getDayOfMonth())));
        adminGet(OVERDUE_TAB).andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("기한이 지나면 「미제출」(상태는 PENDING_INPUT · 정산은 지급 완료) → 늦게 올려도 받고 미제출이 풀린다 → 자동 확인")
    void overdueThenLateSubmit() throws Exception {
        Settlement s = paidOn(LocalDate.now().minusDays(6));

        for (ResultActions list : List.of(creatorGet("/v1/creator/settlements"), sellerGet("/v1/seller/settlements"))) {
            list.andExpect(jsonPath("$.content[0].status").value("PAID"))
                    .andExpect(jsonPath("$.content[0].cashReceipt.status").value("PENDING_INPUT"))
                    .andExpect(jsonPath("$.content[0].cashReceipt.submitOverdue").value(true));
        }
        creatorGet("/v1/creator/settlements/" + s.getId()).andExpect(jsonPath("$.cashReceipt.cardStatus").value("PENDING_INPUT"))
                .andExpect(jsonPath("$.cashReceipt.submitOverdue").value(true));
        sellerGet("/v1/seller/settlements/" + s.getId()).andExpect(jsonPath("$.cashReceipt.statusLabel").value("미제출"))
                .andExpect(jsonPath("$.cashReceipt.submitOverdue").value(true));
        creatorGet("/v1/creator/home").andExpect(jsonPath("$.todos[0].dueLabel").value("미제출"));

        submit(s).andExpect(status().isOk()).andExpect(jsonPath("$.cashReceipt.cardStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.cashReceipt.submitOverdue").value(false));
        sellerGet("/v1/seller/settlements").andExpect(jsonPath("$.content[0].cashReceipt.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.content[0].cashReceipt.submitOverdue").value(false))
                .andExpect(jsonPath("$.content[0].cashReceipt.autoConfirmAt").isNotEmpty());
        adminGet(OVERDUE_TAB).andExpect(jsonPath("$.content.length()").value(0));

        SettlementTaxDocument submitted = receipt(s);
        assertThat(taxDocuments.autoConfirmCashReceipt(submitted.getId(), submitted.getAutoConfirmAt().plusMinutes(1))).isTrue();
        assertThat(settlement(s.getId()).getStatus()).isEqualTo(SettlementStatus.PAID);
    }

    @Test
    @DisplayName("반려된 건은 기한이 지나도 「반려」 — 미제출이 아니고 어드민 미제출 탭에도 없다")
    void rejectedIsNotOverdue() throws Exception {
        Settlement s = paidOn(LocalDate.now().minusDays(10));
        submit(s).andExpect(status().isOk());
        reject(s);

        creatorGet("/v1/creator/settlements").andExpect(jsonPath("$.content[0].cashReceipt.status").value("REJECTED"))
                .andExpect(jsonPath("$.content[0].cashReceipt.submitOverdue").value(false));
        sellerGet("/v1/seller/settlements/" + s.getId())
                .andExpect(jsonPath("$.cashReceipt.statusLabel").value("반려 · 재제출 대기"))
                .andExpect(jsonPath("$.cashReceipt.submitOverdue").value(false));
        adminGet(OVERDUE_TAB).andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("현금영수증 대상이 아닌 정산은 목록에서 null")
    void otherSettlementsHaveNoReceipt() throws Exception {
        seedSettlement("비사업자 정산", 1_000_000, SettlementStatus.PAID);
        creatorGet("/v1/creator/settlements").andExpect(jsonPath("$.content[0].cashReceipt").value(nullValue()));
        sellerGet("/v1/seller/settlements").andExpect(jsonPath("$.content[0].cashReceipt").value(nullValue()));
    }

    @Test
    @DisplayName("미제출이 있어도 그 인플루언서의 다음 정산은 지급된다")
    void nextSettlementIsStillPaid() {
        LocalDate today = LocalDate.now();
        paidOn(today.minusDays(6));
        Settlement next = secondCashReceiptSettlement("다음 정산", today);

        pay(next, today);

        assertThat(payout(next.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.PAID);
        assertThat(receipt(next).getDueDate()).isEqualTo(today.plusDays(5));
    }

    // ------------------------------------------------------------------ 어드민

    @Test
    @DisplayName("어드민 「현금영수증 미제출」 탭 — 오래 지난 순 · 행 값 · 검색 · 브랜드 · 인플루언서 조건 · 탭 숫자 · 배지")
    void adminOverdueTab() throws Exception {
        LocalDate today = LocalDate.now();
        long badgeBefore = json(adminGet(ADMIN + "/summary")).get("gnbBadge").asLong();
        Settlement recent = paidOn(today.minusDays(6));
        long badgeAfterFirst = json(adminGet(ADMIN + "/summary")).get("gnbBadge").asLong();
        Settlement older = secondCashReceiptSettlement("오래된 앰플", today.minusDays(9));
        pay(older, today.minusDays(9));

        adminGet(OVERDUE_TAB).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.toolbar.count").value(2))
                .andExpect(jsonPath("$.content[0].settlementId").value(older.getId()))
                .andExpect(jsonPath("$.content[0].overdueDays").value(4))
                .andExpect(jsonPath("$.content[1].settlementId").value(recent.getId()))
                .andExpect(jsonPath("$.content[1].settlementNumber").value(recent.getSettlementNumber()))
                .andExpect(jsonPath("$.content[1].groupBuyId").value(recent.getGroupBuyId()))
                .andExpect(jsonPath("$.content[1].creatorId").value(creator.getId()))
                .andExpect(jsonPath("$.content[1].marketId").value(brand.marketId()))
                .andExpect(jsonPath("$.content[1].amount").value(recent.getRewardAfterClawback()))
                .andExpect(jsonPath("$.content[1].paidDate").value(today.minusDays(6).toString()))
                .andExpect(jsonPath("$.content[1].submitDueDate").value(today.minusDays(1).toString()))
                .andExpect(jsonPath("$.content[1].overdueDays").value(1));

        adminGet(OVERDUE_TAB + "&size=1&page=2").andExpect(jsonPath("$.content[0].settlementId").value(recent.getId()))
                .andExpect(jsonPath("$.pageInfo.totalResults").value(2));
        adminGet(OVERDUE_TAB + "&keyword=오래된").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].settlementId").value(older.getId()));
        adminGet(OVERDUE_TAB + "&keyword=" + recent.getSettlementNumber()).andExpect(jsonPath("$.content.length()").value(1));
        adminGet(OVERDUE_TAB + "&creatorId=" + creator.getId()).andExpect(jsonPath("$.content.length()").value(2));
        adminGet(OVERDUE_TAB + "&creatorId=999999").andExpect(jsonPath("$.content.length()").value(0));
        adminGet(OVERDUE_TAB + "&marketId=999999").andExpect(jsonPath("$.content.length()").value(0));

        // 배지 = 처리할 일(68 AI-24 · AI-7) — 첫 정산은 수수료 세금계산서 등록 + 현금영수증 요청, 확정을 거치지 않은 둘째는 현금영수증 요청만.
        adminGet(ADMIN + "/summary").andExpect(jsonPath("$.tabCounts.CASH_RECEIPT_OVERDUE").value(2))
                .andExpect(jsonPath("$.gnbBadge").value(badgeAfterFirst + 1));
        assertThat(badgeAfterFirst).isEqualTo(badgeBefore + 2);
    }

    @Test
    @DisplayName("어드민 상세 · 증빙 탭 — 「미제출」 · 제출 기한 · 공급받는자는 운영사가 아니라 공구 브랜드")
    void adminDetailAndEvidence() throws Exception {
        LocalDate dueDate = LocalDate.now().minusDays(1);
        Settlement s = paidOn(LocalDate.now().minusDays(6));
        String row = "$.taxDocuments[?(@.type == 'CREATOR_CASH_RECEIPT')]";
        String brandNumber = jdbc.queryForObject("SELECT business_reg_number FROM seller WHERE seller_id = ?",
                String.class, brand.seller().getId());

        adminGet(ADMIN + "/" + s.getId()).andExpect(status().isOk())
                .andExpect(jsonPath(row + ".status").value("PENDING_INPUT"))
                .andExpect(jsonPath(row + ".statusLabel").value("미제출"))
                .andExpect(jsonPath(row + ".submitOverdue").value(true))
                .andExpect(jsonPath(row + ".dueDate").value(dueDate.toString()))
                .andExpect(jsonPath(row + ".recipient.registrationNumber").value(brandNumber));
        String evidence = "$.content[?(@.type == 'CREATOR_CASH_RECEIPT')]";
        adminGet(ADMIN + "?tab=EVIDENCE").andExpect(jsonPath(evidence + ".statusLabel").value("미제출"))
                .andExpect(jsonPath(evidence + ".submitOverdue").value(true))
                .andExpect(jsonPath(evidence + ".dueAt").value(dueDate.toString()))
                .andExpect(jsonPath(evidence + ".payoutImpact").value("NONE"));
    }

    // ------------------------------------------------------------------

    private Settlement confirmedSimplified() {
        makeCreatorBusiness();
        jdbc.update("UPDATE creator SET tax_type = 'SIMPLIFIED_RECEIPT'");
        registerSellerAccount();
        registerCreatorAccount();
        confirmedGroup(creamVariant, 1);
        endGroupBuy();
        return confirm(generate(LocalDateTime.now().withNano(0)));
    }

    /** 인플루언서 · 브랜드 몫이 모두 그날 입금된 간이과세자 정산. */
    private Settlement paidOn(LocalDate date) {
        Settlement s = confirmedSimplified();
        dueOn(s, date);
        Settlement paid = pay(s, date);
        assertThat(paid.getStatus()).isEqualTo(SettlementStatus.PAID);
        return paid;
    }

    private void dueOn(Settlement s, LocalDate date) {
        jdbc.update("UPDATE settlement SET payout_due_date = ? WHERE settlement_id = ?", date, s.getId());
        jdbc.update("UPDATE settlement_payout SET due_date = ? WHERE settlement_id = ? AND status = 'SCHEDULED'", date, s.getId());
    }

    /** 같은 인플루언서의 다른 공구 정산 — 지급 예정까지. */
    private Settlement secondCashReceiptSettlement(String title, LocalDate dueDate) {
        Settlement s = seedSettlement(title, 100_000, SettlementStatus.PAYOUT_SCHEDULED);
        jdbc.update("UPDATE settlement SET payout_due_date = ?, creator_business_type = 'BUSINESS', "
                + "creator_tax_type = 'SIMPLIFIED_RECEIPT', evidence_type = 'CASH_RECEIPT' WHERE settlement_id = ?", dueDate, s.getId());
        jdbc.update("UPDATE settlement_payout SET status = 'SCHEDULED', due_date = ? WHERE settlement_id = ? AND payee <> 'PLATFORM'",
                dueDate, s.getId());
        jdbc.update("UPDATE settlement_payout SET status = 'NOT_APPLICABLE' WHERE settlement_id = ? AND payee = 'PLATFORM'", s.getId());
        return settlement(s.getId());
    }

    private Long oldRuleDocument(Settlement s, TaxDocumentStatus status) {
        return inTransaction(() -> documents.save(SettlementTaxDocument.create(s.getId(), TaxDocumentType.CREATOR_CASH_RECEIPT,
                status, s.getRewardAfterClawback(), 0, "김지민", null, null, null, LocalDateTime.now())).getId());
    }

    private SettlementTaxDocument receipt(Settlement s) {
        return documents.findBySettlementIdAndTypeAndClawbackIdIsNull(s.getId(), TaxDocumentType.CREATOR_CASH_RECEIPT).orElseThrow();
    }

    private String title(Settlement s) {
        return jdbc.queryForObject("SELECT c.title FROM contract c JOIN settlement s ON s.contract_id = c.contract_id "
                + "WHERE s.settlement_id = ?", String.class, s.getId());
    }

    /** 입금 N일째 아침 10시 배치. */
    private void morning(int day) {
        notices.noticeCashReceiptDue(PAID_ON.plusDays(day).atTime(10, 0));
    }

    private List<Map<String, Object>> needed() {
        return jdbc.queryForList("SELECT title, body, recipient_type, target_type, target_id FROM notification "
                + "WHERE type = 'CASH_RECEIPT_NEEDED' ORDER BY notification_id");
    }

    private void reject(Settlement s) throws Exception {
        sellerPost("/v1/seller/settlements/" + s.getId() + "/cash-receipt/reject", Map.of("reason", "금액이 달라요"))
                .andExpect(status().isOk());
    }

    private ResultActions submit(Settlement s) throws Exception {
        return mockMvc.perform(multipart("/v1/creator/settlements/" + s.getId() + "/cash-receipt")
                .file(new MockMultipartFile("attachment", "receipt.pdf", "application/pdf", PDF))
                .header(HttpHeaders.AUTHORIZATION, creatorToken));
    }
}
