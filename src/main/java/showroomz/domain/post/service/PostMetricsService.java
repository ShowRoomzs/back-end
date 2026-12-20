package showroomz.domain.post.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.activitylog.service.ActivityLogFloor;
import showroomz.domain.member.creator.repository.CreatorFollowRepository;
import showroomz.domain.post.entity.PostDailyViewerSegment;
import showroomz.domain.post.repository.PostDailyMetricRepository;
import showroomz.domain.post.repository.PostDailyViewerSegmentRepository;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.post.repository.PostLikeRepository;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;
import showroomz.global.utils.Percent;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 게시물 지표 5종 — 노출 · 좋아요 · 좋아요율 · 쇼룸 방문 · 팔로우 (§24-7 · §54-3).
 *
 * <p>어드민 모니터링과 스튜디오 인사이트({@code PostInsightService})가 <b>이 한 곳</b>에서 지표를 낸다(정합 계획서 R5-1) — 두 화면의
 * 숫자가 코드로 같다. 누적 카운터({@code impression_count})는 쓰지 않는다 — 중지 · 삭제 시점으로 상한을 자르는 「동결」이 카운터로는 안 된다.
 *
 * <p>원본 로그(노출 · 쇼룸 방문)는 수집일 + 1년 뒤 지워진다(12-03new 수정요청 I-3). 그 경계({@link ActivityLogFloor}) 이전 구간은 일자별 집계
 * ({@code post_daily_metric})에서 읽는다(I-5) — 일 단위라 경계에 걸친 날은 하루 전체가 들어간다. 좋아요 · 팔로우는 원천이 지워지지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PostMetricsService {

    /** 전체 기간의 하한 — 서비스 개시 이전 */
    public static final LocalDateTime ALL_TIME_FROM = LocalDateTime.of(2000, 1, 1, 0, 0);

    private final PostImpressionRepository postImpressionRepository;
    private final PostLikeRepository postLikeRepository;
    private final ShowroomVisitRepository showroomVisitRepository;
    private final CreatorFollowRepository creatorFollowRepository;
    private final PostDailyMetricRepository dailyMetricRepository;
    private final PostDailyViewerSegmentRepository dailySegmentRepository;
    private final ActivityLogFloor activityLogFloor;

    /**
     * @param to 집계 상한(미포함) — 게시중이면 지금, 노출 중지면 조치 시각, 삭제면 삭제 시각
     */
    public PostMetrics measure(Long postId, LocalDateTime from, LocalDateTime to) {
        ActivityLogFloor.Split split = ActivityLogFloor.split(from, to, activityLogFloor.current());
        long impressions = 0;
        long visits = 0;
        if (split.hasRolled()) {
            Object[] rolled = dailyMetricRepository.sumInRange(postId, split.rolledFromDate(), split.rolledToDate()).get(0);
            impressions += ((Number) rolled[0]).longValue();
            visits += ((Number) rolled[2]).longValue();
        }
        if (split.rawFrom() != null) {
            impressions += postImpressionRepository.countByPostIdInPeriod(postId, split.rawFrom(), to);
            visits += showroomVisitRepository.countAttributedVisits(postId, split.rawFrom(), to);
        }
        long likes = postLikeRepository.countByPostIdInPeriod(postId, from, to);
        long follows = creatorFollowRepository.countAttributedFollows(postId, from, to);
        return new PostMetrics(impressions, likes, rateOf(likes, impressions), visits, follows);
    }

    /**
     * 인사이트 「본 사람」의 원본 / 집계 나눔(I-5) — 원본 구간은 호출자가 {@link RolledViewers#rawFrom()} 부터 원본 로그로 세고, 집계 구간의 인원은
     * 여기서 더한다. 집계는 날마다 따로 중복을 걸러 여러 날에 걸쳐 본 사람은 여러 번 세진다(1년 넘은 구간만 해당).
     */
    public RolledViewers rolledViewers(Long postId, LocalDateTime from, LocalDateTime to) {
        ActivityLogFloor.Split split = ActivityLogFloor.split(from, to, activityLogFloor.current());
        Map<String, Long> ages = new HashMap<>();
        Map<String, Long> genders = new HashMap<>();
        long viewers = 0;
        if (split.hasRolled()) {
            viewers = ((Number) dailyMetricRepository.sumInRange(postId, split.rolledFromDate(), split.rolledToDate())
                    .get(0)[1]).longValue();
            for (Object[] row : dailySegmentRepository.sumInRange(postId, split.rolledFromDate(), split.rolledToDate())) {
                Map<String, Long> target = row[0] == PostDailyViewerSegment.SegmentType.AGE ? ages : genders;
                target.merge((String) row[1], ((Number) row[2]).longValue(), Long::sum);
            }
        }
        return new RolledViewers(viewers, ages, genders, split.rawFrom());
    }

    /**
     * @param rawFrom 원본 구간 시작 — null 이면 원본 구간이 없다(전부 집계 구간)
     */
    public record RolledViewers(long viewers, Map<String, Long> ages, Map<String, Long> genders, LocalDateTime rawFrom) {
    }

    /** 좋아요율 — 소수 첫째 자리 반올림 백분율 · 노출 0이면 null(공용 {@link Percent} · 스튜디오 인사이트와 같은 숫자). */
    private static Double rateOf(long value, long total) {
        return Percent.oneDecimal(value, total);
    }

    public record PostMetrics(long impressions, long likes, Double likeRate, long showroomVisits, long follows) {
    }
}
