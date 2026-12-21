package showroomz.domain.activitylog;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.activitylog.service.ActivityLogFloor;
import showroomz.domain.activitylog.service.ActivityLogRetentionService;
import showroomz.domain.groupbuy.type.GroupBuyPostReviewStatus;
import showroomz.domain.performance.service.GroupBuyTrafficSnapshotService;
import showroomz.domain.post.entity.PostImpression;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.post.service.PostMetricsService;
import showroomz.domain.product.entity.ProductDetailView;
import showroomz.domain.product.repository.ProductDetailViewRepository;
import showroomz.domain.product.type.ProductDetailViewSource;
import showroomz.domain.showroom.entity.ShowroomVisit;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;
import showroomz.domain.showroom.type.ShowroomVisitSource;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 활동 로그 1년 보관(12-03new 수정요청 I-3 · I-5) — 수집일 + 1년 지난 노출 · 방문 · 상품 조회 원본을 지우기 전에 게시물 일자별 집계를 남기고,
 * 지운 뒤에도 게시물 지표(전체 기간)가 같다. 확정값이 없는 공구가 그 전에 시작했으면 그 공구 시작 전까지만 지운다.
 */
@DisplayName("활동 로그 1년 보관 — 일자별 집계 → 원본 삭제 · 지표 불변 · 확정값 없는 공구 보호")
class ActivityLogRetentionIntegrationTest extends SettlementTestSupport {

    @Autowired private ActivityLogRetentionService retentionService;
    @Autowired private ActivityLogFloor activityLogFloor;
    @Autowired private PostMetricsService postMetricsService;
    @Autowired private GroupBuyTrafficSnapshotService trafficSnapshotService;
    @Autowired private PostImpressionRepository postImpressionRepository;
    @Autowired private ShowroomVisitRepository showroomVisitRepository;
    @Autowired private ProductDetailViewRepository productDetailViewRepository;

    private LocalDateTime now;
    private LocalDate day1;
    private Long postId;

    @BeforeEach
    void seedLogs() {
        now = LocalDateTime.now().withNano(0);
        day1 = now.minusYears(1).toLocalDate().minusDays(3);
        LocalDate day2 = day1.plusDays(1);
        postId = seedPost(groupBuy.getId(), GroupBuyPostReviewStatus.APPROVED, false).getPostId();

        impression("d:a", day1.atTime(10, 0));
        impression("d:a", day1.atTime(11, 0));
        impression("d:b", day1.atTime(12, 0));
        impression("d:a", day2.atTime(9, 0));
        impression("d:c", now.minusDays(1));                       // 1년 안 — 남는다
        visit("d:a", day1.atTime(13, 0));
        visit("d:c", now.minusDays(1));
        productView("d:a", day1.atTime(14, 0));
        productView("d:c", now.minusDays(1));
    }

    @Test
    @DisplayName("1년 넘은 날을 하루씩 집계하고 원본을 지운다 — 전체 기간 노출 · 귀속 방문은 그대로 · 다시 돌려도 바뀌지 않는다")
    void rollsUpThenPurges() {
        PostMetricsService.PostMetrics before = postMetricsService.measure(postId, PostMetricsService.ALL_TIME_FROM, now);
        assertThat(before.impressions()).isEqualTo(5);
        assertThat(before.showroomVisits()).isEqualTo(2);

        ActivityLogRetentionService.Result result = retentionService.run(now);

        LocalDateTime target = now.minusYears(1).toLocalDate().atStartOfDay();
        assertThat(result.days()).isEqualTo(3);
        assertThat(result.rawFloor()).isEqualTo(target);
        assertThat(activityLogFloor.current()).isEqualTo(target);
        assertThat(count("post_impression")).isEqualTo(1);
        assertThat(count("SHOWROOM_VISIT")).isEqualTo(1);
        assertThat(count("product_detail_view")).isEqualTo(1);

        assertThat(jdbc.queryForMap("SELECT impression_count, viewer_count, attributed_visit_count FROM post_daily_metric "
                + "WHERE post_id = ? AND metric_date = ?", postId, day1))
                .containsEntry("IMPRESSION_COUNT", 3L).containsEntry("VIEWER_COUNT", 2L)
                .containsEntry("ATTRIBUTED_VISIT_COUNT", 1L);
        assertThat(jdbc.queryForObject("SELECT viewer_count FROM post_daily_viewer_segment WHERE post_id = ? "
                + "AND metric_date = ? AND segment_type = 'GENDER' AND label = '미확인'", Long.class, postId, day1))
                .isEqualTo(2L);

        PostMetricsService.PostMetrics after = postMetricsService.measure(postId, PostMetricsService.ALL_TIME_FROM, now);
        assertThat(after.impressions()).isEqualTo(5);
        assertThat(after.showroomVisits()).isEqualTo(2);
        PostMetricsService.RolledViewers rolled = postMetricsService.rolledViewers(postId, PostMetricsService.ALL_TIME_FROM, now);
        assertThat(rolled.viewers()).isEqualTo(3);                 // 날마다 중복 제거 — 2 + 1
        assertThat(rolled.rawFrom()).isEqualTo(target);

        ActivityLogRetentionService.Result again = retentionService.run(now);
        assertThat(again.days()).isZero();
        assertThat(postMetricsService.measure(postId, PostMetricsService.ALL_TIME_FROM, now).impressions()).isEqualTo(5);
    }

