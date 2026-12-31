package showroomz.domain.member.common.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.member.common.entity.WithdrawnMemberArchive;
import showroomz.domain.member.common.type.MemberType;

public interface WithdrawnMemberArchiveRepository extends JpaRepository<WithdrawnMemberArchive, Long> {

    Optional<WithdrawnMemberArchive> findFirstByMemberTypeAndMemberIdOrderByIdDesc(MemberType memberType, Long memberId);

    List<WithdrawnMemberArchive> findByMemberTypeAndMemberIdAndPurgedAtIsNull(MemberType memberType, Long memberId);

    /** 보관 기한이 지난 회원 — 오래된 순. */
    @Query("SELECT DISTINCT a.memberId FROM WithdrawnMemberArchive a WHERE a.memberType = :memberType "
            + "AND a.purgedAt IS NULL AND a.purgeDueDate <= :today ORDER BY a.memberId ASC")
    List<Long> findMemberIdsToPurge(@Param("memberType") MemberType memberType, @Param("today") LocalDate today,
                                    Pageable pageable);
}
