package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.inquiry.entity.ProductInquiry;
import showroomz.domain.inquiry.repository.ProductInquiryRepository;
import showroomz.domain.inquiry.service.ProductInquiryDueNoticeService;
import showroomz.domain.inquiry.service.ProductInquiryDuePolicy;
import showroomz.domain.inquiry.type.ProductInquiryType;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 8단계 — 1:1 문의 답변 충돌(AJ-29) · 상품 문의 답변 기한(AJ-30 · AK-45) · 삭제 요청(AJ-32) · FAQ(AJ-33) · 공지(AJ-35 · 6). */
@DisplayName("[통합] 68 8단계 — 문의 · FAQ · 공지")
class Delivery1229Stage8InquiryIntegrationTest extends ClaimTestSupport {

    private static final String INQUIRIES = "/v1/admin/inquiries";
    private static final String PRODUCT_INQUIRIES = "/v1/admin/product-inquiries";
    private static final String NOTICES = "/v1/admin/notices";
    private static final String CDN = "https://bucket.s3.ap-northeast-2.amazonaws.com/uploads/notice/";

    @Autowired ProductInquiryRepository productInquiries;
    @Autowired ProductInquiryDueNoticeService dueNotice;
    @Autowired ProductInquiryDuePolicy duePolicy;

    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("stage8i@showroomz.test", "김운영"));
    }

    @Test
    @DisplayName("AJ-29 — 읽은 뒤 고친 문의는 409 와 새 내용 · 새 판으로 답하면 등록 · 두 번째 답변은 먼저 등록된 답변 · 지운 문의는 404")
    void answerVersion() throws Exception {
        userPost("/v1/user/inquiries", inquiry("배송이 언제 오나요?")).andExpect(status().is2xxSuccessful());
        Long id = jdbc.queryForObject("SELECT MAX(inquiry_id) FROM one_to_one_inquiry", Long.class);
        String read = body(call(HttpMethod.GET, INQUIRIES + "/" + id, null)).get("versionAt").asText();
        user(HttpMethod.PUT, "/v1/user/inquiries/" + id, inquiry("배송지를 바꾸고 싶어요")).andExpect(status().is2xxSuccessful());

        JsonNode conflict = objectMapper.readTree(answer(id, "내일 도착합니다.", read).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INQUIRY_CONTENT_CHANGED")).andReturn().getResponse().getContentAsString());
        assertThat(conflict.at("/inquiry/thread/0/content").asText()).isEqualTo("배송지를 바꾸고 싶어요");
        String latest = conflict.at("/inquiry/versionAt").asText();
        assertThat(latest).isNotEqualTo(read);
        assertThat(jdbc.queryForObject("SELECT status FROM one_to_one_inquiry WHERE inquiry_id = ?", String.class, id)).isEqualTo("WAITING");

        answer(id, "배송지를 바꿔 드렸습니다.", latest).andExpect(status().is2xxSuccessful());
        answer(id, "다른 답변", latest).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INQUIRY_ALREADY_ANSWERED"))
                .andExpect(jsonPath("$.answerContent").value("배송지를 바꿔 드렸습니다."))
                .andExpect(jsonPath("$.operatorName").value("김운영"));

        userPost("/v1/user/inquiries", inquiry("지울 문의")).andExpect(status().is2xxSuccessful());
        Long gone = jdbc.queryForObject("SELECT MAX(inquiry_id) FROM one_to_one_inquiry", Long.class);
        user(HttpMethod.DELETE, "/v1/user/inquiries/" + gone, null).andExpect(status().is2xxSuccessful());
        answer(gone, "답변", null).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INQUIRY_DELETED_BY_USER"));
    }

    @Test
    @DisplayName("AJ-30 — 답변 기한은 문의한 날 + 3영업일 · 지난 것만 거르기 · 브랜드 목록에도 · 답변하면 기한 없음")
    void answerDue() throws Exception {
        Long late = productInquiry("늦은 문의", LocalDateTime.now().minusDays(20));
        Long fresh = productInquiry("새 문의", LocalDateTime.now());

        JsonNode overdue = body(call(HttpMethod.GET, PRODUCT_INQUIRIES + "?status=ANSWER_OVERDUE", null));
        assertThat(ids(overdue.get("content"))).containsExactly(late);
        assertThat(overdue.at("/content/0/answerOverdueBusinessDays").asInt()).isGreaterThan(5);
        assertThat(overdue.at("/content/0/answerDueAt").asText()).endsWith("23:59:59Z");
        assertThat(overdue.at("/statusCounts/answerOverdue").asLong()).isEqualTo(1);

        JsonNode seller = objectMapper.readTree(brand(HttpMethod.GET, "/v1/seller/inquiries?sort=WAITING_FIRST", null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("content");
        assertThat(ids(seller)).containsExactly(late, fresh);
        assertThat(seller.get(0).get("overdue").asBoolean()).isTrue();
        assertThat(seller.get(1).get("overdue").asBoolean()).isFalse();

        brand(HttpMethod.POST, "/v1/seller/inquiries/" + late + "/answer", Map.of("answerContent", "답변드립니다."))
                .andExpect(status().is2xxSuccessful());
        JsonNode after = body(call(HttpMethod.GET, PRODUCT_INQUIRIES, null));
        assertThat(after.at("/statusCounts/answerOverdue").asLong()).isZero();
    }

    @Test
    @DisplayName("AK-45 — 기한 날에 브랜드마다 한 번 · 이튿날과 전날에는 없음 · 금요일 기한은 월요일에 1영업일 지남")
    void dueNotice() {
        LocalDateTime monday = LocalDateTime.of(2027, 3, 8, 10, 0);
        Long first = productInquiry("첫 문의", monday);
        productInquiry("둘째 문의", monday.plusHours(3));
        LocalDateTime dueDay = LocalDateTime.of(2027, 3, 11, 10, 0);

        assertThat(dueNotice.notifyDueToday(dueDay.minusDays(1))).isZero();
        assertThat(dueNotice.notifyDueToday(dueDay)).isEqualTo(1);
        dueNotice.notifyDueToday(dueDay.plusHours(1));
        assertThat(dueNotice.notifyDueToday(dueDay.plusDays(1))).isZero();
        List<Map<String, Object>> sent = jdbc.queryForList("SELECT title, body, target_sub FROM notification WHERE type = 'PRODUCT_INQUIRY_ANSWER_DUE'");
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).get("BODY").toString()).endsWith("외 1건");
        assertThat(sent.get(0).get("TARGET_SUB")).isEqualTo("PRODUCT_WAITING");

        LocalDateTime due = duePolicy.dueAt(productInquiries.findById(first).orElseThrow());
        assertThat(due).isEqualTo(LocalDateTime.of(2027, 3, 11, 23, 59, 59));
        LocalDateTime friday = LocalDateTime.of(2027, 3, 12, 23, 59, 59);
        assertThat(duePolicy.overdueBusinessDays(friday, friday.minusHours(1))).isNull();
        assertThat(duePolicy.overdueBusinessDays(friday, friday.plusHours(10))).isEqualTo(1);
        assertThat(duePolicy.overdueBusinessDays(friday, LocalDateTime.of(2027, 3, 15, 9, 0))).isEqualTo(1);
        assertThat(duePolicy.overdueBusinessDays(friday, LocalDateTime.of(2027, 3, 16, 9, 0))).isEqualTo(2);
    }

    @Test
    @DisplayName("AJ-32 — 처리할 삭제 요청이 위에(오래 기다린 순) · 처리한 요청까지 모아 보기 · 작성자 이름 검색 · 없어진 문의는 404")
    void deleteRequests() throws Exception {
        Long plain = productInquiry("일반", LocalDateTime.now());
        Long second = productInquiry("둘째 요청", LocalDateTime.now().minusDays(1));
        Long first = productInquiry("먼저 요청", LocalDateTime.now().minusDays(2));
        Long rejected = productInquiry("반려된 요청", LocalDateTime.now().minusDays(3));
        for (Long id : List.of(first, second, rejected)) {
            brand(HttpMethod.POST, "/v1/seller/inquiries/" + id + "/delete-request", Map.of("reason", "ABUSE", "detail", "욕설입니다"))
                    .andExpect(status().is2xxSuccessful());
        }
        jdbc.update("UPDATE product_inquiry SET delete_requested_at = ? WHERE product_inquiry_id = ?", LocalDateTime.now().minusHours(5), first);
        call(HttpMethod.POST, PRODUCT_INQUIRIES + "/" + rejected + "/delete-request/reject", Map.of("reason", "NORMAL_INQUIRY"))
                .andExpect(status().is2xxSuccessful());

        assertThat(ids(body(call(HttpMethod.GET, PRODUCT_INQUIRIES, null)).get("content"))).containsExactly(first, second, plain, rejected);
        JsonNode all = body(call(HttpMethod.GET, PRODUCT_INQUIRIES + "?status=DELETE_REQUEST_ALL", null)).get("content");
        assertThat(ids(all)).containsExactly(first, second, rejected);
        assertThat(all.findValuesAsText("deleteRequestResult")).containsExactly("PENDING", "PENDING", "REJECTED");
        assertThat(all.get(2).get("deleteProcessedAt").asText()).isNotBlank();
        String name = jdbc.queryForObject("SELECT COALESCE(name, nickname) FROM users WHERE user_id = ?", String.class, consumer.getId());
        assertThat(body(call(HttpMethod.GET, PRODUCT_INQUIRIES + "?keyword=" + name, null)).at("/pageInfo/totalResults").asLong()).isEqualTo(4);
        call(HttpMethod.GET, PRODUCT_INQUIRIES + "/999999", null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_INQUIRY_DELETED_BY_USER"));
    }

    @Test
    @DisplayName("AJ-33 — FAQ 는 나누지 않고 전부")
    void faqWithoutPaging() throws Exception {
        for (int i = 0; i < 25; i++) {
            call(HttpMethod.POST, "/v1/admin/faqs", Map.of("category", "DELIVERY", "question", "질문 " + i, "answer", "답 " + i))
                    .andExpect(status().is2xxSuccessful());
        }
        assertThat(body(call(HttpMethod.GET, "/v1/admin/faqs", null)).get("content")).hasSize(25);
    }

    @Test
    @DisplayName("AJ-35 · 6 — 허용 태그만 저장 · 제목 100자 · 사진 3장 · 합계 10MB · 본문 글자로 검색(태그로는 안 걸림)")
    void notices() throws Exception {
        String raw = "<h2 style=\"color:red\">점검 안내</h2><script>alert(1)</script><p onclick=\"x()\">새벽 <strong>두 시</strong></p>"
                + "<a href=\"javascript:alert(1)\">링크</a><img src=\"" + CDN + "a.png\">";
        call(HttpMethod.POST, NOTICES, notice("정기 점검", raw)).andExpect(status().isCreated());
        Long id = jdbc.queryForObject("SELECT MAX(notice_id) FROM notice", Long.class);
        String content = body(call(HttpMethod.GET, NOTICES + "/" + id, null)).get("content").asText();
        assertThat(content).contains("<h2>점검 안내</h2>", "<strong>두 시</strong>", "a.png")
                .doesNotContain("script", "style", "onclick", "alert");

        assertThat(body(call(HttpMethod.GET, NOTICES + "?keyword=두 시", null)).get("content")).hasSize(1);
        assertThat(body(call(HttpMethod.GET, NOTICES + "?keyword=strong", null)).get("content")).isEmpty();

        call(HttpMethod.POST, NOTICES, notice("가".repeat(101), "<p>본문</p>")).andExpect(status().isBadRequest());
        call(HttpMethod.POST, NOTICES, notice("빈 본문", "<p> </p><script>1</script>")).andExpect(status().isBadRequest());
        String image = "<img src=\"" + CDN + "%d.png\">";
        call(HttpMethod.POST, NOTICES, notice("네 장", (image + image + image + image).formatted(1, 2, 3, 4))).andExpect(status().isBadRequest());
        given(fileReader.sizeOf(CDN + "1.png")).willReturn(Optional.of(6L * 1024 * 1024));
        given(fileReader.sizeOf(CDN + "2.png")).willReturn(Optional.of(5L * 1024 * 1024));
        call(HttpMethod.POST, NOTICES, notice("11MB", (image + image).formatted(1, 2))).andExpect(status().isBadRequest());
        call(HttpMethod.POST, NOTICES, notice("6MB", image.formatted(1))).andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------

    private static Map<String, Object> notice(String title, String content) {
        return Map.of("title", title, "content", content, "pinned", false);
    }

    private static Map<String, Object> inquiry(String content) {
        return Map.of("type", "DELIVERY", "content", content);
    }

    private Long productInquiry(String content, LocalDateTime createdAt) {
        Long id = productInquiries.save(ProductInquiry.builder().user(userRepository.findById(consumer.getId()).orElseThrow())
                .product(cream).type(ProductInquiryType.OPTION).content(content).secret(false).build()).getId();
        jdbc.update("UPDATE product_inquiry SET created_at = ? WHERE product_inquiry_id = ?", createdAt, id);
        return id;
    }

    private ResultActions answer(Long id, String content, String readVersionAt) throws Exception {
        return call(HttpMethod.POST, INQUIRIES + "/" + id + "/answer", readVersionAt == null
                ? Map.of("content", content) : Map.of("content", content, "readVersionAt", readVersionAt));
    }

    private static List<Long> ids(JsonNode rows) {
        List<Long> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("inquiryId").asLong()));
        return ids;
    }

    private JsonNode body(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(HttpMethod method, String url, Object body) throws Exception {
        return send(method, url, body, admin);
    }

    private ResultActions brand(HttpMethod method, String url, Object body) throws Exception {
        return send(method, url, body, brandToken);
    }

    private ResultActions user(HttpMethod method, String url, Object body) throws Exception {
        return send(method, url, body, consumerToken);
    }

    private ResultActions send(HttpMethod method, String url, Object body, String token) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, url).header(HttpHeaders.AUTHORIZATION, token);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(builder);
    }
}
