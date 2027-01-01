package showroomz.api.admin.settlement;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.product.entity.Product;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementClawback;
import showroomz.domain.settlement.repository.SettlementClawbackRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.service.SettlementClawbackService;
import showroomz.domain.settlement.type.ClawbackSide;
import showroomz.domain.settlement.type.ClawbackStatus;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.support.ContractOptions;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 정산 차감(44 어드민 설계서 6절 · ST-10) — 이미 생성된 정산의 항목이 운영자 사유 환불(06a B5 → 06c 집행)로 나가면 <b>브랜드 측 1행</b>이
 * 생기고 같은 마켓의 다음 정산에서 회수된다. 인플루언서 리워드는 차감하지 않는다(12-03_1 수정요청 G · 2026-12-04) — 리워드 몫도 브랜드가
 * 부담하고, 리워드분 수정세금계산서도 없다. 결정 전에 생긴 인플루언서 측 행은 반영하지 않고 남긴다(G-4).
 */
@DisplayName("정산 차감 — 발생(브랜드 측만) · 다음 정산 반영 · 이월 · 미회수 · 06c · 07a 차감 탭 · 파트너 · 스튜디오 D3")
class AdminSettlementClawbackIntegrationTest extends SettlementTestSupport {

    private static final String SETTLEMENTS = "/v1/admin/settlements";
    /** 크림 27,200 · 리워드 12% → 단위 리워드 3,264. */
    private static final long CREAM_REWARD = 3_264;
    /** 브랜드 측 = 환불분 − PG 수수료 floor(27,200 × 3.52%) − 플랫폼 수수료(베타 0%). 리워드를 빼지 않는다(12-03_1 G-2). */
    private static final long CREAM_BRAND = 27_200 - 957;

    @Autowired private SettlementClawbackRepository clawbackRepository;
    @Autowired private SettlementTaxDocumentRepository documentRepository;
    @Autowired private SettlementClawbackService clawbackService;
    @Autowired private showroomz.domain.settlement.service.SettlementReader settlementReader;

    @Test
    @DisplayName("ST-10 확정 정산 항목 환불 → 이번 정산 불변 · CLW 브랜드 1행 PENDING → 다음 정산에서 회수 · 리워드 차감 없음 · 수정세금계산서 없음")
    void clawbackRegisteredAndAppliedToNextSettlement() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        confirmedGroup(serumVariant, 1);
        endGroupBuy();
        Settlement first = confirm(generate(LocalDateTime.now().withNano(0)));
        Settlement firstBefore = settlement(first.getId());

