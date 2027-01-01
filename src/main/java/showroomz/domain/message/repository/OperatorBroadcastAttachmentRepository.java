package showroomz.domain.message.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.message.entity.OperatorBroadcastAttachment;

import java.time.LocalDateTime;
import java.util.List;

public interface OperatorBroadcastAttachmentRepository extends JpaRepository<OperatorBroadcastAttachment, Long> {

    List<OperatorBroadcastAttachment> findByBroadcastIdOrderBySortOrderAsc(Long broadcastId);

    /** 올리고 보내지 않은 첨부 — 정리 대상. */
    List<OperatorBroadcastAttachment> findByBroadcastIdIsNullAndCreatedAtBeforeOrderByIdAsc(LocalDateTime threshold, Pageable pageable);
}
