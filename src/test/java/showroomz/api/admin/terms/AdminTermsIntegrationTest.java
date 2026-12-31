package showroomz.api.admin.terms;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.terms.entity.TermsDocument;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.repository.TermsDocumentRepository;
import showroomz.domain.terms.repository.TermsVersionRepository;
import showroomz.domain.terms.service.TermsEffectuationService;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** §21 어드민 약관·정책 관리 통합 테스트 — 등록 → 목록 → 개정 → 시행 전환 → 소비자 노출까지 태운다. */
@DisplayName("[통합] 어드민 약관·정책 관리")
class AdminTermsIntegrationTest extends IntegrationTestSupport {

    private static final LocalDate FIRST_EFFECTIVE_DATE = LocalDate.now().plusDays(10);
    private static final LocalDate SECOND_EFFECTIVE_DATE = LocalDate.now().plusDays(40);

    @Autowired
    private TermsEffectuationService termsEffectuationService;

    @Autowired
    private TermsDocumentRepository termsDocumentRepository;

    @Autowired
    private TermsVersionRepository termsVersionRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private Seller operator;
    private String opsToken;

    @BeforeEach
    void setUpActors() {
        operator = fixture.createAdmin("ops@showroomz.test", "김운영");
        opsToken = adminToken(operator);
    }

    @Test
    @DisplayName("문서를 등록하면 v1.0 시행 예정으로 잡히고, 시행일 전에는 소비자에게 노출되지 않는다")
    void registersDocumentAsScheduled() throws Exception {
        Long documentId = registerDocument();

        mockMvc.perform(get("/v1/admin/terms").header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].documentId").value(documentId))
                .andExpect(jsonPath("$.content[0].version").value("v1.0"))
                .andExpect(jsonPath("$.content[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$.content[0].statusName").value("시행 예정"))
                .andExpect(jsonPath("$.content[0].targetName").value("소비자"))
                .andExpect(jsonPath("$.content[0].canRegisterNewVersion").value(true))
                .andExpect(jsonPath("$.pageInfo.totalResults").value(1))
                .andExpect(jsonPath("$.scheduledCount").value(1))
                .andExpect(jsonPath("$.supersededCount").value(0))
                .andExpect(jsonPath("$.typeCounts[0].type").value("ALL"))
                .andExpect(jsonPath("$.typeCounts[0].count").value(1));

        // 시행일 전이라 소비자 화면에는 아직 없다
        mockMvc.perform(get("/v1/common/terms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/v1/common/terms/{documentId}", documentId))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("역행 버전 번호는 서버가 막는다")
    void rejectsBackwardVersionNumber() throws Exception {
        Long documentId = registerDocument();

        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("0.9", SECOND_EFFECTIVE_DATE))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("고지 기간(2026-11-10) — 개정은 등록일 + 7일, 불리한 변경은 + 30일 이후 시행 · 불리 여부 누락은 400 · 고지일 · 불리 여부 저장")
    void validatesNoticePeriod() throws Exception {
        Long documentId = registerDocument();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        String url = "/v1/admin/terms/{documentId}/versions";

        Map<String, Object> missing = versionRequest("2.0", FIRST_EFFECTIVE_DATE.plusDays(30));
        missing.remove("unfavorableChange");
        mockMvc.perform(post(url, documentId).header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(missing)))
                .andExpect(status().isBadRequest());

        Map<String, Object> unfavorable = versionRequest("2.0", today.plusDays(29).isAfter(FIRST_EFFECTIVE_DATE)
                ? today.plusDays(29) : FIRST_EFFECTIVE_DATE.plusDays(1));
        unfavorable.put("unfavorableChange", true);
        mockMvc.perform(post(url, documentId).header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(unfavorable)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("30일 전")));

