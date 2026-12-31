package showroomz.api.delivery1230;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.proposal.ProposalLinkTestSupport;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1230 · 2단계 — 제안서 값과 이름(AK-66 · 68 · 70 · 74 · 75 · 77 · 79 · 81 · 91). */
class Delivery1230Stage2IntegrationTest extends ProposalLinkTestSupport {

    private static final String MEMO = "브랜드만 보는 메모";

    @Test
    @DisplayName("브랜드가 적은 제목은 인플루언서 쪽 응답 · 카드 · 알림 · 홈 어디에도 없다")
    void titleNeverLeavesTheBrand() throws Exception {
        long proposalId = createProposal(MEMO);
        long requestId = longAt(postJson("/v1/seller/connection-requests", brandToken,
                Map.of("creatorId", creator.getId(), "proposalId", proposalId)).andExpect(status().isCreated()), "requestId");
        long sendId = sendRepository.findAll().get(0).getId();
        String code = copyCode(proposalId);

        hidden(open(code, null));
        hidden(getAs("/v1/creator/connection-requests", creatorToken));
        hidden(getAs("/v1/creator/connection-requests/" + requestId, creatorToken));
        hidden(getAs("/v1/creator/home", creatorToken));
        long threadId = longAt(postJson("/v1/creator/connection-requests/" + requestId + "/accept", creatorToken,
                Map.of("acceptProposal", false)).andExpect(status().isOk()), "threadId");
        hidden(getAs("/v1/creator/threads/" + threadId + "/messages", creatorToken));
        hidden(getAs("/v1/creator/threads/" + threadId + "/proposals", creatorToken));
        hidden(getAs("/v1/creator/connections/threads", creatorToken));
        hidden(getAs("/v1/creator/proposal-sends/" + sendId, creatorToken));
        hidden(getAs("/v1/creator/home", creatorToken));
        postJson("/v1/creator/proposal-sends/" + sendId + "/accept", creatorToken, Map.of()).andExpect(status().isOk());
        hidden(getAs("/v1/creator/threads/" + threadId + "/messages", creatorToken));
        assertThat(notificationRepository.findAll()).allSatisfy(n -> assertThat(n.getTitle() + n.getBody()).doesNotContain(MEMO));

        // 브랜드의 목록 · 상세에는 그대로 있다
        getAs(PROPOSALS, brandToken).andExpect(jsonPath("$.items[0].title").value(MEMO));
    }

    @Test
    @DisplayName("공구 전용 링크로 판매하면 샘플 「계약 후」를 고를 수 없다 · 유료 샘플은 1원 이상 · 샘플이 없으면 구성과 비용을 저장하지 않는다")
    void sampleRules() throws Exception {
        Map<String, Object> f = externalLinkForm("자사몰 공구");
        f.put("sampleType", "AFTER_CONFIRM");
        postJson(PROPOSALS, brandToken, f).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("sampleType"));
        f.put("sampleType", "ADVANCE");
        f.put("sampleFeeType", "PAID");
        f.put("sampleFee", 0);
        postJson(PROPOSALS, brandToken, f).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("sampleFee"));
        f.put("sampleFee", 30000);
        long id = createProposal(f);
        getAs(PROPOSALS + "/" + id, brandToken).andExpect(jsonPath("$.form.saleMethod").value("EXTERNAL_LINK"))
                .andExpect(jsonPath("$.form.sampleFeeType").value("PAID")).andExpect(jsonPath("$.form.sampleFee").value(30000));

        f.put("sampleType", "NONE");
        f.put("sampleComposition", "본품 1개");
        long none = createProposal(f);
        getAs(PROPOSALS + "/" + none, brandToken).andExpect(jsonPath("$.form.sampleFee").doesNotExist())
                .andExpect(jsonPath("$.form.sampleComposition").doesNotExist());
    }

    private static void hidden(ResultActions actions) throws Exception {
        String body = actions.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(MEMO);
    }
}
