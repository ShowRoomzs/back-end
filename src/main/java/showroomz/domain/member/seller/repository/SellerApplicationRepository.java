package showroomz.domain.member.seller.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.member.seller.entity.SellerApplication;

import java.util.List;
import java.util.Optional;

public interface SellerApplicationRepository extends JpaRepository<SellerApplication, Long> {

    /** 심사 결과 메일 발송 성공 기록(AF-26 ⑤) — 커밋 뒤 비동기 결과라 따로 저장한다. */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE SellerApplication a SET a.noticeMailSentAt = :at WHERE a.id = :id")
    int markNoticeMailSent(@Param("id") Long id, @Param("at") java.time.LocalDateTime at);

    /** 심사 결과 메일 실패 기록 — 재발송은 하지 않는다. */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE SellerApplication a SET a.noticeMailFailedAt = :at WHERE a.id = :id")
    int markNoticeMailFailed(@Param("id") Long id, @Param("at") java.time.LocalDateTime at);

    boolean existsBySeller_IdAndStatus(Long sellerId, SellerStatus status);

    Optional<SellerApplication> findTopBySeller_IdAndStatusOrderByCreatedAtDesc(Long sellerId, SellerStatus status);

    Optional<SellerApplication> findTopBySeller_IdOrderByCreatedAtDesc(Long sellerId);

    List<SellerApplication> findBySeller_IdOrderByCreatedAtAsc(Long sellerId);

    /**
     * 이전 반려 이력(12-03 수정요청 A-1) — 사업자등록번호 해시가 같은 반려 신청. 브랜드 신청은 반려 즉시 번호를 해시로 바꾼다
     * ({@link SellerApplication#reject}). 해시까지 지운 행(반려 + 1년 · A-3)은 null 이라 걸리지 않는다.
     */
    @Query("SELECT sa FROM SellerApplication sa WHERE sa.status = showroomz.api.seller.auth.type.SellerStatus.REJECTED "
            + "AND sa.businessRegistrationNumber = :hash AND sa.id <> :excludeId ORDER BY sa.processedAt DESC, sa.id DESC")
    List<SellerApplication> findRejectedByBusinessRegistrationNumberHash(@Param("hash") String hash,
                                                                         @Param("excludeId") Long excludeId);

    /** 반려 해시 삭제(12-03 수정요청 A-3) — 반려 + 1년이 지난 신청의 사업자등록번호 해시. 반려 사유 · 처리일은 남긴다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SellerApplication sa SET sa.businessRegistrationNumber = NULL "
            + "WHERE sa.status = showroomz.api.seller.auth.type.SellerStatus.REJECTED "
            + "AND sa.businessRegistrationNumber IS NOT NULL AND sa.processedAt < :cutoff")
    int clearRejectionHashesBefore(@Param("cutoff") java.time.LocalDateTime cutoff);

    /**
     * 판매자 입점 신청서 목록 조회 (신청서 단위, 브랜드명 검색 + 상태 필터)
     */
    @Query(
            value = "SELECT sa FROM SellerApplication sa JOIN FETCH sa.seller s " +
                    "WHERE s.roleType = :roleType " +
                    "AND (:status IS NULL OR sa.status = :status) " +
                    "AND (:keyword IS NULL OR :keyword = '' OR sa.marketName LIKE CONCAT('%', :keyword, '%')) " +
                    // 심사 대기가 먼저 · 기한이 가까운 순(= 신청이 오래된 순), 처리한 건은 처리일 최신순(1226 AF-21)
                    "ORDER BY CASE WHEN sa.status = showroomz.api.seller.auth.type.SellerStatus.PENDING THEN 0 ELSE 1 END, " +
                    "CASE WHEN sa.status = showroomz.api.seller.auth.type.SellerStatus.PENDING THEN sa.createdAt END ASC, " +
                    "sa.processedAt DESC, sa.id DESC",
            countQuery = "SELECT COUNT(sa) FROM SellerApplication sa JOIN sa.seller s " +
                    "WHERE s.roleType = :roleType " +
                    "AND (:status IS NULL OR sa.status = :status) " +
                    "AND (:keyword IS NULL OR :keyword = '' OR sa.marketName LIKE CONCAT('%', :keyword, '%'))"
    )
    Page<SellerApplication> searchSellerApplications(@Param("roleType") RoleType roleType,
                                                     @Param("status") SellerStatus status,
                                                     @Param("keyword") String keyword,
                                                     Pageable pageable);

    /**
     * 판매자 입점 신청서 상태별 건수 (브랜드명 검색 반영, 상태 필터 미반영)
     */
    @Query("SELECT sa.status, COUNT(sa) FROM SellerApplication sa JOIN sa.seller s " +
           "WHERE s.roleType = :roleType " +
           "AND (:keyword IS NULL OR :keyword = '' OR sa.marketName LIKE CONCAT('%', :keyword, '%')) " +
           "GROUP BY sa.status")
    List<Object[]> countByStatus(@Param("roleType") RoleType roleType,
                                 @Param("keyword") String keyword);
}
