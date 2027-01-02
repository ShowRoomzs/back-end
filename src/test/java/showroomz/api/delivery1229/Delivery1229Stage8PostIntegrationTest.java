package showroomz.api.delivery1229;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.seller.claim.ClaimTestSupport;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.type.GroupBuyPostReviewStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 68 계획 8단계 — 게시물 모니터링에 공구 게시물(AJ-38) · 신고 종료와 노출 중지 · 처리한 게시물(AJ-39). */
@DisplayName("[통합] 68 8단계 — 게시물 모니터링의 공구 게시물")
class Delivery1229Stage8PostIntegrationTest extends ClaimTestSupport {

    private static final String POSTS = "/v1/admin/posts";

    private String admin;

    @BeforeEach
    void setUpAdmin() {
        admin = adminToken(fixture.createAdmin("stage8@showroomz.test", "김운영"));
    }

    @Test
    @DisplayName("AJ-38 — 보인 적 있는 공구 게시물만 · 상태 4가지 · 종류 거르기 · 공구명 · 브랜드 검색 · 건수")
    void groupBuyPostsInMonitoring() throws Exception {
        Long selling = shown(GroupBuyStatus.IN_PROGRESS, false);
        Long hidden = shown(GroupBuyStatus.IN_PROGRESS, true);
        Long ended = shown(GroupBuyStatus.ENDED, false);
        Long reported = shown(GroupBuyStatus.IN_PROGRESS, false);
        report(reported);
        seedPost(seedPreparing().getId(), GroupBuyPostReviewStatus.PENDING, false);
        seedPost(seedPreparing().getId(), GroupBuyPostReviewStatus.REJECTED, false);
        Long scheduled = seedPost(seedIn(GroupBuyStatus.READY).getId(), GroupBuyPostReviewStatus.APPROVED, false).getPostId();

        JsonNode rows = json(POSTS + "?kind=GROUP_BUY").get("content");
        assertThat(ids(rows)).containsExactly(reported, hidden, selling, ended);
        assertThat(rows.findValuesAsText("monitoringStatus")).containsExactly("REPORTED", "SUSPENDED", "PUBLISHED", "ENDED");
        JsonNode first = rows.get(0);
        assertThat(first.get("kindLabel").asText()).isEqualTo("공구");
        assertThat(first.at("/groupBuy/groupBuyNumber").asText()).startsWith("GB-");
        assertThat(first.at("/groupBuy/title").asText()).isEqualTo("글로우 크림 앵콜 공구");
        assertThat(first.at("/groupBuy/brandName").asText()).isNotBlank();
        assertThat(first.get("reportDueAt").asText()).isNotBlank();
        assertThat(json(POSTS + "?kind=GENERAL").get("content")).isEmpty();

        for (Map.Entry<String, Long> tab : Map.of("PUBLISHED", selling, "SUSPENDED", hidden, "ENDED", ended,
                "REPORTED", reported, "TODO", reported).entrySet()) {
            assertThat(ids(json(POSTS + "?tab=" + tab.getKey()).get("content"))).as(tab.getKey()).containsExactly(tab.getValue());
        }
        assertThat(json(POSTS + "?keyword=앵콜 공구").at("/pageInfo/totalResults").asLong()).isEqualTo(4);
        assertThat(json(POSTS + "?keyword=" + first.at("/groupBuy/brandName").asText()).at("/pageInfo/totalResults").asLong()).isEqualTo(4);
        assertThat(json(POSTS + "?keyword=없는말").at("/pageInfo/totalResults").asLong()).isZero();

        JsonNode summary = json(POSTS + "/summary");
        assertThat(summary.get("all").asLong()).isEqualTo(4);
        assertThat(summary.get("published").asLong()).isEqualTo(1);
        assertThat(summary.get("ended").asLong()).isEqualTo(1);
        assertThat(summary.get("actionRequired").asLong()).isEqualTo(1);
        perform(POSTS + "/" + scheduled).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("AJ-38 — 상세: 공구 · 주문 수 · 상품 · 노출 중지 사유 · 이력 · 이전 다음")
    void groupBuyPostDetail() throws Exception {
        paidGroup(creamVariant, 2);
        Long postId = show(seedPost(groupBuy.getId(), GroupBuyPostReviewStatus.APPROVED, false).getPostId());
        Long other = shown(GroupBuyStatus.IN_PROGRESS, false);

        JsonNode detail = json(POSTS + "/" + postId + "?kind=GROUP_BUY");
        assertThat(detail.get("kind").asText()).isEqualTo("GROUP_BUY");
        assertThat(detail.at("/groupBuy/orderCount").asInt()).isEqualTo(1);
        assertThat(detail.at("/groupBuy/postTitle").asText()).isEqualTo("글로우 크림 앵콜 공구 오픈");
        assertThat(detail.at("/groupBuy/startAt").asText()).isNotBlank();
        assertThat(detail.at("/groupBuy/endAt").asText()).isNotBlank();
        assertThat(detail.at("/groupBuy/products")).hasSize(2);
        assertThat(detail.at("/groupBuy/products/0/groupBuyPrice").asInt()).isEqualTo(CREAM_PRICE);
        assertThat(detail.at("/groupBuy/hidden").isNull()).isTrue();
        assertThat(detail.at("/groupBuy/hideable").asBoolean()).isTrue();
        assertThat(detail.at("/navigation/previousPostId").asLong() + detail.at("/navigation/nextPostId").asLong()).isEqualTo(other);

        hide(groupBuy.getId());
        JsonNode after = json(POSTS + "/" + postId);
        assertThat(after.get("monitoringStatus").asText()).isEqualTo("SUSPENDED");
        assertThat(after.at("/groupBuy/hidden/reasonLabel").asText()).isNotBlank();
        assertThat(after.at("/groupBuy/hidden/reasonDetail").asText()).isEqualTo("대가관계 표기를 넣어 주세요.");
        assertThat(after.at("/groupBuy/hideable").asBoolean()).isFalse();
        assertThat(after.get("timeline").findValuesAsText("label")).anyMatch(label -> label.startsWith("노출 중지 · "));
        assertThat(after.at("/metrics/frozenAt").asText()).isNotBlank();
        assertThat(after.get("handled").isNull()).as("신고가 없던 게시물").isTrue();
    }

    @Test
    @DisplayName("AJ-39 — 신고 종료는 공구 게시물도 · 공구 관리의 노출 중지가 신고를 함께 닫음 · 신고자에게 알림 · 처리한 게시물은 최근 순")
    void closeAndHide() throws Exception {
        Long closed = shown(GroupBuyStatus.IN_PROGRESS, false);
        GroupBuy hideTarget = seedIn(GroupBuyStatus.IN_PROGRESS);
        Long hidden = show(seedPost(hideTarget.getId(), GroupBuyPostReviewStatus.APPROVED, false).getPostId());
        shown(GroupBuyStatus.IN_PROGRESS, false);
        report(closed);
        report(hidden);
        assertThat(json(POSTS + "/summary").get("actionRequired").asLong()).isEqualTo(2);

        send(POSTS + "/" + closed + "/reports/close", Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.monitoringStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.closedReportCount").value(1));
        send(POSTS + "/" + closed + "/reports/close", Map.of()).andExpect(status().isConflict());
        jdbc.update("UPDATE post_report SET handled_at = ? WHERE post_id = ?", LocalDateTime.now().minusHours(2), closed);
        hide(hideTarget.getId());

        assertThat(jdbc.queryForObject("SELECT status FROM post_report WHERE post_id = ?", String.class, hidden)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE type = 'POST_REPORT_REVIEWED'", Integer.class)).isEqualTo(2);
        JsonNode handled = json(POSTS + "?tab=HANDLED").get("content");
        assertThat(ids(handled)).containsExactly(hidden, closed);
        assertThat(handled.get(0).at("/handled/label").asText()).isEqualTo("노출 중지");
        assertThat(handled.get(1).at("/handled/label").asText()).isEqualTo("신고 종료");
        JsonNode summary = json(POSTS + "/summary");
        assertThat(summary.get("handled").asLong()).isEqualTo(2);
        assertThat(summary.get("actionRequired").asLong()).isZero();

        send("/v1/admin/group-buys/" + hideTarget.getId() + "/post/unhide", Map.of("expectedRevisionNo", 1))
                .andExpect(status().isOk());
        JsonNode restored = json(POSTS + "/" + hidden);
        assertThat(restored.at("/handled/label").asText()).isEqualTo("다시 노출");
        assertThat(restored.get("timeline").findValuesAsText("label")).contains("다시 노출");
    }

    // ------------------------------------------------------------------

    /** 소비자에게 보인 적 있는 공구 게시물 */
    private Long shown(GroupBuyStatus status, boolean hidden) {
        return show(seedPost(seedIn(status).getId(), GroupBuyPostReviewStatus.APPROVED, hidden).getPostId());
    }

    private Long show(Long postId) {
        jdbc.update("UPDATE post SET status = 'PUBLISHED', published_at = ? WHERE post_id = ?", LocalDateTime.now().minusDays(1), postId);
        jdbc.update("INSERT INTO group_buy_post_revision (post_id, revision_no, kind, title, content, created_at, created_by) "
                + "VALUES (?, 1, 'SUBMITTED', '제목', '본문', ?, 1)", postId, LocalDateTime.now().minusDays(2));
        return postId;
    }

    private void report(Long postId) throws Exception {
        userPost("/v1/user/posts/" + postId + "/reports", Map.of("reasonCode", "MISLEADING_INFO")).andExpect(status().isNoContent());
    }

    private void hide(Long groupBuyId) throws Exception {
        send("/v1/admin/group-buys/" + groupBuyId + "/post/hide",
                Map.of("reasonCode", "DISCLOSURE_DAMAGED", "detail", "대가관계 표기를 넣어 주세요.")).andExpect(status().isOk());
    }

    private static List<Long> ids(JsonNode rows) {
        List<Long> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("postId").asLong()));
        return ids;
    }

    private JsonNode json(String url) throws Exception {
        return objectMapper.readTree(perform(url).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions perform(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, admin));
    }

    private ResultActions send(String url, Object body) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }
}
