package showroomz.domain.post.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.post.entity.PostDailyMetric;

import java.time.LocalDate;
import java.util.List;

public interface PostDailyMetricRepository extends JpaRepository<PostDailyMetric, Long> {

    /** [노출 합, 조회자 합, 귀속 방문 합] — {@code fromDate} 이상 {@code toDate} 미만. 행이 없으면 0. */
    @Query("SELECT COALESCE(SUM(m.impressionCount), 0), COALESCE(SUM(m.viewerCount), 0), COALESCE(SUM(m.attributedVisitCount), 0) "
            + "FROM PostDailyMetric m WHERE m.postId = :postId AND m.metricDate >= :fromDate AND m.metricDate < :toDate")
    List<Object[]> sumInRange(@Param("postId") Long postId, @Param("fromDate") LocalDate fromDate,
                              @Param("toDate") LocalDate toDate);

    @Modifying
    @Query("DELETE FROM PostDailyMetric m WHERE m.metricDate = :date")
    int deleteByDate(@Param("date") LocalDate date);

    @Modifying
    @Query("DELETE FROM PostDailyMetric m WHERE m.postId = :postId")
    void deleteAllByPostId(@Param("postId") Long postId);
}
