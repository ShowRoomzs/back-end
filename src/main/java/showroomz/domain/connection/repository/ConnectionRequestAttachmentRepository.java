package showroomz.domain.connection.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.type.ConnectionRequestAttachmentStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface ConnectionRequestAttachmentRepository extends JpaRepository<ConnectionRequestAttachment, Long> {

    List<ConnectionRequestAttachment> findByRequest_IdOrderBySortOrderAsc(Long requestId);

    List<ConnectionRequestAttachment> findByRequest_IdInOrderBySortOrderAsc(Collection<Long> requestIds);

    /** 정리 대상(61 설계서 12-2) — 요청에 붙지 않은 채 기준 시각보다 오래된 행. id 커서로 앞으로만 진행한다. */
    @Query("SELECT a FROM ConnectionRequestAttachment a WHERE a.request IS NULL AND a.status IN :statuses " +
           "AND a.createdAt < :threshold AND a.id > :afterId ORDER BY a.id ASC")
    List<ConnectionRequestAttachment> findOrphanCandidates(
            @Param("statuses") Collection<ConnectionRequestAttachmentStatus> statuses,
            @Param("threshold") LocalDateTime threshold,
            @Param("afterId") Long afterId,
            Pageable pageable);
}
