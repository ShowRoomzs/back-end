package showroomz.domain.terms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.terms.entity.TermsConsent;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.repository.TermsConsentRepository;
import showroomz.domain.terms.repository.TermsVersionRepository;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.domain.terms.type.TermsVersionStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 약관 동의 기록기(2026-11-26 통합 요청 C2) — 동의 시점에 시행 중인 문서 · 버전을 서버가 골라 {@link TermsConsent} 로 남긴다.
 * 앱이 문서 id 를 보내지 않는다 — 앱이 보는 문서도 시행 중인 버전뿐이라(기획 §21-6) 서버가 고른 값과 같다.
 *
 * <p>고르는 규칙: 유형이 같고 대상이 (그 집단 · 전체)인 시행 중 버전 — 그 집단 전용 문서가 전체 문서보다 앞서고, 그 안에서는 시행일 ·
 * id 가 늦은 것. 시행 중인 문서가 없으면 문서 · 버전 칸을 비운 채 동의 여부만 남긴다.
 */
@Component
@RequiredArgsConstructor
public class TermsConsentRecorder {

    private final TermsVersionRepository versionRepository;
    private final TermsConsentRepository consentRepository;

    /**
     * @param choices 유형 → 동의 여부. 값이 null 인 항목은 건너뛴다(보이지 않은 항목). 순서를 지키려면 {@code LinkedHashMap}.
     */
    @Transactional
    public List<TermsConsent> record(TermsTarget target, Long memberId, TermsConsentContext context, Long contextRefId,
                                     Map<TermsType, Boolean> choices, LocalDateTime at) {
        if (target == null || target == TermsTarget.ALL) {
            throw new IllegalArgumentException("동의 기록의 대상은 USER · BRAND · INFLUENCER 중 하나다: " + target);
        }
        List<TermsVersion> inEffect = versionRepository.findAllInEffectByTypesAndTargets(TermsVersionStatus.EFFECTIVE,
                choices.keySet(), Set.of(target, TermsTarget.ALL));
        List<TermsConsent> saved = new ArrayList<>();
        for (Map.Entry<TermsType, Boolean> choice : choices.entrySet()) {
            if (choice.getValue() == null) {
                continue;
            }
            TermsVersion version = pick(choice.getKey(), target, inEffect).orElse(null);
            saved.add(consentRepository.save(TermsConsent.builder()
                    .target(target)
                    .memberId(memberId)
                    .context(context)
                    .contextRefId(contextRefId)
                    .termsType(choice.getKey())
                    .version(version)
                    .agreed(choice.getValue())
                    .agreedAt(at)
                    .build()));
        }
        return saved;
    }

    static Optional<TermsVersion> pick(TermsType type, TermsTarget target, List<TermsVersion> inEffect) {
        return inEffect.stream()
                .filter(v -> v.getDocument().getType() == type)
                .max(Comparator.comparing((TermsVersion v) -> v.getDocument().getTarget() == target)
                        .thenComparing(TermsVersion::getEffectiveDate)
                        .thenComparing(TermsVersion::getId));
    }
}
