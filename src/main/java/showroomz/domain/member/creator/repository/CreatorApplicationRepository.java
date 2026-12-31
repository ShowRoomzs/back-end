package showroomz.domain.member.creator.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;

import java.util.List;
import java.util.Optional;

public interface CreatorApplicationRepository extends JpaRepository<CreatorApplication, Long> {

    /** 반려 통지 메일 성공 기록(58 계획 5-24) — 커밋 뒤에 부른다. afterCommit 안에서는 끝난 트랜잭션에 참여하므로 새 트랜잭션으로 쓴다. */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE CreatorApplication a SET a.noticeMailSentAt = :at WHERE a.id = :id")
    int markNoticeMailSent(@Param("id") Long id, @Param("at") java.time.LocalDateTime at);

    /** 심사 결과 메일 실패 기록 — 실패는 로그 + 이 시각(재발송은 하지 않는다 · 1021 9절). */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE CreatorApplication a SET a.noticeMailFailedAt = :at WHERE a.id = :id")
    int markNoticeMailFailed(@Param("id") Long id, @Param("at") java.time.LocalDateTime at);

    boolean existsByUser_IdAndStatus(Long userId, CreatorApplicationStatus status);

    /** 반려 정보 파기 대상(B-8 · 2026-11-10) — 반려 ∧ 보관 기간(14일) 경과 ∧ 아직 파기 전. */
    @Query("SELECT a.id FROM CreatorApplication a WHERE a.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.REJECTED "
            + "AND a.personalDataPurgedAt IS NULL AND a.personalDataPurgeDueAt IS NOT NULL AND a.personalDataPurgeDueAt <= :now "
            + "ORDER BY a.personalDataPurgeDueAt ASC, a.id ASC")
    List<Long> findIdsToPurgeRejected(@Param("now") java.time.LocalDateTime now,
                                      org.springframework.data.domain.Pageable pageable);

    /**
     * 이전 반려 이력(12-03 수정요청 A-1) — 연락처 키(원문 · 해시)가 같은 반려 신청. 반려 정보 파기(14일) 전 행은 원문, 파기 뒤 행은
     * 해시를 들고 있어 둘 다 넣어 찾는다. 해시까지 지운 행(반려 + 1년 · A-3)은 연락처가 null 이라 걸리지 않는다.
     */
    @Query("SELECT a FROM CreatorApplication a WHERE a.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.REJECTED "
            + "AND a.phoneNumber IN :keys AND a.id <> :excludeId ORDER BY a.processedAt DESC, a.id DESC")
    List<CreatorApplication> findRejectedByPhoneKeys(@Param("keys") java.util.Collection<String> keys,
                                                     @Param("excludeId") Long excludeId);

    /**
     * 반려 해시 삭제(12-03 수정요청 A-3) — 반려 + 1년이 지난 신청의 연락처 해시를 지운다. 반려 정보 파기(14일)가 끝난 행만 — 해시는
     * 파기 때 생긴다. 반려 사유 · 처리일은 개인정보가 아니라 남긴다.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE CreatorApplication a SET a.phoneNumber = NULL "
            + "WHERE a.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.REJECTED "
            + "AND a.personalDataPurgedAt IS NOT NULL AND a.phoneNumber IS NOT NULL AND a.processedAt < :cutoff")
    int clearRejectionHashesBefore(@Param("cutoff") java.time.LocalDateTime cutoff);

    Optional<CreatorApplication> findTopByUser_IdOrderByCreatedAtDesc(Long userId);

    /** 그 소비자 계정의 입점 신청 전부(오래된 순) — 처리 이력의 가입 신청 · 입점 승인 파생 행. */
    List<CreatorApplication> findByUser_IdOrderByCreatedAtAscIdAsc(Long userId);

    Optional<CreatorApplication> findTopByUser_IdAndStatusOrderByCreatedAtDesc(
            Long userId, CreatorApplicationStatus status);

    @Query(value = "select ca from CreatorApplication ca join fetch ca.user",
            countQuery = "select count(ca) from CreatorApplication ca")
    Page<CreatorApplication> findAllWithUser(Pageable pageable);

    @Query("select ca from CreatorApplication ca join fetch ca.user where ca.id = :applicationId")
    Optional<CreatorApplication> findByIdWithUser(@Param("applicationId") Long applicationId);

    /**
     * 크리에이터 지원서 목록 조회 (상태 필터 + 활동명/계정아이디 통합 검색)
     */
    @Query(
            value = "SELECT ca FROM CreatorApplication ca JOIN FETCH ca.user u " +
                    "WHERE (:status IS NULL OR ca.status = :status) " +
                    "AND (:keyword IS NULL OR :keyword = '' " +
                    "     OR u.nickname LIKE CONCAT('%', :keyword, '%') " +
                    "     OR ca.accountId LIKE CONCAT('%', :keyword, '%')) " +
                    // 심사 대기가 먼저 · 기한이 가까운 순(= 신청이 오래된 순), 처리한 건은 처리일 최신순(1226 AF-21)
                    "ORDER BY CASE WHEN ca.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.PENDING THEN 0 ELSE 1 END, " +
                    "CASE WHEN ca.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.PENDING THEN ca.createdAt END ASC, " +
                    "ca.processedAt DESC, ca.id DESC",
            countQuery = "SELECT COUNT(ca) FROM CreatorApplication ca JOIN ca.user u " +
                    "WHERE (:status IS NULL OR ca.status = :status) " +
                    "AND (:keyword IS NULL OR :keyword = '' " +
                    "     OR u.nickname LIKE CONCAT('%', :keyword, '%') " +
                    "     OR ca.accountId LIKE CONCAT('%', :keyword, '%'))"
    )
    Page<CreatorApplication> search(
            @Param("status") CreatorApplicationStatus status,
            @Param("keyword") String keyword,
            Pageable pageable);

    /**
     * 상태별 건수 (검색어 반영, 상태 필터 미반영)
     */
    @Query("SELECT ca.status, COUNT(ca) FROM CreatorApplication ca JOIN ca.user u " +
           "WHERE (:keyword IS NULL OR :keyword = '' " +
           "       OR u.nickname LIKE CONCAT('%', :keyword, '%') " +
           "       OR ca.accountId LIKE CONCAT('%', :keyword, '%')) " +
           "GROUP BY ca.status")
    List<Object[]> countByStatus(@Param("keyword") String keyword);
}
