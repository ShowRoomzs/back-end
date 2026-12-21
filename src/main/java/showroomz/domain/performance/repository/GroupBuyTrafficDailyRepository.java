package showroomz.domain.performance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.performance.entity.GroupBuyTrafficDaily;

import java.util.List;

public interface GroupBuyTrafficDailyRepository extends JpaRepository<GroupBuyTrafficDaily, Long> {

    List<GroupBuyTrafficDaily> findByGroupBuyIdOrderByStatDateAsc(Long groupBuyId);
}
