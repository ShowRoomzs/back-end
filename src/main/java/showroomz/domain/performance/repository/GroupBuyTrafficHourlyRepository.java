package showroomz.domain.performance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.performance.entity.GroupBuyTrafficHourly;

import java.util.List;

public interface GroupBuyTrafficHourlyRepository extends JpaRepository<GroupBuyTrafficHourly, Long> {

    List<GroupBuyTrafficHourly> findByGroupBuyIdOrderByStatDateAscStatHourAsc(Long groupBuyId);
}
