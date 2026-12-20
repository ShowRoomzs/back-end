package showroomz.domain.activitylog.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.activitylog.entity.ActivityLogRetentionState;

public interface ActivityLogRetentionStateRepository extends JpaRepository<ActivityLogRetentionState, String> {
}
