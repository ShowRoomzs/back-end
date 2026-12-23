package showroomz.domain.performance.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.performance.entity.GroupBuyTrafficSnapshot;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface GroupBuyTrafficSnapshotRepository extends JpaRepository<GroupBuyTrafficSnapshot, Long> {

    /**
     * 확정값을 저장할 공구(12-03new 수정요청 I-5) — 종결 상태이고 집계 기간(시작 ~ 실제 종결 · 없으면 종료 예정)이 끝났는데 아직 저장하지 않은 것.
     * 인플루언서를 함께 올린다(팔로워 타임라인).
     */
    @Query("SELECT g FROM GroupBuy g JOIN FETCH g.creator "
            + "WHERE g.status IN :statuses AND g.startAt IS NOT NULL AND COALESCE(g.endedAt, g.endAt) <= :now "
            + "AND NOT EXISTS (SELECT 1 FROM GroupBuyTrafficSnapshot s WHERE s.groupBuyId = g.id) ORDER BY g.id")
    List<GroupBuy> findClosedWithoutSnapshot(@Param("statuses") Collection<GroupBuyStatus> statuses,
                                             @Param("now") LocalDateTime now, Pageable pageable);

    /**
     * 확정값이 없는 공구 중 가장 이른 시작 — 이 시각 이전 원본 로그는 아직 그 공구의 성과에 필요해 지우지 않는다(I-3). 진행 중 · 종결 지연도 포함된다.
     */
    @Query("SELECT MIN(g.startAt) FROM GroupBuy g WHERE g.startAt IS NOT NULL AND g.startAt < :before "
            + "AND NOT EXISTS (SELECT 1 FROM GroupBuyTrafficSnapshot s WHERE s.groupBuyId = g.id)")
    LocalDateTime findEarliestStartWithoutSnapshot(@Param("before") LocalDateTime before);

    /**
     * 일별 · 시간대 확정값을 아직 나누지 않은 확정값(61 수정계획 8-2 백필) — 원본이 남아 있는 구간({@code windowFrom >= floor})에서 시작한 것만.
     */
    @Query("SELECT s FROM GroupBuyTrafficSnapshot s WHERE s.breakdownAt IS NULL AND s.windowFrom >= :floor ORDER BY s.groupBuyId")
    List<GroupBuyTrafficSnapshot> findWithoutBreakdown(@Param("floor") LocalDateTime floor, Pageable pageable);
}
