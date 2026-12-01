package showroomz.domain.terms.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.terms.entity.TermsConsent;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;

import java.util.List;
import java.util.Optional;

public interface TermsConsentRepository extends JpaRepository<TermsConsent, Long> {

    /** 항목별 마지막 기록 — 동의 시각 · id 순. */
    Optional<TermsConsent> findFirstByTargetAndMemberIdAndTermsTypeOrderByAgreedAtDescIdDesc(
            TermsTarget target, Long memberId, TermsType termsType);

    List<TermsConsent> findAllByContextAndContextRefIdOrderByIdAsc(TermsConsentContext context, Long contextRefId);

    /** 크리에이터 신청 반려 정보 파기(B-8) — 그 신청의 동의 기록만 지운다(소비자 동의는 남는다). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from TermsConsent c where c.context = :context and c.contextRefId = :refId")
    int deleteByContextAndContextRefId(@Param("context") TermsConsentContext context, @Param("refId") Long refId);
}
