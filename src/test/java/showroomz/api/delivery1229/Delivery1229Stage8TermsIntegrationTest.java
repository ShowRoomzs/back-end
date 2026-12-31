package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.terms.entity.TermsDocument;
import showroomz.domain.terms.repository.TermsDocumentRepository;
import showroomz.domain.terms.service.TermsEffectuationService;
import showroomz.domain.terms.type.TermsDocumentKey;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 8단계 — 약관 고정 문서(AJ-41) · 바뀐 곳(AJ-42) · 지난 처리방침(AJ-43) · 대상별 개정 알림(AJ-7 · AK-9). */
@DisplayName("[통합] 68 8단계 — 약관 · 정책")
class Delivery1229Stage8TermsIntegrationTest extends SettlementTestSupport {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final String ADMIN_TERMS = "/v1/admin/terms";

    @Autowired TermsDocumentRepository documents;
    @Autowired TermsEffectuationService effectuation;

    private String admin;

    @BeforeEach
    void setUpTerms() {
        admin = adminToken(fixture.createAdmin("stage8t@showroomz.test", "김운영"));
        for (TermsDocumentKey key : TermsDocumentKey.values()) {
            documents.save(TermsDocument.of(key));
        }
    }

    @Test
    @DisplayName("AJ-41 — 문서 8개가 화면 순서로 · 본문이 없으면 「등록된 버전 없음」 · 문서 등록 API 없음 · 첫 버전은 v1.0 · 알림 없음 · 취소하면 다시 빈 문서")
    void fixedDocuments() throws Exception {
        JsonNode rows = json(ADMIN_TERMS + "?size=20").get("content");
        assertThat(rows.findValuesAsText("documentKey")).containsExactly("CONSUMER_TERMS", "CONSUMER_MARKETING_CONSENT",
                "CONSUMER_ADVERTISING_CONSENT", "PARTNER_TERMS", "STUDIO_TERMS", "INFLUENCER_MARKETING_CONSENT", "PRIVACY_POLICY",
                "OPERATION_POLICY");
        assertThat(rows.findValuesAsText("status")).containsOnly("NO_VERSION");
        send(ADMIN_TERMS, version(null, TODAY.plusDays(1), "제1조(목적) 새 문서")).andExpect(status().is4xxClientError());

        Long id = id(TermsDocumentKey.STUDIO_TERMS);
        send(ADMIN_TERMS + "/" + id + "/versions", version("2.0", TODAY.plusDays(1), "본문")).andExpect(status().isBadRequest());
        Map<String, Object> first = version(null, TODAY.plusDays(1), "제1조(목적)\n처음 글");
        first.remove("unfavorableChange");
        first.remove("revisionReason");
        Long firstVersion = register(id, first);
        assertThat(versionJson(id, firstVersion).get("version").asText()).isEqualTo("v1.0");
        assertThat(versionJson(id, firstVersion).get("changes").isNull()).isTrue();

        send(ADMIN_TERMS + "/" + id + "/versions/" + firstVersion + "/cancel", Map.of()).andExpect(status().isNoContent());
        assertThat(json(ADMIN_TERMS + "?size=20").get("content").get(4).get("status").asText()).isEqualTo("NO_VERSION");
        assertThat(termsNotices()).isEmpty();
    }

