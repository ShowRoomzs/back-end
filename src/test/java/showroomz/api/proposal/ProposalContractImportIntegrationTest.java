package showroomz.api.proposal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.product.type.ProductDisplayStatus;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 계약 「제안서에서 가져오기」(61 설계서 P5 · 9절). */
class ProposalContractImportIntegrationTest extends ProposalTestSupport {

    private static final String CONTRACTS = "/v1/seller/contracts";

    @Autowired private ContractRepository contractRepository;
    @Autowired private showroomz.api.seller.contract.service.ContractProposalImporter importer;

    @Test
    @DisplayName("수락한 건 — form-sources 목록 · 미리보기 값(기간 10:00 ~ 23:59 KST · 옵션 전량 · 고정 지급비) · 대화방 길 초안 생성 · 근거 저장")
    void importAccepted() throws Exception {
        connect(creator);
        LocalDate start = KstDates.today().plusDays(30);
        long sendId = acceptedSend(datesForm("겨울 보습 라인 공구 제안", start, start.plusDays(6)), "imp-1");

        getAs(CONTRACTS + "/form-sources", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedProposals[0].proposalSendId").value(sendId))
                .andExpect(jsonPath("$.acceptedProposals[0].title").value("겨울 보습 라인 공구 제안"))
                .andExpect(jsonPath("$.acceptedProposals[0].showroomName").value("뷰티 소연"));

        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + sendId, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.creatorId").value(creator.getId()))
                .andExpect(jsonPath("$.periodClearedReason").doesNotExist())
                .andExpect(jsonPath("$.values.title").value("겨울 보습 라인 공구 제안"))
                .andExpect(jsonPath("$.values.fixedFeeAmount").value(0))
                .andExpect(jsonPath("$.values.contentReelsCount").value(1))
                .andExpect(jsonPath("$.values.contentDueDate").value(start.plusDays(6).toString()))
                .andExpect(jsonPath("$.values.items.length()").value(2))
                .andExpect(jsonPath("$.values.items[0].groupBuyPrice").value(22400))
                .andExpect(jsonPath("$.values.items[0].options.length()").value(1))
                .andExpect(jsonPath("$.values.proposalSendId").value(sendId))
                .andExpect(jsonPath("$.violations.length()").value(0));

        long contractId = longAt(postJson(CONTRACTS, brandToken, Map.of("proposalSendId", sendId)).andExpect(status().isCreated()),
                "contractId");
        inTransaction(() -> {
            Contract c = contractRepository.findById(contractId).orElseThrow();
            assertThat(c.getSourceProposalSendId()).isEqualTo(sendId);
            assertThat(c.getTitle()).isEqualTo("겨울 보습 라인 공구 제안");
            assertThat(c.getCreator().getId()).isEqualTo(creator.getId());
            assertThat(c.isCounterpartyFixed()).isTrue();
            assertThat(c.getGroupBuyStartAt()).isEqualTo(KstDates.at(start, java.time.LocalTime.of(10, 0)));
            assertThat(c.getItems()).hasSize(2);
            return null;
        });

        // 다른 상대를 함께 보내면 막는다
        Creator other = creator("다른 쇼룸", "other_showroom");
        connect(other);
        postJson(CONTRACTS, brandToken, Map.of("proposalSendId", sendId, "creatorId", other.getId()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CONTRACT_COUNTERPARTY_FIXED"));
    }

    @Test
    @DisplayName("일수만 · 리드타임 안 → 기간 비움 · 진열 내린 상품은 위반 · 수락 전 · 남의 건 409")
    void clearedPeriodAndViolations() throws Exception {
        connect(creator);
        long daysSend = acceptedSend(form("일수 공구"), "imp-2");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + daysSend, brandToken)
                .andExpect(jsonPath("$.periodClearedReason").value("DAYS_ONLY"))
                .andExpect(jsonPath("$.values.groupBuyStartAt").doesNotExist())
                .andExpect(jsonPath("$.values.contentDueDate").doesNotExist());

        LocalDate start = KstDates.today().plusDays(25);
        long datesSend = acceptedSend(datesForm("곧 시작 공구", start, start.plusDays(6)), "imp-3");
        var preview = getAs(CONTRACTS + "/proposal-import?proposalSendId=" + datesSend, brandToken);
        preview.andExpect(jsonPath("$.periodClearedReason").doesNotExist());
        // 20일 뒤에 가져오면 시작일까지 5일 — 리드타임(7일) 안이라 기간을 비운다
        String cleared = inTransaction(() -> importer.toValues(importer.require(brand.market(), datesSend),
                LocalDateTime.now().plusDays(20)).periodClearedReason());
        assertThat(cleared).isEqualTo("LEAD_TIME");

        long pendingSend = longAt(postJson(PROPOSALS + "/" + createProposal("기다리는 공구") + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "imp-4")).andExpect(status().isCreated()), "sendId");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + pendingSend, brandToken)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_IMPORT_NOT_ALLOWED"));

        transactionTemplate.executeWithoutResult(s -> productRepository.findById(cream.getProductId()).orElseThrow()
                .setDisplayStatus(ProductDisplayStatus.HIDDEN));
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + datesSend, brandToken)
                .andExpect(jsonPath("$.violations.length()").value(org.hamcrest.Matchers.greaterThan(0)));

        var otherBrand = fixture.createBrand("other-brand@showroomz.test", "다른브랜드");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + daysSend, sellerToken(otherBrand.seller()))
                .andExpect(status().isConflict());
    }

    // ── 도우미 ──

    private long acceptedSend(Map<String, Object> form, String clientMessageId) throws Exception {
        long proposalId = longAt(postJson(PROPOSALS, brandToken, form).andExpect(status().isCreated()), "proposalId");
        long sendId = longAt(postJson(PROPOSALS + "/" + proposalId + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", clientMessageId)).andExpect(status().isCreated()), "sendId");
        postJson("/v1/creator/proposal-sends/" + sendId + "/accept", creatorToken, Map.of()).andExpect(status().isOk());
        return sendId;
    }

    private Map<String, Object> datesForm(String title, LocalDate start, LocalDate end) {
        Map<String, Object> f = form(title);
        f.put("periodType", "DATES");
        f.put("periodStartDate", start.toString());
        f.put("periodEndDate", end.toString());
        f.remove("periodDays");
        return f;
    }

}
