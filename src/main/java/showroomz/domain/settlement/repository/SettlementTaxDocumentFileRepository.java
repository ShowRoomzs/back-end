package showroomz.domain.settlement.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.settlement.entity.SettlementTaxDocumentFile;

import java.util.List;

public interface SettlementTaxDocumentFileRepository extends JpaRepository<SettlementTaxDocumentFile, Long> {

    /** 제출 이력 — 최근 순. */
    List<SettlementTaxDocumentFile> findByDocumentIdOrderByUploadedAtDescIdDesc(Long documentId);
}
