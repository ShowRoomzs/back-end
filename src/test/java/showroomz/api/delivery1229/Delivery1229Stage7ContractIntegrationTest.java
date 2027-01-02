package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.admin.contract.AdminContractTestSupport;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractTerminationRequest;
import showroomz.domain.contract.repository.ContractTerminationRequestRepository;
import showroomz.domain.contract.type.ContractActorType;
import showroomz.domain.contract.type.ContractDocumentType;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.type.SuspensionReasonCode;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.support.BrandFixture;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 7단계 — 계약 첫 화면(AG-23) · 계약서 글(AG-25). */
@DisplayName("[통합] 68 7단계 — 계약 첫 화면 · 계약서 HTML")
class Delivery1229Stage7ContractIntegrationTest extends AdminContractTestSupport {

    @Autowired ContractTerminationRequestRepository terminationRequests;

    @Test
    @DisplayName("AG-23 — 네 묶음은 겹치지 않고 처리할 일은 기한 순 · 메뉴 숫자와 같다 · 줄마다 서명 · 문서 · 확인할 것")
    void boardGroups() throws Exception {
        String firstKey = cream.getNoticeType().displayFields().get(0).key();
        jdbc.update("UPDATE product SET product_notice = ?, notice_type_overridden = TRUE WHERE product_id = ?",
                objectMapper.writeValueAsString(Map.of(firstKey, "상품 상세 참조")), cream.getProductId());

        Contract review = seed(ContractStatus.REVIEW_PENDING, s -> s.title("검토 공구"));
        Contract signature = seed(ContractStatus.SIGNING, s -> s.title("서명 확인 공구").deadlineAt(now.plusHours(5))
                .brandSignedAt(now.minusHours(2)));
        Contract conclusion = seed(ContractStatus.CONCLUSION_PENDING, s -> s.title("공구 생성 공구").startAt(now.plusDays(40)));
        attach(conclusion, ContractDocumentType.SIGNED_PDF);
        Contract termination = seed(ContractStatus.CONCLUSION_PENDING, s -> s.title("해지 요청 공구").startAt(now.plusHours(2)));
        requestTermination(termination);

        Contract signing = seed(ContractStatus.SIGNING, s -> s.title("서명 중 공구"));
        Contract rejected = seed(ContractStatus.REVIEW_REJECTED, s -> s.title("고치는 공구"));
        seed(ContractStatus.REVIEW_REJECTED, s -> s.title("묵은 반려 공구").startAt(now.minusDays(1)));
        Creator suspendedCreator = createCreator("정지된 쇼룸", "suspended");
        BrandFixture.Brand bella = fixture.createBrand("bella7@showroomz.test", "벨라코스");
        Contract paused = seed(ContractStatus.SIGNING, s -> s.title("멈춘 공구").owner(bella).deadlineAt(now.plusHours(3)));
        jdbc.update("UPDATE market SET status = 'SUSPENDED' WHERE market_id = ?", bella.marketId());
        jdbc.update("UPDATE contract SET sanction_hold_since = ?, sanction_hold_party = 'BRAND' WHERE contract_id = ?",
                now.minusDays(1), paused.getId());
        // 정지된 뒤에 들어온 검토 요청 — 보류 표시가 없어도 당사자의 지금 상태로 가른다
        Contract pausedReview = seed(ContractStatus.REVIEW_PENDING, s -> s.title("멈춘 검토 공구").counterparty(suspendedCreator));
        jdbc.update("UPDATE creator SET status = 'SUSPENDED' WHERE creator_id = ?", suspendedCreator.getId());

        Contract concluded = seed(ContractStatus.CONCLUDED, s -> s.title("성립 공구"));
        Contract declined = seed(ContractStatus.DECLINED, s -> s.title("거절 공구"));

        JsonNode board = json(board());
        assertThat(board.get("group").asText()).isEqualTo("TODO");
        assertThat(board.at("/counts/todo").asLong()).isEqualTo(4);
        assertThat(board.at("/counts/waiting").asLong()).isEqualTo(4);
        assertThat(board.at("/counts/concluded").asLong()).isEqualTo(1);
        assertThat(board.at("/counts/closed").asLong()).isEqualTo(1);
        assertThat(ids(board)).containsExactly(termination.getId(), signature.getId(), review.getId(), conclusion.getId());
        JsonNode rows = board.at("/rows/content");
        assertThat(rows.findValuesAsText("kindLabel")).containsExactly("해지 요청", "서명 확인", "검토", "공구 생성");
        assertThat(rows.get(0).get("dueAt").asText()).as("공구 시작이 더 빠르면 시작 시각").startsWith(now.plusHours(2).toString());
        assertThat(rows.get(1).get("signedCount").asInt()).isEqualTo(1);
        assertThat(rows.get(2).get("checkCount").asInt()).as("W2 1 + 직접 고른 고시 1 + 참조 칸 1").isEqualTo(3);
        assertThat(rows.get(3).get("documentCount").asInt()).isEqualTo(1);
        summary().andExpect(jsonPath("$.actionRequiredCount").value(4))
                .andExpect(jsonPath("$.queues.REVIEW").value(1))
                .andExpect(jsonPath("$.queues.CONCLUSION").value(1))
                .andExpect(jsonPath("$.queues.TERMINATION").value(1));

        JsonNode waiting = json(board("group", "WAITING"));
        assertThat(ids(waiting)).containsExactly(signing.getId(), rejected.getId(), paused.getId(), pausedReview.getId());
        assertThat(waiting.at("/rows/content").findValuesAsText("waitingFor"))
                .containsExactly("서명 0 / 2", "브랜드가 고치는 중", "벨라코스 이용 정지 해제", "정지된 쇼룸 이용 정지 해제");
        assertThat(waiting.at("/rows/content/2/suspendedParty").asText()).isEqualTo("BRAND");
        assertThat(waiting.at("/rows/content/2/dueAt").isNull()).isTrue();

        assertThat(ids(json(board("group", "CONCLUDED")))).containsExactly(concluded.getId());
        JsonNode closed = json(board("group", "CLOSED", "sort", "START_AT_ASC"));
        assertThat(ids(closed)).containsExactly(declined.getId());
        assertThat(closed.at("/rows/content/0/closeReasonLabel").asText()).isEqualTo("거절");
    }

