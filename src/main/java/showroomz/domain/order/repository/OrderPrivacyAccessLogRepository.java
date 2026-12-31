package showroomz.domain.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.order.entity.OrderPrivacyAccessLog;

import java.util.List;
import java.util.Optional;

public interface OrderPrivacyAccessLogRepository extends JpaRepository<OrderPrivacyAccessLog, Long> {

    Optional<OrderPrivacyAccessLog> findFirstByOrderIdAndOperatorIdOrderByAccessedAtDescIdDesc(Long orderId, Long operatorId);

    /** 처리 이력 — 누가 언제 왜 열었는지. */
    List<OrderPrivacyAccessLog> findByOrderIdOrderByAccessedAtAscIdAsc(Long orderId);
}