    @Test
    @DisplayName("AJ-42 — 미리보기 · 버전 상세 · 공개 시행 예정이 같은 「바뀐 곳」을 내린다")
    void changes() throws Exception {
        Long id = id(TermsDocumentKey.CONSUMER_TERMS);
        register(id, version(null, TODAY.plusDays(1), "제1조(목적)\n이 약관은 쇼룸즈의 이용 조건을 정한다.\n제2조(정의)\n그대로인 글이다."));
        effectuation.effectuateDueVersions(TODAY.plusDays(1));
        String revised = "제1조(목적)\n이 약관은 쇼룸즈의 이용 조건과 절차를 정한다.\n제2조(정의)\n그대로인 글이다.\n새로 넣은 문장이다.";

        JsonNode preview = objectMapper.readTree(send(ADMIN_TERMS + "/content-preview", Map.of("content", revised, "documentId", id))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(preview.get("comparedVersion").asText()).isEqualTo("v1.0");
        JsonNode changes = preview.get("changes");
        assertThat(changes.get("count").asInt()).isEqualTo(2);
        assertThat(changes.at("/sections").findValuesAsText("heading")).containsExactly("제1조(목적)", "제2조(정의)");
        assertThat(changes.at("/sections/0/sentences/0/parts").findValuesAsText("type")).containsExactly("SAME", "REMOVED", "ADDED", "SAME");
        assertThat(changes.at("/sections/1/sentences/0/parts/0/text").asText()).isEqualTo("새로 넣은 문장이다.");

        Long second = register(id, version("1.1", TODAY.plusDays(10), revised));
        assertThat(versionJson(id, second).get("changes")).isEqualTo(changes);
        mockMvc.perform(get("/v1/common/terms/" + id + "/upcoming")).andExpect(status().isOk())
                .andExpect(jsonPath("$.changes.count").value(2))
                .andExpect(jsonPath("$.currentVersion").value("v1.0"));
    }

    @Test
    @DisplayName("AJ-43 — 지난 처리방침은 누구나 · 시행 기간 · 시행 중과 취소한 버전은 빠짐 · 다른 문서는 404")
    void pastPrivacyPolicies() throws Exception {
        Long id = id(TermsDocumentKey.PRIVACY_POLICY);
        Long first = register(id, version(null, TODAY.plusDays(1), "제1장 처음"));
        effectuation.effectuateDueVersions(TODAY.plusDays(1));
        String past = "/v1/common/terms/" + id + "/past";
        mockMvc.perform(get(past)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        Long canceled = register(id, version("1.1", TODAY.plusDays(8), "제1장 취소할 글"));
        send(ADMIN_TERMS + "/" + id + "/versions/" + canceled + "/cancel", Map.of()).andExpect(status().isNoContent());
        Long current = register(id, version("1.2", TODAY.plusDays(9), "제1장 고친 글"));
        effectuation.effectuateDueVersions(TODAY.plusDays(9));

        mockMvc.perform(get(past)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].versionId").value(first))
                .andExpect(jsonPath("$[0].version").value("v1.0"))
                .andExpect(jsonPath("$[0].effectiveFrom").value(TODAY.plusDays(1).toString()))
                .andExpect(jsonPath("$[0].effectiveTo").value(TODAY.plusDays(8).toString()));
        mockMvc.perform(get(past + "/" + first)).andExpect(status().isOk()).andExpect(jsonPath("$.content").value("<p>제1장 처음</p>"));
        mockMvc.perform(get(past + "/" + canceled)).andExpect(status().isNotFound());
        mockMvc.perform(get(past + "/" + current)).andExpect(status().isNotFound());

        Long terms = id(TermsDocumentKey.CONSUMER_TERMS);
        register(terms, version(null, TODAY.plusDays(1), "제1조"));
        mockMvc.perform(get("/v1/common/terms/" + terms + "/past")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("AJ-7 · AK-9 — 개정 알림은 문서 대상에게만: 파트너 약관은 브랜드 · 스튜디오 약관은 인플루언서 · 처리방침은 셋 다 · 취소도 같은 곳에")
    void notifiesByTarget() throws Exception {
        for (TermsDocumentKey key : List.of(TermsDocumentKey.PARTNER_TERMS, TermsDocumentKey.STUDIO_TERMS, TermsDocumentKey.PRIVACY_POLICY,
                TermsDocumentKey.INFLUENCER_MARKETING_CONSENT)) {
            register(id(key), version(null, TODAY.plusDays(1), "처음 글"));
        }
        effectuation.effectuateDueVersions(TODAY.plusDays(1));
        assertThat(termsNotices()).isEmpty();

        Long partner = register(id(TermsDocumentKey.PARTNER_TERMS), version("1.1", TODAY.plusDays(10), "고친 글"));
        assertThat(recipients()).containsOnly("SELLER");
        assertThat(termsNotices()).allSatisfy(row -> assertThat((String) row.get("title")).startsWith("파트너센터 이용약관이 "));
        jdbc.update("DELETE FROM notification");
        send(ADMIN_TERMS + "/" + id(TermsDocumentKey.PARTNER_TERMS) + "/versions/" + partner + "/cancel", Map.of()).andExpect(status().isNoContent());
        assertThat(recipients()).containsOnly("SELLER");
        assertThat(termsNotices().get(0).get("title")).isEqualTo("파트너센터 이용약관 변경이 취소됐어요");
        jdbc.update("DELETE FROM notification");

        register(id(TermsDocumentKey.STUDIO_TERMS), version("1.1", TODAY.plusDays(10), "고친 글"));
        assertThat(recipients()).containsOnly("CREATOR");
        jdbc.update("DELETE FROM notification");

        register(id(TermsDocumentKey.INFLUENCER_MARKETING_CONSENT), version("1.1", TODAY.plusDays(10), "고친 글"));
        assertThat((String) termsNotices().get(0).get("title")).startsWith("마케팅 목적의 개인정보 수집 및 이용 동의가 ");
        jdbc.update("DELETE FROM notification");

        jdbc.update("UPDATE creator SET status = 'WITHDRAWN'");
        register(id(TermsDocumentKey.PRIVACY_POLICY), version("1.1", TODAY.plusDays(10), "고친 글"));
        assertThat(recipients()).contains("USER", "SELLER").doesNotContain("CREATOR");   // 탈퇴한 인플루언서는 빠진다
        jdbc.update("DELETE FROM notification");

        jdbc.update("UPDATE creator SET status = 'SUSPENDED'");
        register(id(TermsDocumentKey.PRIVACY_POLICY), version("1.2", TODAY.plusDays(20), "또 고친 글"));
        assertThat(recipients()).contains("USER", "SELLER", "CREATOR");   // 정지 중이어도 받는다
        assertThat(jdbc.queryForObject("SELECT COUNT(*) - COUNT(DISTINCT CONCAT(recipient_type, '-', recipient_id)) FROM notification",
                Integer.class)).isZero();
    }

    // ------------------------------------------------------------------ 도우미

    private Long id(TermsDocumentKey key) {
        return documents.findByDocumentKey(key).orElseThrow().getId();
    }

    private static Map<String, Object> version(String number, LocalDate effective, String content) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("versionNumber", number);
        body.put("effectiveDate", effective.toString());
        body.put("unfavorableChange", false);
        body.put("revisionReason", "기준을 바꿨어요.");
        body.put("content", content);
        return body;
    }

    private Long register(Long documentId, Map<String, Object> body) throws Exception {
        String location = send(ADMIN_TERMS + "/" + documentId + "/versions", body).andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        return Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
    }

    private JsonNode versionJson(Long documentId, Long versionId) throws Exception {
        return json(ADMIN_TERMS + "/" + documentId + "/versions/" + versionId);
    }

    private JsonNode json(String url) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions send(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private List<Map<String, Object>> termsNotices() {
        return jdbc.queryForList("SELECT title, body FROM notification WHERE type IN ('TERMS_CHANGED', 'TERMS_CHANGE_CANCELED')");
    }

    private List<String> recipients() {
        return jdbc.queryForList("SELECT DISTINCT CONCAT(recipient_type, '') FROM notification "
                + "WHERE type IN ('TERMS_CHANGED', 'TERMS_CHANGE_CANCELED')", String.class);
    }
}