    @Test
    @DisplayName("AG-23 ③ ⑥ — 공구 시작이 지난 반려는 검색할 때만 · 숫자 4개는 검색어 반영 · 결과가 있는 묶음을 연다 · size 100")
    void boardSearch() throws Exception {
        Contract stale = seed(ContractStatus.REVIEW_REJECTED, s -> s.title("세라마이드 토너 공구").startAt(now.minusDays(1)));
        seed(ContractStatus.REVIEW_PENDING, s -> s.title("다른 공구"));
        board().andExpect(jsonPath("$.counts.todo").value(1)).andExpect(jsonPath("$.counts.waiting").value(0));

        board("keyword", "세라마이드", "size", "100").andExpect(status().isOk())
                .andExpect(jsonPath("$.group").value("WAITING"))
                .andExpect(jsonPath("$.counts.todo").value(0))
                .andExpect(jsonPath("$.counts.waiting").value(1))
                .andExpect(jsonPath("$.rows.content[0].contractId").value(stale.getId()))
                .andExpect(jsonPath("$.rows.content[0].kindLabel").value("검토 반려"))
                .andExpect(jsonPath("$.rows.content[0].waitingFor").value("공구 시작일 지남"));
        assertThat(reload(stale).getStatus()).isEqualTo(ContractStatus.REVIEW_REJECTED);
        board("keyword", "글로우랩").andExpect(jsonPath("$.counts.todo").value(1)).andExpect(jsonPath("$.counts.waiting").value(1));
        board("size", "30").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("AG-25 — 검토 대기는 지금 계약으로, 승인 뒤에는 PDF와 함께 저장한 글 그대로 · 값마다 data-k · 저장분이 없으면 null · 열람 기록")
    void documentHtml() throws Exception {
        Contract contract = seed(ContractStatus.REVIEW_PENDING, s -> s.items(2));
        Document live = Jsoup.parse(json(documentHtml(contract)).get("html").asText());
        assertThat(live.select("[data-k=계약번호]").first().text()).isEqualTo(contract.getContractNumber());
        assertThat(live.select("[data-k=공구명]").first().text()).isEqualTo(contract.getTitle());
        assertThat(live.select("[data-k=개당리워드0_0]").text()).matches("[\\d,]+");
        assertThat(live.text()).doesNotContain("리워드율");
        assertThat(live.select("[data-k=최소물량1_0]").text()).isEqualTo("300");
        assertThat(live.html()).doesNotContain("\uE000", "\uE001", "\uE002");

        mockMvc.perform(get(BASE + "/" + contract.getId() + "/document-draft").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());
        jdbc.update("UPDATE contract SET status = 'SIGNING', title = '나중에 바뀐 이름' WHERE contract_id = ?", contract.getId());
        JsonNode saved = json(documentHtml(contract));
        assertThat(Jsoup.parse(saved.get("html").asText()).text()).isEqualTo(live.text());
        assertThat(saved.get("templateVersion").asText()).isEqualTo("v1.9");

        Contract old = seed(ContractStatus.CONCLUDED);
        assertThat(json(documentHtml(old)).get("html").isNull()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_privacy_access_log WHERE target_type = 'CONTRACT' AND target_ids = ?",
                Integer.class, String.valueOf(contract.getId()))).isEqualTo(3);
    }

    // ------------------------------------------------------------------

    private void requestTermination(Contract contract) {
        transactionTemplate.executeWithoutResult(tx -> terminationRequests.save(ContractTerminationRequest.of(
                contracts.findById(contract.getId()).orElseThrow(), ContractActorType.SELLER, brand.marketId(),
                SuspensionReasonCode.QUALITY_ISSUE, null, null, now.minusHours(1))));
    }

    private ResultActions documentHtml(Contract contract) throws Exception {
        return mockMvc.perform(get(BASE + "/" + contract.getId() + "/document-html").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());
    }

    private ResultActions board(String... params) throws Exception {
        var request = get(BASE + "/board").header(HttpHeaders.AUTHORIZATION, adminToken);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static List<Long> ids(JsonNode board) {
        List<Long> ids = new ArrayList<>();
        board.at("/rows/content").forEach(row -> ids.add(row.get("contractId").asLong()));
        return ids;
    }
}