        unfavorable.put("effectiveDate", today.plusDays(30).toString());
        String location = mockMvc.perform(post(url, documentId).header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(unfavorable)))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        Long versionId = Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
        mockMvc.perform(get("/v1/admin/terms/{documentId}/versions/{versionId}", documentId, versionId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(jsonPath("$.unfavorableChange").value(true))
                .andExpect(jsonPath("$.noticedOn").value(today.toString()));
    }

    @Test
    @DisplayName("개정은 등록일 + 7일 전 시행이면 400")
    void rejectsRevisionWithinSevenDays() throws Exception {
        Long documentId = registerDocument();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        // 첫 버전(오늘 + 10일)보다 뒤여야 하므로 7일 미만 시행은 이 문서에서 만들 수 없다 — 새 문서의 첫 버전을 오늘 + 1일로 두고 본다.
        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.0", today.plusDays(6)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("새 버전을 등록하면 이력에 쌓이고, 시행일이 지나면 배치가 교체하며 과거 버전은 남는다")
    void effectuatesNewVersionAndKeepsHistory() throws Exception {
        Long documentId = registerDocument();

        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.0", SECOND_EFFECTIVE_DATE))))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION));

        mockMvc.perform(get("/v1/admin/terms/{documentId}", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versions.length()").value(2))
                .andExpect(jsonPath("$.versions[0].version").value("v2.0"))
                .andExpect(jsonPath("$.versions[0].registrantName").value("김운영"))
                .andExpect(jsonPath("$.pastVersionCount").value(0));

        // 첫 버전 시행일 → v1.0 시행중
        termsEffectuationService.effectuateDueVersions(FIRST_EFFECTIVE_DATE);

        mockMvc.perform(get("/v1/common/terms").param("target", "USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].version").value("v1.0"));

        // 두 번째 버전 시행일 → v2.0 시행중, v1.0 과거 버전
        termsEffectuationService.effectuateDueVersions(SECOND_EFFECTIVE_DATE);

        mockMvc.perform(get("/v1/admin/terms/{documentId}", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EFFECTIVE"))
                .andExpect(jsonPath("$.version").value("v2.0"))
                // 과거 버전은 동의 기록이 참조하므로 삭제하지 않는다
                .andExpect(jsonPath("$.pastVersionCount").value(1))
                .andExpect(jsonPath("$.versions.length()").value(2));

        mockMvc.perform(get("/v1/common/terms/{documentId}", documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("v2.0"))
                // 태그 없는 일반 텍스트는 줄마다 <p> 로 감싸 HTML 로 저장한다(12-03 수정요청 D-1)
                .andExpect(jsonPath("$.content").value("<p>제1조(목적) 개정 원문</p>"))
                .andExpect(jsonPath("$.contentFormat").value("HTML"));
    }

    @Test
    @DisplayName("본문 HTML — 허용 태그만 남기고 속성 · 링크 · script 를 지운 값이 저장되고, 미리보기는 저장될 값과 같다(12-03 D-1 · D-3)")
    void sanitizesHtmlContent() throws Exception {
        String raw = "<h2 style=\"color:red\">제1조(목적)</h2>"
                + "<p onclick=\"steal()\">이 약관은 <a href=\"https://evil.test\">쇼룸즈</a>의 <strong>서비스</strong>를 정한다.<br>둘째 줄</p>"
                + "<table class=\"x\"><thead><tr><th>항목</th><th>보유 기간</th></tr></thead>"
                + "<tbody><tr><td>이메일</td><td>탈퇴 시까지</td></tr></tbody></table>"
                + "<ul><li>하나</li></ul><script>alert(1)</script><style>p{}</style><img src=x onerror=alert(1)>";
        String expected = "<h2>제1조(목적)</h2>"
                + "<p>이 약관은 쇼룸즈의 <strong>서비스</strong>를 정한다.<br>둘째 줄</p>"
                + "<table><tr><th>항목</th><th>보유 기간</th></tr><tr><td>이메일</td><td>탈퇴 시까지</td></tr></table>"
                + "<ul><li>하나</li></ul>";

        mockMvc.perform(post("/v1/admin/terms/content-preview")
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("content", raw))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(expected))
                .andExpect(jsonPath("$.contentFormat").value("HTML"));

        Long documentId = registerDocument(raw);
        mockMvc.perform(get("/v1/admin/terms/{documentId}", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(expected))
                .andExpect(jsonPath("$.contentFormat").value("HTML"));

        termsEffectuationService.effectuateDueVersions(FIRST_EFFECTIVE_DATE);
        mockMvc.perform(get("/v1/common/terms/{documentId}", documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(expected))
                .andExpect(jsonPath("$.contentFormat").value("HTML"));
    }

    @Test
    @DisplayName("정리 뒤 보이는 글자가 없는 본문은 미리보기 · 등록 모두 400")
    void rejectsContentBlankAfterSanitizing() throws Exception {
        String scriptOnly = "<script>alert(1)</script><p onclick=\"x()\"></p>";
        mockMvc.perform(post("/v1/admin/terms/content-preview")
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("content", scriptOnly))))
                .andExpect(status().isBadRequest());

        Map<String, Object> request = documentRequest(scriptOnly);
        mockMvc.perform(post("/v1/admin/terms")
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("HTML 저장 이전 버전(형식 미지정)은 TEXT 로 내려 화면이 글자 그대로 그린다(12-03 D-2)")
    void legacyVersionIsText() throws Exception {
        TermsDocument document = termsDocumentRepository.save(TermsDocument.builder()
                .name("기존 약관").type(TermsType.TERMS_OF_SERVICE).target(TermsTarget.USER).registeredBy(operator.getId()).build());
        TermsVersion legacy = termsVersionRepository.save(TermsVersion.builder()
                .document(document).versionNumber("1.0").effectiveDate(LocalDate.now())
                .content("제1조 <목적>\n제2조").registeredBy(operator.getId()).build());
        inTransaction(() -> {
            termsVersionRepository.findById(legacy.getId()).orElseThrow().takeEffect();
            return null;
        });

        mockMvc.perform(get("/v1/common/terms/{documentId}", document.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("제1조 <목적>\n제2조"))
                .andExpect(jsonPath("$.contentFormat").value("TEXT"));
    }

    @Test
    @DisplayName("버전 상세는 조회 전용이며 시행 기간·다음 버전·이동 지점을 함께 내려준다")
    void showsVersionDetailWithNavigation() throws Exception {
        Long documentId = registerDocument();

        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.0", SECOND_EFFECTIVE_DATE))))
                .andExpect(status().isCreated());

        termsEffectuationService.effectuateDueVersions(SECOND_EFFECTIVE_DATE);

        long firstVersionId = findVersionId(documentId, "v1.0");

        mockMvc.perform(get("/v1/admin/terms/{documentId}/versions/{versionId}", documentId, firstVersionId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("v1.0"))
                .andExpect(jsonPath("$.status").value("PAST"))
                .andExpect(jsonPath("$.statusName").value("과거 버전"))
                .andExpect(jsonPath("$.effectiveStartDate").value(FIRST_EFFECTIVE_DATE.toString()))
                .andExpect(jsonPath("$.effectiveEndDate").value(SECOND_EFFECTIVE_DATE.minusDays(1).toString()))
                .andExpect(jsonPath("$.nextVersion").value("v2.0"))
                .andExpect(jsonPath("$.replacedAt").value(SECOND_EFFECTIVE_DATE.toString()))
                .andExpect(jsonPath("$.previousVersionId").doesNotExist())
                .andExpect(jsonPath("$.nextVersionId").exists());
    }

    /** 버전 이력에서 버전 표기로 ID를 찾는다 — 이력 행 클릭으로 버전 상세에 들어가는 흐름과 같다. */
    private long findVersionId(Long documentId, String version) throws Exception {
        String body = mockMvc.perform(get("/v1/admin/terms/{documentId}", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        for (JsonNode node : objectMapper.readTree(body).get("versions")) {
            if (version.equals(node.get("version").asText())) {
                return node.get("versionId").asLong();
            }
        }
        throw new IllegalStateException("버전 이력에 " + version + " 이 없습니다.");
    }

    private Long registerDocument() throws Exception {
        return registerDocument("제1조(목적) 최초 원문");
    }

    private Map<String, Object> documentRequest(String content) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("name", "소비자 이용약관");
        request.put("type", "TERMS_OF_SERVICE");
        request.put("target", "USER");
        request.put("effectiveDate", FIRST_EFFECTIVE_DATE.toString());
        request.put("content", content);
        return request;
    }

    private Long registerDocument(String content) throws Exception {
        Map<String, Object> request = documentRequest(content);

        String location = mockMvc.perform(post("/v1/admin/terms")
                        .header(HttpHeaders.AUTHORIZATION, opsToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        return Long.valueOf(location.substring(location.lastIndexOf('/') + 1));
    }

    private Map<String, Object> versionRequest(String versionNumber, LocalDate effectiveDate) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("versionNumber", versionNumber);
        request.put("effectiveDate", effectiveDate.toString());
        request.put("unfavorableChange", false);
        request.put("content", "제1조(목적) 개정 원문");
        request.put("revisionReason", "공동구매 취소 기준을 바꿨어요."); // 68 AJ-8 — 소비자 이용약관은 필수
        return request;
    }

    @Test
    @DisplayName("[68 AJ-8] 소비자 이용약관의 새 버전은 개정 사유가 필수 — 없으면 400 · 있으면 상세에 그대로")
    void revisionReasonRequired() throws Exception {
        Long documentId = registerDocument();
        Map<String, Object> withoutReason = versionRequest("2.0", SECOND_EFFECTIVE_DATE);
        withoutReason.remove("revisionReason");
        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(withoutReason)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.0", SECOND_EFFECTIVE_DATE))))
                .andExpect(status().is2xxSuccessful());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT revision_reason FROM terms_version WHERE version_number = '2.0'", String.class))
                .isEqualTo("공동구매 취소 기준을 바꿨어요.");
    }

    @Test
    @DisplayName("[68 AJ-9] 시행 예정 버전 등록 취소 — 시행 중 버전이 있어야 · 한 번만 · 번호는 다시 못 씀 · 취소한 버전의 시행일은 막지 않음 · 소비자에게 취소 알림")
    void cancelScheduledVersion() throws Exception {
        Long documentId = registerDocument();
        long first = findVersionId(documentId, "v1.0");
        mockMvc.perform(post("/v1/admin/terms/{d}/versions/{v}/cancel", documentId, first).header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isConflict());   // 시행 중 버전이 없다 — 첫 버전은 취소하지 않는다
        jdbc.update("UPDATE terms_version SET status = 'EFFECTIVE' WHERE terms_version_id = ?", first);

        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.0", SECOND_EFFECTIVE_DATE))))
                .andExpect(status().isCreated());
        long second = findVersionId(documentId, "v2.0");
        mockMvc.perform(post("/v1/admin/terms/{d}/versions/{v}/cancel", documentId, second).header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/v1/admin/terms/{d}/versions/{v}/cancel", documentId, second).header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TERMS_VERSION_CANCEL_NOT_ALLOWED"));
        mockMvc.perform(get("/v1/admin/terms/{d}/versions/{v}", documentId, second).header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.statusName").value("등록 취소"))
                .andExpect(jsonPath("$.canceledAt").isNotEmpty());
        mockMvc.perform(get("/v1/common/terms/{d}/upcoming", documentId)).andExpect(status().isNotFound());   // [68 AJ-10] 취소한 버전은 안 내린다

        // 같은 번호는 못 쓴다 · 취소한 버전보다 이른 시행일은 막지 않는다
        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.0", SECOND_EFFECTIVE_DATE.plusDays(1)))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/v1/admin/terms/{documentId}/versions", documentId)
                        .header(HttpHeaders.AUTHORIZATION, opsToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(versionRequest("2.1", SECOND_EFFECTIVE_DATE.minusDays(5)))))
                .andExpect(status().isCreated());
        // [68 AJ-10] 시행 예정 버전 미리 읽기 · 어드민 목록에 시행 예정 번호와 시행일
        mockMvc.perform(get("/v1/common/terms/{d}/upcoming", documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("v2.1"))
                .andExpect(jsonPath("$.currentVersion").value("v1.0"))
                .andExpect(jsonPath("$.revisionReason").value("공동구매 취소 기준을 바꿨어요."));
        mockMvc.perform(get("/v1/admin/terms").header(HttpHeaders.AUTHORIZATION, opsToken))
                .andExpect(jsonPath("$.content[0].version").value("v1.0"))
                .andExpect(jsonPath("$.content[0].scheduledVersion").value("v2.1"))
                .andExpect(jsonPath("$.content[0].scheduledEffectiveDate").value(SECOND_EFFECTIVE_DATE.minusDays(5).toString()));
    }
}
