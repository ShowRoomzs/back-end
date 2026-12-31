package showroomz.domain.settlement.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.settlement.entity.SettlementPrivacyAccessLog;

public interface SettlementPrivacyAccessLogRepository extends JpaRepository<SettlementPrivacyAccessLog, Long> {

    Optional<SettlementPrivacyAccessLog> findFirstBySettlementIdAndOperatorIdOrderByAccessedAtDescIdDesc(Long settlementId,
                                                                                                        Long operatorId);
}