    @Test
    @DisplayName("확정값이 없는 공구가 1년 넘게 전에 시작했으면(진행 중) 그 공구의 로그를 지우지 않는다")
    void keepsLogsOfGroupBuyWithoutSnapshot() {
        jdbc.update("UPDATE group_buy SET status = 'IN_PROGRESS', start_at = ?, end_at = ?, ended_at = NULL WHERE group_buy_id = ?",
                day1.minusDays(10).atStartOfDay(), now.plusDays(3), groupBuy.getId());

        ActivityLogRetentionService.Result result = retentionService.run(now);

        assertThat(result.days()).isZero();
        assertThat(activityLogFloor.current()).isNull();
        assertThat(count("post_impression")).isEqualTo(5);
        assertThat(count("SHOWROOM_VISIT")).isEqualTo(2);
    }

    @Test
    @DisplayName("61 수정계획 8-2 — 확정값을 저장할 때 일별 · 시간대(KST)로도 남기고, 이 기능 전 확정값은 원본이 남은 동안 백필한다")
    void keepsDailyAndHourlyTraffic() {
        jdbc.update("UPDATE group_buy SET status = 'ENDED', start_at = ?, end_at = ?, ended_at = NULL WHERE group_buy_id = ?",
                day1.atStartOfDay(), day1.plusDays(2).atStartOfDay(), groupBuy.getId());
        assertThat(trafficSnapshotService.captureClosed(now)).isEqualTo(1);
        assertBreakdown();

        // 배포 전 확정값처럼 되돌린다 — 원본이 남아 있으면 백필, 원본이 지워진 구간에서 시작했으면 건너뛴다.
        jdbc.update("DELETE FROM group_buy_traffic_daily");
        jdbc.update("DELETE FROM group_buy_traffic_hourly");
        jdbc.update("UPDATE group_buy_traffic_snapshot SET breakdown_at = NULL");
        assertThat(trafficSnapshotService.backfillBreakdown(day1.plusDays(1).atStartOfDay(), now)).isZero();
        assertThat(trafficSnapshotService.backfillBreakdown(day1.atStartOfDay(), now)).isEqualTo(1);
        assertBreakdown();
        assertThat(trafficSnapshotService.backfillBreakdown(day1.atStartOfDay(), now)).isZero();
    }

    /** 시드: 노출 day1 10 · 11 · 12시(조회자 a · b) + day2 9시 · 방문 day1 13시 · 상품 조회 day1 14시(서버 시각). */
    private void assertBreakdown() {
        LocalDateTime[] impressions = {day1.atTime(10, 0), day1.atTime(11, 0), day1.atTime(12, 0), day1.plusDays(1).atTime(9, 0)};
        java.util.Map<LocalDate, Long> perDay = new java.util.TreeMap<>();
        for (LocalDateTime at : impressions) {
            perDay.merge(KstDates.toKstDate(at), 1L, Long::sum);
        }
        for (java.util.Map.Entry<LocalDate, Long> e : perDay.entrySet()) {
            assertThat(jdbc.queryForObject("SELECT post_impression_count FROM group_buy_traffic_daily WHERE group_buy_id = ? "
                    + "AND stat_date = ?", Long.class, groupBuy.getId(), e.getKey())).isEqualTo(e.getValue());
        }
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(post_impression_count), 0) FROM group_buy_traffic_hourly "
                + "WHERE group_buy_id = ?", Long.class, groupBuy.getId())).isEqualTo(4L);
        LocalDateTime visit = KstDates.toKst(day1.atTime(13, 0));
        assertThat(jdbc.queryForObject("SELECT visit_count FROM group_buy_traffic_hourly WHERE group_buy_id = ? "
                + "AND stat_date = ? AND stat_hour = ?", Long.class, groupBuy.getId(), visit.toLocalDate(), visit.getHour()))
                .isEqualTo(1L);
        LocalDateTime view = KstDates.toKst(day1.atTime(14, 0));
        assertThat(jdbc.queryForObject("SELECT product_view_count FROM group_buy_traffic_hourly WHERE group_buy_id = ? "
                + "AND stat_date = ? AND stat_hour = ?", Long.class, groupBuy.getId(), view.toLocalDate(), view.getHour()))
                .isEqualTo(1L);
        LocalDate firstDay = KstDates.toKstDate(day1.atTime(10, 0));
        if (firstDay.equals(KstDates.toKstDate(day1.atTime(12, 0)))) {
            assertThat(jdbc.queryForObject("SELECT post_viewer_count FROM group_buy_traffic_daily WHERE group_buy_id = ? "
                    + "AND stat_date = ?", Long.class, groupBuy.getId(), firstDay)).isEqualTo(2L);   // a 두 번 · b — 그날 고유 2명
        }
    }

    // ------------------------------------------------------------------ 시드

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    private void impression(String viewerKey, LocalDateTime at) {
        inTransaction(() -> postImpressionRepository.save(new PostImpression(
                postRepository.findById(postId).orElseThrow(), creator.getId(), null, viewerKey, at)));
    }

    private void visit(String visitorKey, LocalDateTime at) {
        inTransaction(() -> {
            ShowroomVisit visit = new ShowroomVisit(creatorRepository.findById(creator.getId()).orElseThrow(), null,
                    visitorKey, ShowroomVisitSource.GROUP_BUY_POST, at);
            visit.attributeTo(postId);
            return showroomVisitRepository.save(visit);
        });
    }

    private void productView(String viewerKey, LocalDateTime at) {
        inTransaction(() -> productDetailViewRepository.save(new ProductDetailView(cream.getProductId(), groupBuy.getId(),
                creator.getId(), null, viewerKey, ProductDetailViewSource.POST, postId, at)));
    }
}
