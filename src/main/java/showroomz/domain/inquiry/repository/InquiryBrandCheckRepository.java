package showroomz.domain.inquiry.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.inquiry.entity.InquiryBrandCheck;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InquiryBrandCheckRepository extends JpaRepository<InquiryBrandCheck, Long> {

    boolean existsByInquiryId(Long inquiryId);

    Optional<InquiryBrandCheck> findByInquiryId(Long inquiryId);

    List<InquiryBrandCheck> findByInquiryIdIn(Collection<Long> inquiryIds);

    /** 브랜드의 답과 운영자의 답변이 겹쳐도 하나만 남게 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM InquiryBrandCheck c WHERE c.id = :id")
    Optional<InquiryBrandCheck> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM InquiryBrandCheck c WHERE c.inquiryId = :inquiryId")
    Optional<InquiryBrandCheck> findByInquiryIdForUpdate(@Param("inquiryId") Long inquiryId);
}
