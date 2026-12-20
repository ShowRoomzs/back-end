package showroomz.domain.history.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.history.entity.LoginHistory;

import java.time.LocalDateTime;
import java.util.List;

public interface LoginHistoryRepository extends JpaRepository<LoginHistory, Long>, LoginHistoryRepositoryCustom {

    // 국가와 도시를 함께 조회 (중복 제거)
    // 결과는 Object[] 형태: [0]=country, [1]=city
    @Query("SELECT DISTINCT h.country, h.city FROM LoginHistory h " +
           "WHERE h.country IS NOT NULL AND h.city IS NOT NULL " +
           "ORDER BY h.country, h.city")
    List<Object[]> findDistinctLocations();

    /** 보관 기간 경과분 삭제(12-03new 수정요청 I-1 · 처리방침 「로그인 기록 3개월」). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM LoginHistory h WHERE h.loginAt < :threshold")
    int deleteOlderThan(@Param("threshold") LocalDateTime threshold);
}
