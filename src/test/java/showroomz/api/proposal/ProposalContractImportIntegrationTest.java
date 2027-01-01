package showroomz.api.proposal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.product.type.ProductDisplayStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 계약 「제안서에서 가져오기」(61 설계서 P5 · 9절). */
class ProposalContractImportIntegrationTest extends ProposalTestSupport {

    private static final String CONTRACTS = "/v1/seller/contracts";

    @Autowired private ContractRepository contractRepository;

    @Test
    @DisplayName("수락한 건 — form-sources 목록 · 미리보기 값(공구명은 상품으로 · 기간은 글만 · 콘텐츠 비움 · 옵션 전량) · 대화방 길 초안 생성 · 근거 저장")
    void importAccepted() throws Exception {
        connect(creator);
        long sendId = acceptedSend(form("겨울 보습 라인 공구 제안"), "imp-1");

        getAs(CONTRACTS + "/form-sources", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedProposals[0].proposalSendId").value(sendId))
                .andExpect(jsonPath("$.acceptedProposals[0].title").value("겨울 보습 라인 공구 제안"))
                .andExpect(jsonPath("$.acceptedProposals[0].showroomName").value("뷰티 소연"));

        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + sendId, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.creatorId").value(creator.getId()))
                .andExpect(jsonPath("$.proposalPeriodText").value("1월 셋째 주부터 7일"))
                .andExpect(jsonPath("$.values.title").value("수분 크림 60ml 외 1종 공구"))
                .andExpect(jsonPath("$.values.groupBuyStartAt").doesNotExist())
                .andExpect(jsonPath("$.values.fixedFeeAmount").value(0))
                .andExpect(jsonPath("$.values.contentReelsCount").doesNotExist())
                .andExpect(jsonPath("$.values.contentDueDate").doesNotExist())
                .andExpect(jsonPath("$.values.postRetentionDays").value(30))
                .andExpect(jsonPath("$.values.sampleProvided").value(false))
                .andExpect(jsonPath("$.values.items.length()").value(2))
                .andExpect(jsonPath("$.values.items[0].groupBuyPrice").value(22400))
                .andExpect(jsonPath("$.values.items[0].options.length()").value(1))
                // 계약이 1개당 금액을 받기 전까지(71 계획 1단계) 새 제안의 리워드는 비워 가져온다
                .andExpect(jsonPath("$.values.items[0].rewardRate").doesNotExist())
                .andExpect(jsonPath("$.values.proposalSendId").value(sendId))
                .andExpect(jsonPath("$.violations.length()").value(0));

        long contractId = longAt(postJson(CONTRACTS, brandToken, Map.of("proposalSendId", sendId)).andExpect(status().isCreated()),
                "contractId");
        inTransaction(() -> {
            Contract c = contractRepository.findById(contractId).orElseThrow();
            assertThat(c.getSourceProposalSendId()).isEqualTo(sendId);
            assertThat(c.getTitle()).isEqualTo("수분 크림 60ml 외 1종 공구");
            assertThat(c.getCreator().getId()).isEqualTo(creator.getId());
            assertThat(c.isCounterpartyFixed()).isTrue();
            assertThat(c.getGroupBuyStartAt()).isNull();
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
    @DisplayName("샘플 비용을 가져온다 · 진열 내린 상품은 위반 · 수락 전 · 남의 건 409 · 공구 전용 링크로 판매하는 제안은 409")
    void sampleFeeAndNotAllowed() throws Exception {
        connect(creator);
        Map<String, Object> paid = form("유료 샘플 공구");
        paid.put("sampleType", "ADVANCE");
        paid.put("sampleComposition", "수분 크림 본품 1개");
        paid.put("sampleFeeType", "PAID");
        paid.put("sampleFee", 30000);
        long paidSend = acceptedSend(paid, "imp-2");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + paidSend, brandToken)
                .andExpect(jsonPath("$.values.sampleProvided").value(true))
                .andExpect(jsonPath("$.values.sampleComposition").value("수분 크림 본품 1개"))
                .andExpect(jsonPath("$.values.sampleFeeType").value("PAID"))
                .andExpect(jsonPath("$.values.sampleFee").value(30000));

        long externalSend = acceptedSend(externalLinkForm("자사몰 공구"), "imp-3");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + externalSend, brandToken)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_CONTRACT_NOT_ALLOWED"));
        postJson(CONTRACTS, brandToken, Map.of("proposalSendId", externalSend)).andExpect(status().isConflict());
        getAs(CONTRACTS + "/form-sources", brandToken).andExpect(jsonPath("$.acceptedProposals.length()").value(1))
                .andExpect(jsonPath("$.acceptedProposals[0].proposalSendId").value(paidSend));
        getAs("/v1/seller/proposal-sends/" + externalSend, brandToken)
                .andExpect(jsonPath("$.actions.canCreateContract").value(false));

        long pendingSend = longAt(postJson(PROPOSALS + "/" + createProposal("기다리는 공구") + "/thread-sends", brandToken,
                Map.of("creatorId", creator.getId(), "clientMessageId", "imp-4")).andExpect(status().isCreated()), "sendId");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + pendingSend, brandToken)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_IMPORT_NOT_ALLOWED"));

        transactionTemplate.executeWithoutResult(s -> productRepository.findById(cream.getProductId()).orElseThrow()
                .setDisplayStatus(ProductDisplayStatus.HIDDEN));
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + paidSend, brandToken)
                .andExpect(jsonPath("$.violations.length()").value(org.hamcrest.Matchers.greaterThan(0)));

        var otherBrand = fixture.createBrand("other-brand@showroomz.test", "다른브랜드");
        getAs(CONTRACTS + "/proposal-import?proposalSendId=" + paidSend, sellerToken(otherBrand.seller()))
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

}