        Long refundTaskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 27_200);

        // 이번 정산 금액은 고치지 않는다(스냅샷) — 차감 행만 생긴다.
        Settlement firstAfter = settlement(first.getId());
        assertThat(firstAfter.getBrandPayoutAmount()).isEqualTo(firstBefore.getBrandPayoutAmount());
        assertThat(firstAfter.getRewardAmount()).isEqualTo(firstBefore.getRewardAmount());
        List<SettlementClawback> rows = clawbackRepository.findByRefundTaskIdOrderByIdAsc(refundTaskId);
        assertThat(rows).extracting(SettlementClawback::getSide, SettlementClawback::getAmount,
                        SettlementClawback::getStatus, SettlementClawback::getSeq)
                .containsExactly(tuple(ClawbackSide.BRAND, CREAM_BRAND, ClawbackStatus.PENDING, 1));
        String number = rows.get(0).getClawbackNumber();
        assertThat(number).isEqualTo("CLW-0001");
        assertThat(settlementEvents(first.getId())).contains(SettlementEventType.CLAWBACK_REGISTERED);
        // 06c — 환불 큐 행의 정산 블록 · 06a ④ — 하위주문의 차감 행.
        adminGet(ADMIN_REFUNDS + "/" + refundTaskId).andExpect(status().isOk())
                .andExpect(jsonPath("$.settlement.state").value("SETTLED"))
                .andExpect(jsonPath("$.settlement.clawback.clawbackNumber").value(number))
                .andExpect(jsonPath("$.settlement.clawback.status").value("PENDING"));
        adminGet(ADMIN_ORDERS + "/" + creamGroup.getOrder().getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].settlement.clawbacks.length()").value(1));

        // 다음 공구 — 같은 브랜드 · 같은 인플루언서 · 크림 2개(브랜드 지급이 차감보다 크다).
        Settlement next = nextSettlementWithCreams(2);
        assertThat(next.getBrandClawbackAmount()).isEqualTo(CREAM_BRAND);
        assertThat(next.getRewardClawbackAmount()).isZero();
        assertThat(next.getRewardAfterClawback()).isEqualTo(next.getRewardAmount());
        assertThat(next.getBrandPayoutAmount()).isEqualTo(next.getBrandPayoutBeforeClawback() - CREAM_BRAND);
        assertThat(clawbackRepository.findAll()).extracting(SettlementClawback::getSide, SettlementClawback::getSeq,
                        SettlementClawback::getStatus, SettlementClawback::getAmount)
                .containsExactly(tuple(ClawbackSide.BRAND, 1, ClawbackStatus.APPLIED, CREAM_BRAND));
        assertThat(settlementEvents(next.getId())).contains(SettlementEventType.CLAWBACK_APPLIED);
        // 리워드를 돌려받지 않으므로 리워드분 수정세금계산서(마이너스)도 없다(G-3).
        assertThat(documentRepository.findBySettlementIdOrderByIdAsc(next.getId()))
                .noneMatch(d -> d.getType() == TaxDocumentType.BRAND_TAX_INVOICE_CREDIT);

        // 07b D3 · 파트너 D3(P6) · 스튜디오 D3(C-05)
        JsonNode admin = json(adminGet(SETTLEMENTS + "/" + next.getId()).andExpect(status().isOk()));
        assertThat(admin.at("/clawbacksApplied/0/clawbackNumber").asText()).isEqualTo(number);
        assertThat(admin.at("/clawbacksApplied/0/brandAmount").asLong()).isEqualTo(CREAM_BRAND);
        assertThat(admin.at("/clawbacksApplied/0/creatorAmount").asLong()).isZero();
        assertThat(admin.at("/clawbacksApplied/0/originSettlementNumber").asText())
                .isEqualTo(first.getSettlementNumber());
        JsonNode partner = json(sellerGet("/v1/seller/settlements/" + next.getId()).andExpect(status().isOk()));
        assertThat(partner.at("/breakdown/clawbacks/0/amount").asLong()).isEqualTo(CREAM_BRAND);
        assertThat(partner.at("/breakdown/clawbacks/0/reasonLabel").asText()).isEqualTo("구매확정 후 하자");
        assertThat(partner.at("/breakdown/brandClawbackAmount").asLong()).isEqualTo(CREAM_BRAND);
        JsonNode studio = json(creatorGet("/v1/creator/settlements/" + next.getId()).andExpect(status().isOk()));
        // 개편정리 2026-12-09 2-4 — 스튜디오는 차감 블록 · 차감 후 리워드를 내리지 않는다(G-1 · 리워드 그대로).
        assertThat(studio.at("/clawbacks").isMissingNode()).isTrue();
        assertThat(studio.at("/breakdown/rewardAfterClawback").isMissingNode()).isTrue();
        assertThat(studio.at("/breakdown/rewardAmount").asLong()).isEqualTo(next.getRewardAmount());
    }

    @Test
    @DisplayName("12-03_1 G-4 — 결정 전에 생긴 인플루언서 측 PENDING 행은 다음 정산에 반영하지 않고 그대로 남는다")
    void legacyCreatorRowIsNotApplied() {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        confirm(generate(LocalDateTime.now().withNano(0)));
        Long refundTaskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 27_200);
        SettlementClawback legacy = legacyCreatorRow(refundTaskId);

        assertThat(clawbackService.pendingFor(brand.marketId(), creator.getId()).rewardAmount()).isZero();
        Settlement next = nextSettlementWithCreams(2);

        assertThat(next.getRewardClawbackAmount()).isZero();
        assertThat(next.getRewardAfterClawback()).isEqualTo(next.getRewardAmount());
        assertThat(clawbackRepository.findById(legacy.getId())).get()
                .extracting(SettlementClawback::getStatus, SettlementClawback::getAppliedSettlementId)
                .containsExactly(ClawbackStatus.PENDING, null);
    }

    @Test
    @DisplayName("미회수 — (결정 전) 인플루언서 측 PENDING 은 인플루언서 탈퇴면 UNRECOVERABLE · 07a 차감 탭 · 배지")
    void unrecoverableWhenCreatorWithdraws() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement first = confirm(generate(LocalDateTime.now().withNano(0)));
        Long refundTaskId = operatorRefund(creamGroup, "RECALL", 27_200);
        legacyCreatorRow(refundTaskId);
        jdbc.update("UPDATE users SET status = 'WITHDRAWN' WHERE user_id = ?", creator.getUser().getId());

        assertThat(clawbackService.markUnrecoverable(LocalDateTime.now())).isEqualTo(1);
        assertThat(clawbackService.markUnrecoverable(LocalDateTime.now())).isZero();

        JsonNode tab = json(adminGet(SETTLEMENTS + "?tab=CLAWBACK").andExpect(status().isOk()));
        assertThat(tab.at("/pageInfo/totalResults").asLong()).isEqualTo(1);
        JsonNode row = tab.at("/content/0");
        assertThat(row.get("clawbackNumber").asText()).isEqualTo("CLW-0001");
        assertThat(row.get("originSettlementNumber").asText()).isEqualTo(first.getSettlementNumber());
        assertThat(row.get("reasonLabel").asText()).isEqualTo("위해성 리콜");
        assertThat(row.get("brandStatus").asText()).isEqualTo("PENDING");
        assertThat(row.get("creatorStatus").asText()).isEqualTo("UNRECOVERABLE");
        assertThat(row.get("unrecoverableReasonLabel").asText()).isEqualTo("인플루언서 탈퇴");
        // 68 AI-5 — 인플루언서에게는 청구하지 않아 「청구 전」 할 일 숫자에 세지 않는다
        assertThat(tab.at("/toolbar/unrecoverableCount").asLong()).isZero();
        assertThat(tab.at("/toolbar/unrecoverableAmount").asLong()).isZero();
        adminGet(SETTLEMENTS + "?tab=CLAWBACK&keyword=clw-0001").andExpect(jsonPath("$.pageInfo.totalResults").value(1));
        adminGet(SETTLEMENTS + "?tab=CLAWBACK&keyword=CLW-9999").andExpect(jsonPath("$.pageInfo.totalResults").value(0));
        adminGet(SETTLEMENTS + "/summary").andExpect(jsonPath("$.tabCounts.CLAWBACK").value(1));
        assertThat(settlementEvents(first.getId())).contains(SettlementEventType.CLAWBACK_UNRECOVERABLE);
    }

    @Test
    @DisplayName("정산 전 환불 · 다른 사유 환불은 차감을 만들지 않는다 — 생성이 배송 예외로 잡는다")
    void noClawbackBeforeSettlement() {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        Long refundTaskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 1_000);
        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(refundTaskId)).isEmpty();
        assertThat(clawbackService.register(refundTaskId, LocalDateTime.now())).isEmpty();
    }

    @Test
    @DisplayName("SettlementReader(8-5) — 공구의 정산 요약 · 지급 전 정산 · 회수 대기 차감이 있으면 「정산이 끝나지 않았다」")
    void settlementReader() {
        assertThat(settlementReader.findByGroupBuy(groupBuy.getId())).isEmpty();
        assertThat(settlementReader.hasUnsettledForCreator(creator.getId())).isFalse();

        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement s = generate(LocalDateTime.now().withNano(0));
        assertThat(settlementReader.findByGroupBuy(groupBuy.getId())).get()
                .satisfies(summary -> {
                    assertThat(summary.settlementId()).isEqualTo(s.getId());
                    assertThat(summary.rewardAmount()).isEqualTo(s.getRewardAmount());
                    assertThat(summary.status()).isEqualTo(showroomz.domain.settlement.type.SettlementStatus.REVIEWING);
                });
        assertThat(settlementReader.hasUnsettledForCreator(creator.getId())).isTrue();
        assertThat(settlementReader.hasUnsettledForMarket(brand.marketId())).isTrue();

        // 지급 완료로 옮겨도 회수 대기 차감이 남으면 아직 끝나지 않았다.
        jdbc.update("UPDATE settlement SET status = 'PAID' WHERE settlement_id = ?", s.getId());
        assertThat(settlementReader.hasUnsettledForCreator(creator.getId())).isFalse();
        operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 27_200);
        // 차감은 브랜드 측만 생긴다(12-03_1 G) — 인플루언서에게는 회수 대기가 없다.
        assertThat(settlementReader.hasUnsettledForCreator(creator.getId())).isFalse();
        assertThat(settlementReader.hasUnsettledForMarket(brand.marketId())).isTrue();
    }

    // ------------------------------------------------------------------ 45 보완 시나리오 2-3(06a · 06c 화면)

    @Test
    @DisplayName("[SG-01] 06a B5 편입 직후엔 차감 없음(집행 전) → 06c 집행 → 06a 차감 브랜드 1행(「차감 예정」) · 반영액 불변 · 06c 「정산 후 · 차감 CLW-」")
    void clawbackShownAfterExecutionNotEnqueue() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement first = generate(LocalDateTime.now().withNano(0));
        Long orderId = creamGroup.getOrder().getId();
        long settledBefore = json(adminGet(ADMIN_ORDERS + "/" + orderId)).at("/groups/0/settlement/settledAmount").asLong();

        adminPost(ADMIN_ORDERS + "/groups/" + creamGroup.getId() + "/refund-tasks",
                java.util.Map.of("reason", "POST_CONFIRM_DEFECT", "amount", 27_200, "detail", "구매확정 후 하자 확인"))
                .andExpect(status().isOk());
        Long taskId = jdbc.queryForObject("SELECT MAX(refund_task_id) FROM order_refund_task WHERE delivery_group_id = ?",
                Long.class, creamGroup.getId());
        adminGet(ADMIN_ORDERS + "/" + orderId).andExpect(jsonPath("$.groups[0].settlement.clawbacks").isEmpty());
        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(jsonPath("$.settlement.state").value("SETTLED"))
                .andExpect(jsonPath("$.settlement.clawback").doesNotExist())
                .andExpect(jsonPath("$.settlement.stateLabel").value("정산 " + first.getSettlementNumber() + " 생성 후"))
                // [46-5-1] M1 집행 재확인 — 차감 행은 아직 없지만 같은 식의 예정액을 미리 보인다.
                .andExpect(jsonPath("$.settlement.expectedClawback.brandAmount").value(CREAM_BRAND))
                .andExpect(jsonPath("$.settlement.expectedClawback.creatorAmount").value(0));

        adminPost(ADMIN_REFUNDS + "/" + taskId + "/execute", java.util.Map.of()).andExpect(jsonPath("$.outcome").value("DONE"));

        List<SettlementClawback> rows = clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId);
        assertThat(rows).extracting(SettlementClawback::getSide).containsExactly(ClawbackSide.BRAND);
        String number = rows.get(0).getClawbackNumber();
        JsonNode settlement = json(adminGet(ADMIN_ORDERS + "/" + orderId)).at("/groups/0/settlement");
        assertThat(settlement.get("settledAmount").asLong()).isEqualTo(settledBefore);
        assertThat(settlement.get("clawbacks")).hasSize(1).allSatisfy(c -> {
            assertThat(c.get("clawbackNumber").asText()).isEqualTo(number).startsWith("CLW-");
            assertThat(c.get("status").asText()).isEqualTo("PENDING");
            assertThat(c.get("statusLabel").asText()).isEqualTo("차감 예정");
        });
        assertThat(settlement.get("clawbacks")).extracting(c -> c.get("side").asText() + ":" + c.get("amount").asLong())
                .containsExactly("BRAND:" + CREAM_BRAND);
        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(jsonPath("$.settlement.stateLabel").value("정산 후 · 차감 " + number))
                .andExpect(jsonPath("$.settlement.clawback.clawbackNumber").value(number))
                .andExpect(jsonPath("$.settlement.clawback.status").value("PENDING"))
                .andExpect(jsonPath("$.settlement.clawback.statusLabel").value("차감 예정"))
                // [46-5-1] 집행 뒤 — 측별 금액은 예정액과 같고, 예정액은 더 내리지 않는다.
                .andExpect(jsonPath("$.settlement.clawback.brandAmount").value(CREAM_BRAND))
                .andExpect(jsonPath("$.settlement.clawback.creatorAmount").doesNotExist())
                .andExpect(jsonPath("$.settlement.expectedClawback").doesNotExist());
    }

    @Test
    @DisplayName("[SG-01 부분] 단가에 못 미치는 사유 환불(10,000) — 브랜드 측 1행 · PG 수수료만 뺀다")
    void partialRefundClawsBrandOnly() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        generate(LocalDateTime.now().withNano(0));

        Long taskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 10_000);

        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId))
                .extracting(SettlementClawback::getSide, SettlementClawback::getAmount)
                .containsExactly(tuple(ClawbackSide.BRAND, 9_648L));   // 원래 지급액 역산 — 결제 수수료 3.52% 352 를 뺀다(1021 기-13)
        adminGet(ADMIN_ORDERS + "/" + creamGroup.getOrder().getId())
                .andExpect(jsonPath("$.groups[0].settlement.clawbacks.length()").value(1))
                .andExpect(jsonPath("$.groups[0].settlement.clawbacks[0].side").value("BRAND"));
        // [46-5-1] 06c 측별 금액 — 인플루언서 측 행이 없으면 null.
        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(jsonPath("$.settlement.clawback.brandAmount").value(9_648))
                .andExpect(jsonPath("$.settlement.clawback.creatorAmount").doesNotExist());
    }

    @Test
    @DisplayName("[SG-02] 다음 정산에서 전액 회수 — 06a 차감 행 「차감 반영」 · 06c 대표도 APPLIED")
    void clawbackAppliedAndRepresentativeStatus() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        confirm(generate(LocalDateTime.now().withNano(0)));
        Long taskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 27_200);

        nextSettlementWithCreams(2);

        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId)).extracting(SettlementClawback::getStatus)
                .containsOnly(ClawbackStatus.APPLIED);
        JsonNode clawbacks = json(adminGet(ADMIN_ORDERS + "/" + creamGroup.getOrder().getId())).at("/groups/0/settlement/clawbacks");
        assertThat(clawbacks).hasSize(1).allSatisfy(c -> {
            assertThat(c.get("status").asText()).isEqualTo("APPLIED");
            assertThat(c.get("statusLabel").asText()).isEqualTo("차감 반영");
        });
        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(jsonPath("$.settlement.clawback.status").value("APPLIED"))
                .andExpect(jsonPath("$.settlement.clawback.statusLabel").value("차감 반영"));
    }

    @Test
    @DisplayName("[SG-02] (결정 전) 측별 2행 중 인플루언서 측만 미회수 — 06c 대표는 미회수 · 06a 는 측별 그대로(브랜드 차감 예정 · 인플루언서 미회수)")
    void representativeIsLeastFinished() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        confirm(generate(LocalDateTime.now().withNano(0)));
        Long taskId = operatorRefund(creamGroup, "RECALL", 27_200);
        legacyCreatorRow(taskId);
        jdbc.update("UPDATE users SET status = 'WITHDRAWN' WHERE user_id = ?", creator.getUser().getId());
        assertThat(clawbackService.markUnrecoverable(LocalDateTime.now())).isEqualTo(1);

        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(jsonPath("$.settlement.clawback.status").value("UNRECOVERABLE"))
                .andExpect(jsonPath("$.settlement.clawback.statusLabel").value("청구 전"));
        JsonNode clawbacks = json(adminGet(ADMIN_ORDERS + "/" + creamGroup.getOrder().getId())).at("/groups/0/settlement/clawbacks");
        assertThat(clawbacks).extracting(c -> c.get("side").asText() + ":" + c.get("status").asText())
                .containsExactly("BRAND:PENDING", "CREATOR:UNRECOVERABLE");
    }

    @Test
    @DisplayName("[SG-03] 06c 수동 완료 기록도 집행 완료 — PG 집행과 같은 차감 행이 생긴다(9절 #15 · 훅이 수동 기록 경로에도 걸린다)")
    void manualCompleteCreatesSameClawback() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        confirm(generate(LocalDateTime.now().withNano(0)));
        adminPost(ADMIN_ORDERS + "/groups/" + creamGroup.getId() + "/refund-tasks",
                java.util.Map.of("reason", "POST_CONFIRM_DEFECT", "amount", 27_200, "detail", "구매확정 후 하자 확인"))
                .andExpect(status().isOk());
        Long taskId = jdbc.queryForObject("SELECT MAX(refund_task_id) FROM order_refund_task WHERE delivery_group_id = ?",
                Long.class, creamGroup.getId());
        int pgCalls = fake.partialCancelCalls().size();

        adminPost(ADMIN_REFUNDS + "/" + taskId + "/manual-complete",
                java.util.Map.of("pgCancellationId", "console-sg03", "note", "포트원 콘솔에서 부분 취소"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DONE"));

        assertThat(fake.partialCancelCalls()).hasSize(pgCalls);
        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId))
                .extracting(SettlementClawback::getSide, SettlementClawback::getAmount, SettlementClawback::getStatus)
                .containsExactly(tuple(ClawbackSide.BRAND, CREAM_BRAND, ClawbackStatus.PENDING));
        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(jsonPath("$.settlement.clawback.status").value("PENDING"));
    }

    // ------------------------------------------------------------------ 측별 독립 · 등록 트랜잭션(CB-01 · CB-05)

    @Test
    @DisplayName("CB-01 같은 브랜드 · 다른 인플루언서의 다음 정산 — 브랜드 측 APPLIED · 리워드는 어느 인플루언서도 차감 없음")
    void brandSideAppliedToOtherCreatorsSettlement() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        confirm(generate(LocalDateTime.now().withNano(0)));
        Long taskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 27_200);

        Creator other = createCreator("다른_쇼룸", "other-creator");
        openNextGroupBuy(other);
        confirmedGroup(creamVariant, 2);
        endGroupBuy();
        Settlement next = generate(LocalDateTime.now().withNano(0));

        assertThat(next.getCreatorId()).isEqualTo(other.getId());
        assertThat(next.getBrandClawbackAmount()).isEqualTo(CREAM_BRAND);
        assertThat(next.getBrandPayoutAmount()).isEqualTo(next.getBrandPayoutBeforeClawback() - CREAM_BRAND);
        assertThat(next.getRewardClawbackAmount()).isZero();
        assertThat(next.getRewardAfterClawback()).isEqualTo(next.getRewardAmount());
        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId))
                .extracting(SettlementClawback::getSide, SettlementClawback::getStatus, SettlementClawback::getAppliedSettlementId)
                .containsExactly(tuple(ClawbackSide.BRAND, ClawbackStatus.APPLIED, next.getId()));
        // 검산 — 회수한 브랜드 측 금액은 플랫폼 몫으로 간다(환불은 플랫폼이 먼저 집행했다).
        assertThat(next.getBrandPayoutAmount() + next.getCreatorPayoutAmount() + next.getWithholdingAmount()
                + next.getPlatformShareAmount() + next.getPgFeeAmount())
                .isEqualTo(next.getConfirmedSalesAmount() + next.getConsumerDeliveryFeeAmount());
        // 스튜디오(다른 인플루언서)에는 차감 블록이 없다.
        String otherToken = bearerToken(other.getUser().getUsername(), showroomz.api.app.auth.entity.RoleType.CREATOR,
                other.getUser().getId());
        JsonNode studio = json(mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/v1/creator/settlements/" + next.getId())
                .header(org.springframework.http.HttpHeaders.AUTHORIZATION, otherToken)).andExpect(status().isOk()));
        // 개편정리 2026-12-09 2-4 — 스튜디오는 차감 블록 · 차감 후 리워드를 내리지 않는다(G-1 · 리워드 그대로).
        assertThat(studio.at("/clawbacks").isMissingNode()).isTrue();
        assertThat(studio.at("/breakdown/rewardAfterClawback").isMissingNode()).isTrue();
        assertThat(studio.at("/breakdown/rewardAmount").asLong()).isEqualTo(next.getRewardAmount());
        assertThat(clawbackService.pendingFor(brand.marketId(), creator.getId()).rewardAmount()).isZero();
    }

    @Test
    @DisplayName("CB-05 차감 등록 실패(번호 발급 불가) — 06c 집행은 DONE 으로 끝나고 되돌아가지 않는다 · 차감 행 · 이력 없음 · 고친 뒤 같은 큐 행으로 다시 부르면 한 번만 생긴다")
    void clawbackFailureDoesNotRollBackRefund() throws Exception {
        OrderDeliveryGroup creamGroup = confirmedGroup(creamVariant, 1);
        endGroupBuy();
        Settlement first = confirm(generate(LocalDateTime.now().withNano(0)));
        int pgCalls = fake.partialCancelCalls().size();

        Long taskId;
        // 차감번호 발급(clawback_number_sequence)을 끊는다 — 커밋 뒤 별도 트랜잭션의 등록만 실패한다.
        jdbc.execute("ALTER TABLE clawback_number_sequence RENAME TO clawback_number_sequence_off");
        try {
            taskId = operatorRefund(creamGroup, "POST_CONFIRM_DEFECT", 27_200);
        } finally {
            jdbc.execute("ALTER TABLE clawback_number_sequence_off RENAME TO clawback_number_sequence");
        }

        assertThat(jdbc.queryForObject("SELECT status FROM order_refund_task WHERE refund_task_id = ?", String.class,
                taskId)).isEqualTo("DONE");
        assertThat(fake.partialCancelCalls()).hasSize(pgCalls + 1);
        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId)).isEmpty();
        assertThat(settlementEvents(first.getId())).doesNotContain(SettlementEventType.CLAWBACK_REGISTERED);
        adminGet(ADMIN_REFUNDS + "/" + taskId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.settlement.clawback").doesNotExist());

        // 운영 확인 뒤 같은 큐 행으로 다시 등록 — 1행이 생기고 두 번째 호출은 아무것도 만들지 않는다.
        assertThat(clawbackService.register(taskId, LocalDateTime.now())).hasSize(1);
        assertThat(clawbackService.register(taskId, LocalDateTime.now())).isEmpty();
        assertThat(clawbackRepository.findByRefundTaskIdOrderByIdAsc(taskId))
                .extracting(SettlementClawback::getSide, SettlementClawback::getAmount, SettlementClawback::getClawbackNumber)
                .containsExactly(tuple(ClawbackSide.BRAND, CREAM_BRAND, "CLW-0001"));
        assertThat(settlementEvents(first.getId())).filteredOn(SettlementEventType.CLAWBACK_REGISTERED::equals).hasSize(1);
    }

    // ------------------------------------------------------------------ 보조

    /** 같은 브랜드 · 같은 인플루언서의 다음 공구 — 크림 N개 구매확정 → 종료 → 정산 생성(리워드 · 브랜드 지급이 차감보다 크다). */
    private Settlement nextSettlementWithCreams(int quantity) {
        groupBuy = seedIn(GroupBuyStatus.IN_PROGRESS);
        for (Product product : List.of(cream, serum)) {
            jdbc.update("UPDATE product SET group_buy_status = 'IN_PROGRESS' WHERE product_id = ?", product.getProductId());
        }
        creamVariant = ContractOptions.variantsOf(productVariantRepository, cream).get(0);
        serumVariant = ContractOptions.variantsOf(productVariantRepository, serum).get(0);
        setStock(creamVariant, 10);
        confirmedGroup(creamVariant, quantity);
        endGroupBuy();
        return generate(LocalDateTime.now().withNano(0));
    }

    /** 12-03_1 G 결정 전에 만들어진 인플루언서 측 행 — 지금 코드는 만들지 않으므로 같은 차감 번호로 직접 넣는다. */
    private SettlementClawback legacyCreatorRow(Long refundTaskId) {
        SettlementClawback brandRow = clawbackRepository.findByRefundTaskIdOrderByIdAsc(refundTaskId).get(0);
        return clawbackRepository.save(SettlementClawback.builder()
                .clawbackNumber(brandRow.getClawbackNumber()).seq(1).side(ClawbackSide.CREATOR)
                .originSettlementId(brandRow.getOriginSettlementId()).orderId(brandRow.getOrderId())
                .deliveryGroupId(brandRow.getDeliveryGroupId()).orderProductId(brandRow.getOrderProductId())
                .refundTaskId(refundTaskId).reason(brandRow.getReason()).refundAmount(brandRow.getRefundAmount())
                .amount(CREAM_REWARD).marketId(brandRow.getMarketId()).creatorId(brandRow.getCreatorId())
                .createdAt(brandRow.getCreatedAt())
                .build());
    }
}
