package showroomz.api.admin.user.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.user.dto.AdminUserDto;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.history.entity.UserConsentHistory;
import showroomz.domain.history.repository.UserConsentHistoryRepository;
import showroomz.domain.history.type.ConsentType;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.repository.TermsConsentRepository;
import showroomz.domain.terms.repository.TermsVersionRepository;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 어드민 소비자 약관 동의 내역(58 계획 5-29). 동의 기록({@code terms_consent} · 통합 요청 C2)이 있으면 그 행의 문서 · 버전 · 시각을 쓴다.
 * 기록 이전 가입자(V236 전)는 {@code users} 동의 열 · {@code user_consent_history}에 버전이 없어 「동의 시각에 시행 중이던 버전」
 * (시행일 ≤ 동의 날짜 중 가장 늦은 것)으로 파생한다.
 *
 * <p>항목 대응: 이용 약관 · 개인정보처리방침 = 가입 동의(가입 시각) · 광고성 정보 수신 동의 = {@link ConsentType#MARKETING}(마지막 변경 시각).
 * 「운영정책」은 열람 전용이라 넣지 않는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminUserConsentReader {

    private static final List<TermsType> CONSENT_TYPES =
            List.of(TermsType.TERMS_OF_SERVICE, TermsType.PRIVACY_POLICY, TermsType.ADVERTISING_CONSENT,
                    TermsType.MARKETING_CONSENT);

    private final UserRepository userRepository;
    private final UserConsentHistoryRepository consentHistoryRepository;
    private final TermsVersionRepository termsVersionRepository;
    private final TermsConsentRepository termsConsentRepository;

    public AdminUserDto.ConsentList read(Long userId) {
        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        List<TermsVersion> versions = termsVersionRepository.findAllByDocumentTypesAndTargets(CONSENT_TYPES,
                Set.of(TermsTarget.USER, TermsTarget.ALL));

        LocalDateTime signedUpAt = user.getCreatedAt();
        LocalDateTime marketingAt = consentHistoryRepository
                .findFirstByUser_IdAndConsentTypeOrderByCreatedAtDescIdDesc(userId, ConsentType.MARKETING)
                .map(UserConsentHistory::getCreatedAt)
                .orElse(user.getMarketingAgreeChangedAt() != null ? user.getMarketingAgreeChangedAt()
                        : user.isMarketingAgree() ? signedUpAt : null);

        return new AdminUserDto.ConsentList(List.of(
                recordedOr(userId, TermsType.TERMS_OF_SERVICE, user.isServiceAgree(),
                        () -> row(TermsType.TERMS_OF_SERVICE, user.isServiceAgree(), user.isServiceAgree() ? signedUpAt : null, versions)),
                recordedOr(userId, TermsType.PRIVACY_POLICY, user.isPrivacyAgree(),
                        () -> row(TermsType.PRIVACY_POLICY, user.isPrivacyAgree(), user.isPrivacyAgree() ? signedUpAt : null, versions)),
                recordedOr(userId, TermsType.ADVERTISING_CONSENT, user.isMarketingAgree(),
                        () -> row(TermsType.ADVERTISING_CONSENT, user.isMarketingAgree(), marketingAt, versions)),
                recordedOr(userId, TermsType.MARKETING_CONSENT, user.isMarketingPrivacyAgree(),
                        () -> row(TermsType.MARKETING_CONSENT, user.isMarketingPrivacyAgree(),
                                user.getMarketingPrivacyAgreeChangedAt(), versions))));
    }

    /**
     * 기록된 동의(소비자 가입 · 알림 설정)가 있으면 그 행 — 동의 상태는 지금 값(마케팅 철회 · 동의 열)을 따른다. 기록 이후에 상태만 바뀐
     * 경우(기록 없는 경로)는 시각을 기록 그대로 둔다. 기록이 없으면 파생 행.
     */
    private AdminUserDto.ConsentRow recordedOr(Long userId, TermsType type, boolean agreedNow,
                                               java.util.function.Supplier<AdminUserDto.ConsentRow> derived) {
        return termsConsentRepository.findFirstByTargetAndMemberIdAndTermsTypeOrderByAgreedAtDescIdDesc(TermsTarget.USER, userId, type)
                .map(c -> new AdminUserDto.ConsentRow(type, c.getTermsName() != null ? c.getTermsName() : type.getDisplayName(),
                        c.getVersionNumber(), agreedNow, c.getAgreedAt()))
                .orElseGet(derived);
    }

    private static AdminUserDto.ConsentRow row(TermsType type, boolean agreed, LocalDateTime at, List<TermsVersion> versions) {
        TermsVersion inEffect = at == null ? null : inEffectOn(type, KstDates.toKstDate(at), versions);
        return new AdminUserDto.ConsentRow(type,
                inEffect != null ? inEffect.getDocument().getName() : type.getDisplayName(),
                inEffect != null ? inEffect.getVersionNumber() : null, agreed, at);
    }

    /** 시행일이 그 날짜 이하인 버전 중 가장 늦은 것 — 소비자 문서(USER)가 전체 문서(ALL)보다 앞선다. */
    private static TermsVersion inEffectOn(TermsType type, LocalDate date, List<TermsVersion> versions) {
        return versions.stream()
                .filter(v -> v.getDocument().getType() == type && !v.getEffectiveDate().isAfter(date))
                .max(Comparator.comparing(TermsVersion::getEffectiveDate)
                        .thenComparing(v -> v.getDocument().getTarget() == TermsTarget.USER)
                        .thenComparing(TermsVersion::getId))
                .orElse(null);
    }
}
