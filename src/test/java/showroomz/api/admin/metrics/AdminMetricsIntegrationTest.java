package showroomz.api.admin.metrics;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import showroomz.api.admin.metrics.service.AdminMetricsQueryService;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.member.creator.entity.CreatorFollow;
import showroomz.domain.member.creator.repository.CreatorFollowRepository;
import showroomz.domain.member.seller.entity.SellerApplication;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.post.entity.Post;
import showroomz.domain.post.entity.PostReport;
import showroomz.domain.post.repository.PostReportRepository;
import showroomz.domain.post.repository.PostRepository;
import showroomz.domain.post.type.PostReportReason;
import showroomz.support.BrandFixture;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 어드민 운영 지표(68 계획 3-12 · AI-15 · 16 · 39 · 40) — 숫자 18개 · 그래프 · 표. 지난 달(2026년 6 ~ 7월)에 자료를 놓아 실행하는 날에 기대지
 * 않는다.
 */
@DisplayName("어드민 운영 지표 — 숫자 18개 · 그래프 · 표")
class AdminMetricsIntegrationTest extends SettlementTestSupport {

    private static final String METRICS = "/v1/admin/metrics";
    private static final String JULY = "?periodType=MONTH&date=2026-07-15";

    @Autowired private AdminMetricsQueryService metricsQueryService;
    @Autowired private CreatorFollowRepository creatorFollowRepository;
    @Autowired private PostRepository postRepository;
    @Autowired private PostReportRepository postReportRepository;
    @Autowired private SellerApplicationRepository sellerApplicationRepository;

    /** 같은 구간은 10분 캐시한다 — 테스트마다 데이터가 다르므로 비운다. */
    @BeforeEach
    void clearMetricsCache() {
        ((Map<?, ?>) ReflectionTestUtils.getField(metricsQueryService, "cache")).clear();
    }

