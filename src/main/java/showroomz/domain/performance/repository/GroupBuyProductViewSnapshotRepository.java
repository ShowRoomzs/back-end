package showroomz.domain.performance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.performance.entity.GroupBuyProductViewSnapshot;

import java.util.List;

public interface GroupBuyProductViewSnapshotRepository extends JpaRepository<GroupBuyProductViewSnapshot, Long> {

    List<GroupBuyProductViewSnapshot> findAllByGroupBuyId(Long groupBuyId);
}
