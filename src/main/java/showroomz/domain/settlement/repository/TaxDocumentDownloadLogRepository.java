package showroomz.domain.settlement.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.settlement.entity.TaxDocumentDownloadLog;

public interface TaxDocumentDownloadLogRepository extends JpaRepository<TaxDocumentDownloadLog, Long> {
}
