package showroomz.domain.terms.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.type.TermsVersionStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TermsVersionRepository extends JpaRepository<TermsVersion, Long> {

    /** 문서 상세의 버전 이력 — 최신 시행일이 위로 온다 (기획 §21-4) */
    List<TermsVersion> findAllByDocumentIdOrderByEffectiveDateDescIdDesc(Long documentId);

    /** 목록의 표시 버전을 문서별로 한 번에 모은다 — 행마다 조회하면 N+1이 된다 */
    List<TermsVersion> findAllByDocumentIdInOrderByEffectiveDateAscIdAsc(List<Long> documentIds);

    List<TermsVersion> findAllByDocumentIdAndStatus(Long documentId, TermsVersionStatus status);

    Optional<TermsVersion> findFirstByDocumentIdAndStatusOrderByEffectiveDateAscIdAsc(
            Long documentId, TermsVersionStatus status);

    Optional<TermsVersion> findFirstByDocumentIdOrderByEffectiveDateDescIdDesc(Long documentId);

    List<TermsVersion> findAllByDocumentId(Long documentId);

    /**
     * 시행 예정 버전의 등록 취소(68 계획 · AJ-9) — 시행일 00:00(KST) 전이고 아직 시행 예정일 때만. 먼저 온 한 번만 바뀐다.
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE TermsVersion v SET v.status = showroomz.domain.terms.type.TermsVersionStatus.CANCELED, "
            + "v.canceledBy = :operatorId, v.canceledAt = :now "
            + "WHERE v.id = :id AND v.status = showroomz.domain.terms.type.TermsVersionStatus.SCHEDULED AND v.effectiveDate > :today")
    int cancelScheduled(@Param("id") Long id, @Param("operatorId") Long operatorId,
                        @Param("now") java.time.LocalDateTime now, @Param("today") java.time.LocalDate today);

    boolean existsByDocumentIdAndVersionNumber(Long documentId, String versionNumber);

    /** 시행 전환 배치 — 시행일이 도래한 시행 예정 버전 (기획 §21-6) */
    List<TermsVersion> findAllByStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateAscIdAsc(
            TermsVersionStatus status, LocalDate date);

    /** 어드민 소비자 동의 내역(58 계획 5-29) — 유형 · 대상의 모든 버전. 동의 시각에 시행 중이던 버전은 호출자가 고른다. */
    @Query("select v from TermsVersion v join fetch v.document d where d.type in :types and d.target in :targets")
    List<TermsVersion> findAllByDocumentTypesAndTargets(
            @Param("types") java.util.Collection<showroomz.domain.terms.type.TermsType> types,
            @Param("targets") java.util.Collection<showroomz.domain.terms.type.TermsTarget> targets);

    /** 동의 기록(통합 요청 C2) — 지금 시행 중인 버전 중 유형 · 대상이 맞는 것. 후속 문서로 대체된 문서는 뺀다. */
    @Query("select v from TermsVersion v join fetch v.document d where v.status = :status and d.superseded = false"
            + " and d.type in :types and d.target in :targets")
    List<TermsVersion> findAllInEffectByTypesAndTargets(
            @Param("status") TermsVersionStatus status,
            @Param("types") java.util.Collection<showroomz.domain.terms.type.TermsType> types,
            @Param("targets") java.util.Collection<showroomz.domain.terms.type.TermsTarget> targets);

    /** 소비자 화면 — 시행중 버전만 노출한다. 문서 정보를 함께 쓰므로 조인해 가져온다 (기획 §21-6) */
    @Query("select v from TermsVersion v join fetch v.document d where v.status = :status")
    List<TermsVersion> findAllByStatusWithDocument(@Param("status") TermsVersionStatus status);
}
