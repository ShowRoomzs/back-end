package showroomz.domain.message.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.message.entity.OperatorBroadcast;

import java.util.Optional;

public interface OperatorBroadcastRepository extends JpaRepository<OperatorBroadcast, Long> {

    Optional<OperatorBroadcast> findByClientKey(String clientKey);
}
