package showroomz.domain.member.creator.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.terms.repository.TermsConsentRepository;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.global.utils.BusinessRegistrationNumberHasher;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 인플루언서 입점 반려 정보 파기(수정요청 B-8 · 확정 정책) — 반려 처리 + 14일 보관 뒤. 실명 · 생년월일 · 팔로워 수 · 업무 이메일을
 * 지우고 연락처는 일방향 해시만 남긴다(해시 방식은 법-43 회신 후 결정 · B-9 보류 — 지금 방식 그대로). 신청 때 받은 약관 동의도
 * 지운다 — <b>그 신청의</b> 동의(신청 행의 동의 칸 · {@code terms_consent} CREATOR_APPLICATION 행)만이다. 소비자 계정 동의({@code users}
 * 동의 열)는 소비자 가입 때 받은 것이라 건드리지 않는다(통합 요청 C1 — 예전에는 신청이 소비자 동의를 덮어써서 함께 지웠다).
 */
@Service
@RequiredArgsConstructor
public class CreatorRejectionPurgeService {

    private final CreatorApplicationRepository applicationRepository;
    private final TermsConsentRepository termsConsentRepository;

    @Transactional(readOnly = true)
    public List<Long> findIdsToPurge(LocalDateTime now, int limit) {
        return applicationRepository.findIdsToPurgeRejected(now, PageRequest.of(0, limit));
    }

    @Transactional
    public boolean purge(Long applicationId, LocalDateTime now) {
        CreatorApplication application = applicationRepository.findByIdWithUser(applicationId).orElse(null);
        if (application == null || application.getStatus() != CreatorApplicationStatus.REJECTED
                || application.isPersonalDataPurged() || application.getPersonalDataPurgeDueAt() == null
                || application.getPersonalDataPurgeDueAt().isAfter(now)) {
            return false;
        }
        Long id = application.getId();
        application.purgePersonalData(BusinessRegistrationNumberHasher.hash(application.getPhoneNumber()), now);
        // 벌크 삭제는 먼저 플러시하고 영속성 컨텍스트를 비운다 — 위 변경이 날아가지 않게 마지막에 둔다.
        termsConsentRepository.deleteByContextAndContextRefId(TermsConsentContext.CREATOR_APPLICATION, id);
        return true;
    }
}
