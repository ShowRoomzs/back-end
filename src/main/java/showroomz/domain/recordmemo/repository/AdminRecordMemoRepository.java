package showroomz.domain.recordmemo.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.recordmemo.entity.AdminRecordMemo;
import showroomz.domain.recordmemo.type.RecordMemoTarget;

import java.util.Collection;
import java.util.List;

public interface AdminRecordMemoRepository extends JpaRepository<AdminRecordMemo, Long> {

    Page<AdminRecordMemo> findByTargetTypeAndTargetIdOrderByIdDesc(RecordMemoTarget targetType, Long targetId,
                                                                   Pageable pageable);

    /** 목록의 「마지막 메모」 — 대상마다 가장 최근 한 건(68 계획 3-10 · AH-18 ② · AH-30 ②). */
    @Query("SELECT m FROM AdminRecordMemo m WHERE m.targetType = :type AND m.targetId IN :ids "
            + "AND m.id = (SELECT MAX(m2.id) FROM AdminRecordMemo m2 WHERE m2.targetType = m.targetType "
            + "    AND m2.targetId = m.targetId)")
    List<AdminRecordMemo> findLatest(@Param("type") RecordMemoTarget type, @Param("ids") Collection<Long> ids);
}