    @Test
    @DisplayName("기간 다섯 가지 × 숫자 18개 — 숫자 · 그래프(모든 단위) · 표가 전부 조회된다")
    void everythingIsReadable() throws Exception {
        purchase(creamVariant, 1);
        for (String period : List.of("", "?periodType=WEEK", "?periodType=QUARTER", "?periodType=YEAR",
                "?periodType=CUSTOM&from=2026-06-20&to=2026-07-20")) {
            JsonNode body = json(adminGet(METRICS + period).andExpect(status().isOk()));
            assertThat(body.get("metrics").findValuesAsText("key"))
                    .containsExactly(java.util.Arrays.stream(MetricKey.values()).map(Enum::name).toArray(String[]::new));
            String join = period.isEmpty() ? "?" : period + "&";
            for (MetricKey key : MetricKey.values()) {
                JsonNode chart = json(adminGet(METRICS + "/" + key + "/chart" + period).andExpect(status().isOk()));
                assertThat(chart.get("points")).as(key + period).isNotEmpty();
                for (JsonNode unit : chart.get("units")) {
                    adminGet(METRICS + "/" + key + "/chart" + join + "unit=" + unit.get("unit").asText()).andExpect(status().isOk());
                }
                assertThat(json(adminGet(METRICS + "/" + key + "/table" + period).andExpect(status().isOk())).get("columns"))
                        .as(key + period).isNotEmpty();
            }
        }
        adminGet(METRICS + "?periodType=CUSTOM&from=2026-07-02&to=2026-07-01").andExpect(status().isBadRequest());
        adminGet(METRICS + "/GMV/chart?periodType=YEAR&unit=DAY").andExpect(status().isBadRequest());
        adminGet(METRICS + "/GMV/table" + JULY + "&unit=DAY&bucket=2026-08-01").andExpect(status().isBadRequest());
        adminGet(METRICS + "/GMV/table" + JULY + "&unit=CUMULATIVE&bucket=2026-07-01").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("거래액 — 취소 포함 · 앞 달과의 차이 · 일별 막대의 합 = 기간 값 · 누적 · 막대 하나의 표는 앞 달 같은 날과 견준다")
    void sales() throws Exception {
        Purchase first = paidOn(purchase(creamVariant, 2), "2026-07-10T12:00");
        paidOn(purchase(serumVariant, 1), "2026-07-20T12:00");
        paidOn(purchase(creamVariant, 1), "2026-06-10T12:00");
        jdbc.update("UPDATE orders SET status = 'CANCELLED', cancelled_at = ? WHERE order_id = ?", LocalDateTime.now(), first.orderId());
        long july = CREAM_PRICE * 2L + SERUM_PRICE;

        JsonNode gmv = metric(JULY, "GMV");
        assertThat(gmv.at("/current/value").asLong()).isEqualTo(july);
        assertThat(gmv.at("/current/detail/expectedFee").asLong()).isEqualTo(july * 2 / 100);
        assertThat(gmv.at("/previous/value").asLong()).isEqualTo(CREAM_PRICE);
        assertThat(gmv.get("delta").asLong()).isEqualTo(july - CREAM_PRICE);
        assertThat(gmv.get("deltaKind").asText()).isEqualTo("GOOD");
        assertThat(gmv.get("groupLabel").asText()).isEqualTo("판매");
        assertThat(metric(JULY, "ORDERS").at("/current/value").asLong()).isEqualTo(2);

        JsonNode daily = json(adminGet(METRICS + "/GMV/chart" + JULY));
        assertThat(daily.get("unit").asText()).isEqualTo("DAY");
        assertThat(daily.get("points")).hasSize(31);
        assertThat(daily.get("previousPoints")).hasSize(30);
        assertThat(daily.at("/points/9/figure/value").asLong()).isEqualTo(CREAM_PRICE * 2L);
        assertThat(daily.at("/previousPoints/9/figure/value").asLong()).isEqualTo(CREAM_PRICE);
        double sum = 0;
        for (JsonNode point : daily.get("points")) {
            sum += point.at("/figure/value").asDouble();
        }
        assertThat(sum).isEqualTo(july);
        JsonNode cumulative = json(adminGet(METRICS + "/GMV/chart" + JULY + "&unit=CUMULATIVE"));
        assertThat(cumulative.at("/points/18/figure/value").asLong()).isEqualTo(CREAM_PRICE * 2L);
        assertThat(cumulative.at("/points/30/figure/value").asLong()).isEqualTo(july);

        JsonNode brands = json(adminGet(METRICS + "/GMV/table" + JULY + "&by=BRAND"));
        assertThat(texts(brands.get("columns"))).containsExactly("브랜드", "공구", "주문", "거래액", "반품·교환", "비율");
        assertThat(brands.at("/rows/0/targetId").asLong()).isEqualTo(brand.marketId());
        assertThat(texts(brands.at("/rows/0/cells"))).containsExactly("글로우랩", "1", "2", String.format("%,d", july), "0", "—");
        assertThat(brands.at("/rows/0/delta").asLong()).isEqualTo(july - CREAM_PRICE);
        JsonNode groupBuys = json(adminGet(METRICS + "/GMV/table" + JULY));
        assertThat(groupBuys.get("title").asText()).isEqualTo("공구별");
        assertThat(groupBuys.get("deltaColumn").isNull()).isTrue();

        JsonNode day = json(adminGet(METRICS + "/GMV/table" + JULY + "&by=CREATOR&unit=DAY&bucket=2026-07-10"));
        assertThat(day.get("from").asText()).isEqualTo("2026-07-10");
        assertThat(day.get("to").asText()).isEqualTo("2026-07-10");
        assertThat(day.at("/rows/0/delta").asLong()).isEqualTo(CREAM_PRICE);
        // 앞 기간에만 있던 줄도 0 으로 넣는다 — 08.10 은 결제가 없고 07.10 에는 있다
        JsonNode august = json(adminGet(METRICS + "/ORDERS/table?periodType=MONTH&date=2026-08-15&by=CREATOR&unit=DAY&bucket=2026-08-10"));
        assertThat(texts(august.at("/rows/0/cells")).subList(1, 4)).containsExactly("0", "0", "0");
        assertThat(august.at("/rows/0/delta").asLong()).isEqualTo(-1);
    }

    @Test
    @DisplayName("재구매율 · 재공구율 · 재계약률 — 기간의 마지막 날까지 두 번 이상. 기간을 길게 잡아도 낮아지지 않는다")
    void repeatedUntilEndOfPeriod() throws Exception {
        paidOn(purchase(creamVariant, 1), "2026-07-02T12:00");
        paidOn(purchase(serumVariant, 1), "2026-07-20T12:00");
        // 첫 구매도 기간 안이다 — 「기간 시작 전에도 했는가」로 세면 0% 였다
        assertThat(rate(metric(JULY, "REPURCHASE_RATE"))).isEqualTo("1/1");
        // 두 번째 구매 전날까지의 기간에서는 한 번뿐이다
        assertThat(rate(metric("?periodType=CUSTOM&from=2026-07-01&to=2026-07-19", "REPURCHASE_RATE"))).isEqualTo("0/1");
        assertThat(texts(json(adminGet(METRICS + "/REPURCHASE_RATE/table" + JULY)).at("/rows/1/cells")))
                .containsExactly("두 번 이상 구매", "1명");

        jdbc.update("UPDATE group_buy SET opened_at = ? WHERE group_buy_id = ?", at("2026-07-01T10:00"), groupBuy.getId());
        jdbc.update("UPDATE contract SET established_at = ?, concluded_at = ? WHERE contract_id = (SELECT contract_id FROM group_buy "
                + "WHERE group_buy_id = ?)", at("2026-07-01T09:00"), at("2026-08-01T09:00"), groupBuy.getId());
        clearMetricsCache();
        assertThat(rate(metric(JULY, "CREATOR_REGROUPBUY_RATE"))).isEqualTo("0/1");
        // 성립한 날(양측 서명)로 센다 — 공구 생성 처리일(8월)이 아니다
        assertThat(metric(JULY, "CONTRACTS_ESTABLISHED").at("/current/value").asLong()).isEqualTo(1);
        assertThat(rate(metric(JULY, "BRAND_RECONTRACT_RATE"))).isEqualTo("0/1");
        assertThat(texts(json(adminGet(METRICS + "/CONTRACTS_ESTABLISHED/table" + JULY)).at("/rows/0/cells")))
                .containsExactly("글로우랩", "1건", "1건");

        Long second = openNextGroupBuy(creator).getId();
        jdbc.update("UPDATE group_buy SET opened_at = ? WHERE group_buy_id = ?", at("2026-07-30T10:00"), second);
        jdbc.update("UPDATE contract SET established_at = ? WHERE contract_id = (SELECT contract_id FROM group_buy "
                + "WHERE group_buy_id = ?)", at("2026-07-29T10:00"), second);
        clearMetricsCache();
        assertThat(rate(metric(JULY, "CREATOR_REGROUPBUY_RATE"))).isEqualTo("1/1");
        assertThat(rate(metric(JULY, "BRAND_RECONTRACT_RATE"))).isEqualTo("1/1");
    }

    @Test
    @DisplayName("팔로워 구매율 — 결제하기 전에 팔로우한 소비자 ÷ 쇼룸 팔로워, 쇼룸별 표에 그 수를 함께 내린다")
    void followerConversion() throws Exception {
        paidOn(purchase(creamVariant, 1), "2026-07-10T12:00");
        follow(consumer);
        follow(createConsumer("fan-1", "팬하나"));
        follow(createConsumer("fan-2", "팬둘"));
        jdbc.update("UPDATE creator_follow SET created_at = ?", at("2026-07-01T00:00"));
        followEvent(consumer, at("2026-07-11T12:00")); // 결제한 뒤
        assertThat(rate(metric(JULY, "FOLLOWER_CONVERSION"))).isEqualTo("0/3");

        followEvent(consumer, at("2026-07-09T12:00"));
        clearMetricsCache();
        assertThat(rate(metric(JULY, "FOLLOWER_CONVERSION"))).isEqualTo("1/3");
        JsonNode table = json(adminGet(METRICS + "/FOLLOWER_CONVERSION/table" + JULY));
        assertThat(texts(table.get("columns"))).containsExactly("쇼룸", "팔로워", "구매 소비자", "그중 팔로워", "팔로워 구매율");
        assertThat(texts(table.at("/rows/0/cells")).subList(1, 5)).containsExactly("3", "1", "1", "33.3%");
        assertThat(table.at("/deltaColumn/unit").asText()).isEqualTo("%p");
    }

    @Test
    @DisplayName("반품·교환율 — 신청 ÷ 배송완료 · 브랜드 책임 반품 건수를 함께")
    void returnRate() throws Exception {
        OrderDeliveryGroup delivered = deliveredFrom(paidGroup(), LocalDateTime.now().minusHours(1));
        Long claimId = returnClaim(delivered, itemsOf(delivered).get(0), 1, ClaimReason.DAMAGED_OR_DEFECTIVE);
        jdbc.update("UPDATE order_delivery_group SET delivered_at = ?", at("2026-07-12T12:00"));
        jdbc.update("UPDATE order_claim SET requested_at = ? WHERE claim_id = ?", at("2026-07-13T12:00"), claimId);

        JsonNode metric = metric(JULY, "RETURN_EXCHANGE_RATE");
        assertThat(rate(metric)).isEqualTo("1/1");
        assertThat(metric.at("/current/detail/brandFaultReturns").asLong()).isEqualTo(1);
        // 이 달에 결제가 없던 공구도 줄이 있다 — 줄의 합이 위의 분자 · 분모와 맞는다
        assertThat(texts(json(adminGet(METRICS + "/RETURN_EXCHANGE_RATE/table" + JULY)).at("/rows/0/cells")).subList(2, 6))
                .containsExactly("0", "0", "1", "100.0%");
        // 주별로 나눈 값에도 분자 · 분모가 있다
        JsonNode week = json(adminGet(METRICS + "/RETURN_EXCHANGE_RATE/chart" + JULY)).at("/points/1/figure");
        assertThat(week.get("denominator").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("기한 안에 처리 — 11가지 할 일 · 1:1 문의 24시간 · 나머지 3영업일 · 다시 올린 계약은 판정마다 · 거둔 신청은 세지 않는다")
    void onTime() throws Exception {
        LocalDateTime monday = at("2026-07-06T09:00"); // 공휴일 없는 주
        answeredInquiry(monday, monday.plusHours(6));
        answeredInquiry(monday, monday.plusHours(30));
        approvedSellerApplication("july-brand", "칠월브랜드", monday, monday.plusDays(2));
        approvedCreatorApplication(createConsumer("july-creator", "칠월인플"), monday, monday.plusDays(7)); // 5영업일
        // 같은 게시물의 신고 둘을 한 번에 닫았다 — 한 건
        Post post = postRepository.save(Post.published(creatorRepository.findById(creator.getId()).orElseThrow(),
                "신고 검토된 게시물", new BigDecimal("0.8000"), monday.minusDays(1)));
        for (Users reporter : List.of(consumer, createConsumer("reporter", "신고한사람"))) {
            postReportRepository.save(new PostReport(post, userRepository.findById(reporter.getId()).orElseThrow(),
                    PostReportReason.MISLEADING_INFO, null, monday));
        }
        jdbc.update("UPDATE post_report SET handled_at = ?, handled_by = ?, status = 'DISMISSED'", monday.plusDays(1), operator.getId());
        // 계약 — 반려(1영업일) 뒤 다시 올려 승인(4영업일)
        contractEvent("REVIEW_REQUESTED", monday);
        contractEvent("REVIEW_REJECTED", monday.plusDays(1));
        contractEvent("REVIEW_REQUESTED", monday.plusDays(1).plusHours(1));
        contractEvent("REVIEW_APPROVED", monday.plusDays(7));
        withdrawal("CANCELED", monday, monday.plusDays(1));
        withdrawal("APPROVED", monday, monday.plusDays(1));

        JsonNode metric = metric(JULY, "ON_TIME_RATE");
        assertThat(rate(metric)).isEqualTo("5/8");
        JsonNode table = json(adminGet(METRICS + "/ON_TIME_RATE/table" + JULY));
        assertThat(texts(table.get("columns"))).containsExactly("처리할 일", "처리", "평균 걸린 시간", "기한 지나 처리");
        List<List<String>> rows = new ArrayList<>();
        table.get("rows").forEach(r -> rows.add(texts(r.get("cells"))));
        assertThat(rows).containsExactly(
                List.of("1:1 문의 답변", "2", "18.0시간", "1건"),
                List.of("신고 게시물 검토", "1", "1.0영업일", "없음"),
                List.of("입점 심사", "2", "3.5영업일", "1건"),
                List.of("계약 검토", "2", "2.5영업일", "1건"),
                List.of("탈퇴 승인", "1", "1.0영업일", "없음"));
    }

    @Test
    @DisplayName("신규 가입 — 가입 방법별 표에서 「그 외」는 0 이면 숨긴다 · 신규 입점 — 곳 · 명으로 나누고 판정하지 않는다")
    void signupsAndOnboarding() throws Exception {
        jdbc.update("UPDATE users SET created_at = ?", at("2026-05-01T00:00"));
        Users kakao = createConsumer("kakao-user", "카카오유저");
        jdbc.update("UPDATE users SET provider_type = 'KAKAO', created_at = ? WHERE user_id = ?", at("2026-07-03T10:00"), kakao.getId());
        JsonNode table = json(adminGet(METRICS + "/NEW_CONSUMERS/table" + JULY));
        assertThat(table.get("rows")).hasSize(3);
        assertThat(texts(table.at("/rows/0/cells"))).containsExactly("카카오", "1명", "100.0%");
        jdbc.update("UPDATE users SET provider_type = 'LOCAL' WHERE user_id = ?", kakao.getId());
        clearMetricsCache();
        assertThat(texts(json(adminGet(METRICS + "/NEW_CONSUMERS/table" + JULY)).at("/rows/3/cells")))
                .containsExactly("그 외", "1명", "100.0%");

        approvedSellerApplication("july-brand", "칠월브랜드", at("2026-07-01T10:00"), at("2026-07-03T10:00"));
        approvedCreatorApplication(kakao, at("2026-07-01T10:00"), at("2026-07-05T10:00"));
        clearMetricsCache();
        JsonNode onboarding = metric(JULY, "NEW_ONBOARDING");
        assertThat(onboarding.at("/current/detail/brands").asLong()).isEqualTo(1);
        assertThat(onboarding.at("/current/detail/creators").asLong()).isEqualTo(1);
        assertThat(onboarding.get("deltaKind").asText()).isEqualTo("NEUTRAL");
        assertThat(texts(json(adminGet(METRICS + "/NEW_ONBOARDING/table" + JULY)).at("/rows/1/cells")))
                .containsExactly("07.03", "칠월브랜드", "브랜드");
    }

    @Test
    @DisplayName("종료된 공구 — 판매한 공구를 판매 중 · 종료로 나누고, 물량 · ROI 는 종료된 공구만")
    void endedGroupBuys() throws Exception {
        paidOn(purchase(creamVariant, 2), "2026-07-10T12:00");
        jdbc.update("UPDATE group_buy SET status = 'ENDED', opened_at = ?, start_at = ?, end_at = ?, ended_at = ? WHERE group_buy_id = ?",
                at("2026-06-20T10:00"), at("2026-06-20T10:00"), at("2026-07-15T23:59"), at("2026-07-15T23:59"), groupBuy.getId());

        JsonNode run = metric(JULY, "GROUP_BUYS_RUN");
        assertThat(run.at("/current/value").asLong()).isEqualTo(1);
        assertThat(run.at("/current/detail/ended").asLong()).isEqualTo(1);
        assertThat(run.at("/previous/detail/selling").asLong()).isEqualTo(1);
        assertThat(rate(metric(JULY, "MIN_QUANTITY_RATE"))).startsWith("0/");
        assertThat(texts(json(adminGet(METRICS + "/GROUP_BUYS_RUN/table" + JULY)).at("/rows/0/cells")).subList(2, 5))
                .containsExactly("06.20 ~ 07.15", "종료", String.format("%,d", CREAM_PRICE * 2L));
        assertThat(json(adminGet(METRICS + "/BRAND_ROI/table" + JULY)).get("rows")).hasSize(1);
    }

    // ------------------------------------------------------------------ 읽기

    private JsonNode metric(String period, String key) throws Exception {
        for (JsonNode metric : json(adminGet(METRICS + period).andExpect(status().isOk())).get("metrics")) {
            if (key.equals(metric.get("key").asText())) {
                return metric;
            }
        }
        throw new AssertionError(key);
    }

    private static String rate(JsonNode metric) {
        return metric.at("/current/numerator").asText() + "/" + metric.at("/current/denominator").asText();
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(n -> texts.add(n.asText()));
        return texts;
    }

    private static LocalDateTime at(String dateTime) {
        return LocalDateTime.parse(dateTime);
    }

    // ------------------------------------------------------------------ 자료

    private Purchase paidOn(Purchase purchase, String paidAt) {
        jdbc.update("UPDATE orders SET paid_at = ? WHERE order_id = ?", at(paidAt), purchase.orderId());
        return purchase;
    }

    private void contractEvent(String type, LocalDateTime at) {
        jdbc.update("INSERT INTO contract_history (contract_id, event_type, actor_type, occurred_at) "
                + "SELECT contract_id, ?, 'ADMIN', ? FROM group_buy WHERE group_buy_id = ?", type, at, groupBuy.getId());
    }

    private void withdrawal(String status, LocalDateTime requestedAt, LocalDateTime processedAt) {
        jdbc.update("INSERT INTO brand_withdrawal_request (market_id, status, requested_at, requester_name, processed_at) "
                + "VALUES (?, ?, ?, '담당자', ?)", brand.marketId(), status, requestedAt, processedAt);
    }

    /** 입점 승인된 브랜드 신청 — 신청 화면이 만드는 행에 상태 · 신청 · 처리 시각만 옮긴다. */
    private void approvedSellerApplication(String account, String marketName, LocalDateTime createdAt, LocalDateTime processedAt) {
        BrandFixture.Brand applicant = fixture.createBrand(account + "@showroomz.test", marketName);
        SellerApplication application = sellerApplicationRepository.save(
                SellerApplication.createFrom(applicant.seller(), marketName, "02-1234-5678"));
        jdbc.update("UPDATE seller_application SET status = 'APPROVED', created_at = ?, processed_at = ? "
                + "WHERE seller_application_id = ?", createdAt, processedAt, application.getId());
    }

    private void approvedCreatorApplication(Users applicant, LocalDateTime createdAt, LocalDateTime processedAt) {
        String accountId = applicant.getUsername();
        jdbc.update("INSERT INTO CREATOR_APPLICATION (USER_ID, SNS_TYPE, CHANNEL_URL, ACCOUNT_ID, STATUS, PROCESSED_AT, "
                        + "created_at, modified_at) VALUES (?, 'INSTAGRAM', ?, ?, 'APPROVED', ?, ?, ?)", applicant.getId(),
                "https://instagram.com/" + accountId, accountId, processedAt, createdAt, processedAt);
    }

    private void followEvent(Users user, LocalDateTime at) {
        jdbc.update("INSERT INTO creator_follow_event (creator_id, user_id, event_type, occurred_at) VALUES (?, ?, 'FOLLOW', ?)",
                creator.getId(), user.getId(), at);
    }

    private void follow(Users user) {
        transactionTemplate.executeWithoutResult(tx -> creatorFollowRepository.save(new CreatorFollow(
                userRepository.findById(user.getId()).orElseThrow(), creatorRepository.findById(creator.getId()).orElseThrow())));
    }

    private void answeredInquiry(LocalDateTime createdAt, LocalDateTime answeredAt) {
        jdbc.update("INSERT INTO one_to_one_inquiry (user_id, type, content, status, answer_content, answered_at, created_at, "
                        + "modified_at) VALUES (?, 'DELIVERY', '배송 문의', 'ANSWERED', '안내드렸습니다', ?, ?, ?)",
                consumer.getId(), answeredAt, createdAt, answeredAt);
    }
}
