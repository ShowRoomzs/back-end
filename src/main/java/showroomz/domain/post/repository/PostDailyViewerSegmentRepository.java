package showroomz.domain.post.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.post.entity.PostDailyViewerSegment;

import java.time.LocalDate;
import java.util.List;

public interface PostDailyViewerSegmentRepository extends JpaRepository<PostDailyViewerSegment, Long> {

    /** [구분, 라벨, 인원 합] — {@code fromDate} 이상 {@code toDate} 미만. */
    @Query("SELECT s.segmentType, s.label, SUM(s.viewerCount) FROM PostDailyViewerSegment s "
            + "WHERE s.postId = :postId AND s.metricDate >= :fromDate AND s.metricDate < :toDate GROUP BY s.segmentType, s.label")
    List<Object[]> sumInRange(@Param("postId") Long postId, @Param("fromDate") LocalDate fromDate,
                              @Param("toDate") LocalDate toDate);

    @Modifying
    @Query("DELETE FROM PostDailyViewerSegment s WHERE s.metricDate = :date")
    int deleteByDate(@Param("date") LocalDate date);

    @Modifying
    @Query("DELETE FROM PostDailyViewerSegment s WHERE s.postId = :postId")
    void deleteAllByPostId(@Param("postId") Long postId);
}
