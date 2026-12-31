package showroomz.domain.showroom.repository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.showroom.entity.ShowroomVisit;

import java.time.LocalDateTime;
import java.util.List;

public interface ShowroomVisitRepository extends JpaRepository<ShowroomVisit, Long> {

    /** §22-4 30분 세션 판정 — 직전 세션 안에 이미 들어온 방문자면 순방문을 새로 세지 않는다. */
    boolean existsByCreator_IdAndVisitorKeyAndVisitedAtAfter(Long creatorId, String visitorKey, LocalDateTime since);

    /** 순방문 — 방문 횟수(적재 시점에 세션 중복을 걸렀으므로 행 수가 곧 순방문이다). */
    @Query("SELECT COUNT(v) FROM ShowroomVisit v " +
           "WHERE v.creator.id = :creatorId AND v.visitedAt >= :from AND v.visitedAt < :to")
    long countVisits(@Param("creatorId") Long creatorId,
                     @Param("from") LocalDateTime from,
                     @Param("to") LocalDateTime to);

    /** 방문자 수 — 중복 제거한 사람 수. 팔로우 전환율의 분모다(횟수가 아니라 사람 기준). */
    @Query("SELECT COUNT(DISTINCT v.visitorKey) FROM ShowroomVisit v " +
           "WHERE v.creator.id = :creatorId AND v.visitedAt >= :from AND v.visitedAt < :to")
    long countVisitors(@Param("creatorId") Long creatorId,
                       @Param("from") LocalDateTime from,
                       @Param("to") LocalDateTime to);

    /** 유입 경로 — {소스, 방문 횟수} 행. */
    @Query("SELECT v.source, COUNT(v) FROM ShowroomVisit v " +
           "WHERE v.creator.id = :creatorId AND v.visitedAt >= :from AND v.visitedAt < :to " +
           "GROUP BY v.source")
    List<Object[]> countVisitsBySource(@Param("creatorId") Long creatorId,
                                       @Param("from") LocalDateTime from,
                                       @Param("to") LocalDateTime to);

    /**
     * §22-4 팔로워 행동 — 기간 내 방문한 <b>팔로워 1인당 방문 횟수</b> 목록.
     * 행 수 = 방문한 팔로워 수, 합 = 팔로워 방문 횟수, 2 이상인 행 수 = 재방문한 팔로워 수라서
     * 평균 방문 횟수·재방문율·방문자 중 팔로워 비중을 이 목록 하나로 모두 계산한다(개인 식별자는 꺼내지 않는다).
     */
    @Query("SELECT COUNT(v) FROM ShowroomVisit v " +
           "WHERE v.creator.id = :creatorId AND v.visitedAt >= :from AND v.visitedAt < :to " +
           "AND v.user.id IN (SELECT cf.user.id FROM CreatorFollow cf WHERE cf.creator.id = :creatorId) " +
           "GROUP BY v.user.id")
    List<Long> countVisitsPerFollower(@Param("creatorId") Long creatorId,
                                      @Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to);

    /** §24-7 ② 행동 — 이 게시물에 귀속된 쇼룸 방문. 귀속은 적재 시점에 이미 정해져 있다. */
    @Query("SELECT COUNT(v) FROM ShowroomVisit v " +
           "WHERE v.attributedPostId = :postId AND v.visitedAt >= :from AND v.visitedAt < :to")
    long countAttributedVisits(@Param("postId") Long postId,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to);

    /**
     * 성과 유입(48 파트너 설계서 0-8 · 47 공통 결정 #4 · #8) — 공구 기간 방문 [visitor_key, user_id, source, visited_at] 시각순.
     * 방문(명) · 사람당 첫 방문 소스 · 방문 시각 팔로워 판정은 호출자가 이 행에서 낸다.
     */
    @Query("SELECT v.visitorKey, u.id, v.source, v.visitedAt FROM ShowroomVisit v LEFT JOIN v.user u " +
           "WHERE v.creator.id = :creatorId AND v.visitedAt >= :from AND v.visitedAt < :to " +
           "ORDER BY v.visitedAt ASC, v.id ASC")
    List<Object[]> findVisitsInWindow(@Param("creatorId") Long creatorId,
                                      @Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to);

    /** 일자별 집계(12-03new 수정요청 I-5) — 기간 내 [귀속 게시물 id, 방문(회)]. */
    @Query("SELECT v.attributedPostId, COUNT(v) FROM ShowroomVisit v " +
           "WHERE v.attributedPostId IS NOT NULL AND v.visitedAt >= :from AND v.visitedAt < :to GROUP BY v.attributedPostId")
    List<Object[]> countAttributedByPostInRange(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 쇼룸 현황 「방문 많은 시간대」(1226 AK-13) — [방문 날짜, 시, 방문 수]. 서버 시각 기준이라 호출하는 쪽이 한국 시각으로 옮긴다. */
    @Query("SELECT CAST(v.visitedAt AS LocalDate), EXTRACT(HOUR FROM v.visitedAt), COUNT(v) FROM ShowroomVisit v "
            + "WHERE v.creator.id = :creatorId AND v.visitedAt >= :from AND v.visitedAt < :to "
            + "GROUP BY CAST(v.visitedAt AS LocalDate), EXTRACT(HOUR FROM v.visitedAt)")
    List<Object[]> countVisitsByDateAndHour(@Param("creatorId") Long creatorId, @Param("from") LocalDateTime from,
                                            @Param("to") LocalDateTime to);

    @Query("SELECT MIN(v.visitedAt) FROM ShowroomVisit v")
    LocalDateTime findEarliestVisitedAt();

    /** 보관 기간 경과분 삭제(I-3 · 처리방침 「쇼룸 방문 기록 1년」). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ShowroomVisit v WHERE v.visitedAt < :threshold")
    int deleteOlderThan(@Param("threshold") LocalDateTime threshold);
}
