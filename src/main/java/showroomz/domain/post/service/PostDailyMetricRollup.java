package showroomz.domain.post.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.creator.showroom.service.Demographics;
import showroomz.domain.post.entity.PostDailyMetric;
import showroomz.domain.post.entity.PostDailyViewerSegment;
import showroomz.domain.post.entity.PostDailyViewerSegment.SegmentType;
import showroomz.domain.post.repository.PostDailyMetricRepository;
import showroomz.domain.post.repository.PostDailyViewerSegmentRepository;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * 게시물 일자별 집계(12-03new 수정요청 I-5) — 원본 로그를 지우기 전에 하루치의 노출 · 고유 조회자 · 귀속 쇼룸 방문 · 연령/성별 조회자를 옮긴다.
 * 같은 날을 다시 돌리면 그날 행을 지우고 새로 쓴다. 연령 · 성별 라벨은 인사이트 화면({@link Demographics})과 같고 연령은 집계일 기준이다.
 * 회원 ID · 방문자 식별값은 남기지 않는다.
 */
@Component
@RequiredArgsConstructor
public class PostDailyMetricRollup {

    private final PostImpressionRepository impressionRepository;
    private final ShowroomVisitRepository visitRepository;
    private final PostDailyMetricRepository metricRepository;
    private final PostDailyViewerSegmentRepository segmentRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public int rollUp(LocalDate day) {
        LocalDateTime from = day.atStartOfDay();
        LocalDateTime to = from.plusDays(1);
        metricRepository.deleteByDate(day);
        segmentRepository.deleteByDate(day);

        Map<Long, long[]> metrics = new HashMap<>(); // postId → [노출, 조회자, 귀속 방문]
        for (Object[] row : impressionRepository.countByPostInRange(from, to)) {
            long[] m = metrics.computeIfAbsent((Long) row[0], k -> new long[3]);
            m[0] = ((Number) row[1]).longValue();
            m[1] = ((Number) row[2]).longValue();
        }
        for (Object[] row : visitRepository.countAttributedByPostInRange(from, to)) {
            metrics.computeIfAbsent((Long) row[0], k -> new long[3])[2] = ((Number) row[1]).longValue();
        }
        for (Long postId : new TreeSet<>(metrics.keySet())) {
            long[] m = metrics.get(postId);
            metricRepository.save(new PostDailyMetric(postId, day, m[0], m[1], m[2]));
        }

        Map<Long, Map<String, Long>> ages = new HashMap<>();
        Map<Long, Map<String, Long>> genders = new HashMap<>();
        List<Object[]> viewers = impressionRepository.findViewerDemographicsInRange(from, to);
        for (Object[] row : viewers) {
            Long postId = (Long) row[0];
            ages.computeIfAbsent(postId, k -> new HashMap<>())
                    .merge(Demographics.ageGroupOf((String) row[3], day), 1L, Long::sum);
            genders.computeIfAbsent(postId, k -> new HashMap<>())
                    .merge(Demographics.genderLabelOf((String) row[2]), 1L, Long::sum);
        }
        saveSegments(day, SegmentType.AGE, ages);
        saveSegments(day, SegmentType.GENDER, genders);
        return metrics.size();
    }

    private void saveSegments(LocalDate day, SegmentType type, Map<Long, Map<String, Long>> counts) {
        counts.forEach((postId, byLabel) -> byLabel.forEach((label, count) ->
                segmentRepository.save(new PostDailyViewerSegment(postId, day, type, label, count))));
    }
}
