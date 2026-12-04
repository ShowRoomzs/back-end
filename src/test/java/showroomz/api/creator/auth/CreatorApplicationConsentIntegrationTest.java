package showroomz.api.creator.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import showroomz.api.admin.user.dto.AdminUserDto;
import showroomz.api.admin.user.service.AdminUserConsentReader;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.creator.auth.DTO.CreatorApplicationRequest;
import showroomz.api.creator.auth.service.CreatorApplicationService;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.service.CreatorRejectionPurgeService;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.terms.entity.TermsConsent;
import showroomz.domain.terms.entity.TermsDocument;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.repository.TermsConsentRepository;
import showroomz.domain.terms.repository.TermsDocumentRepository;
import showroomz.domain.terms.repository.TermsVersionRepository;
import showroomz.domain.terms.service.TermsConsentRecorder;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 크리에이터 신청 동의 · 나이(2026-11-26 통합 요청 B1 · C1 · C2) — 신청이 소비자 동의를 덮어쓰지 않고, 동의 시점에 시행 중인 문서 id · 버전이
 * {@code terms_consent}에 남고, 만 19세 미만은 막힌다(생일 없는 계정은 통과 · 2026-12-01 결정).
 */
@DisplayName("크리에이터 신청 — 만 19세 · 소비자 동의 보존 · 동의 버전 기록")
class CreatorApplicationConsentIntegrationTest extends IntegrationTestSupport {

    @Autowired private UserRepository userRepository;
    @Autowired private CreatorApplicationService applicationService;
    @Autowired private CreatorApplicationRepository applications;
    @Autowired private CreatorRejectionPurgeService rejectionPurgeService;
    @Autowired private TermsDocumentRepository documents;
    @Autowired private TermsVersionRepository versions;
    @Autowired private TermsConsentRepository consents;
    @Autowired private TermsConsentRecorder recorder;
    @Autowired private AdminUserConsentReader consentReader;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("C1 · C2 — 마케팅 미동의 신청이 소비자 마케팅 수신을 끄지 않는다 · 신청 동의는 신청 행 · 인플루언서 전용 문서 버전이 기록된다")
    void applicationKeepsConsumerConsentAndRecordsVersions() {
        TermsVersion influencerTerms = effective("인플루언서 이용약관", TermsType.TERMS_OF_SERVICE, TermsTarget.INFLUENCER, "2.1");
        effective("통합 이용약관", TermsType.TERMS_OF_SERVICE, TermsTarget.ALL, "3.0");
        TermsVersion policy = effective("운영정책", TermsType.OPERATION_POLICY, TermsTarget.ALL, "1.0");
        Users user = consumer("consent-keep", "1990-05-01");

        applicationService.apply(user.getId(), request(false));

        Users reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(reloaded.isServiceAgree()).isTrue();
        assertThat(reloaded.isPrivacyAgree()).isTrue();
        assertThat(reloaded.isMarketingAgree()).isTrue();

        CreatorApplication application = applications.findTopByUser_IdOrderByCreatedAtDesc(user.getId()).orElseThrow();
        assertThat(application.getAgreeTermsOfService()).isTrue();
        assertThat(application.getAgreeOperationPolicy()).isTrue();
        assertThat(application.getAgreeMarketing()).isFalse();

        List<TermsConsent> rows = consents.findAllByContextAndContextRefIdOrderByIdAsc(
                TermsConsentContext.CREATOR_APPLICATION, application.getId());
        assertThat(rows).extracting(TermsConsent::getTermsType).containsExactly(TermsType.TERMS_OF_SERVICE,
                TermsType.OPERATION_POLICY, TermsType.PRIVACY_POLICY, TermsType.MARKETING_CONSENT);
        TermsConsent terms = rows.get(0);
        assertThat(terms.getTarget()).isEqualTo(TermsTarget.INFLUENCER);
        assertThat(terms.getMemberId()).isEqualTo(user.getId());
        assertThat(terms.getTermsVersionId()).isEqualTo(influencerTerms.getId());
        assertThat(terms.getVersionNumber()).isEqualTo("2.1");
        assertThat(rows.get(1).getTermsVersionId()).isEqualTo(policy.getId());
        // 시행 중인 문서가 없는 항목은 동의 여부만 남는다
        assertThat(rows.get(2).getTermsVersionId()).isNull();
        assertThat(rows.get(3).isAgreed()).isFalse();
    }

    @Test
    @DisplayName("B1 — 생일 기준 만 19세 미만은 400 CREATOR_APPLICATION_UNDER_AGE · 생일날 19세가 되면 통과 · 생일 없는 계정은 통과")
    void minimumAge() {
        LocalDate today = KstDates.today();
        Users minor = consumer("consent-minor", today.minusYears(19).plusDays(1).toString());
        assertThatThrownBy(() -> applicationService.apply(minor.getId(), request(true)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CREATOR_APPLICATION_UNDER_AGE);
        assertThat(applications.findTopByUser_IdOrderByCreatedAtDesc(minor.getId())).isEmpty();

        Users adult = consumer("consent-adult", today.minusYears(19).toString());
        applicationService.apply(adult.getId(), request(true));
        assertThat(applications.findTopByUser_IdOrderByCreatedAtDesc(adult.getId())).isPresent();

        Users unknown = consumer("consent-unknown", null);
        applicationService.apply(unknown.getId(), request(true));
        assertThat(applications.findTopByUser_IdOrderByCreatedAtDesc(unknown.getId())).isPresent();
    }

    @Test
    @DisplayName("C1 — 반려 정보 파기는 그 신청의 동의(신청 행 · terms_consent)만 지우고 소비자 동의는 남긴다")
    void rejectionPurgeKeepsConsumerConsent() {
        Users user = consumer("consent-purge", "1990-05-01");
        applicationService.apply(user.getId(), request(true));
        CreatorApplication application = applications.findTopByUser_IdOrderByCreatedAtDesc(user.getId()).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("UPDATE creator_application SET status = 'REJECTED', processed_at = ?, personal_data_purge_due_at = ? "
                + "WHERE creator_application_id = ?", now.minusDays(15), now.minusDays(1), application.getId());

        assertThat(rejectionPurgeService.purge(application.getId(), now)).isTrue();

        CreatorApplication purged = applications.findById(application.getId()).orElseThrow();
        assertThat(purged.getAgreeTermsOfService()).isNull();
        assertThat(purged.getAgreeMarketing()).isNull();
        assertThat(purged.getRealName()).isNull();
        assertThat(consents.findAllByContextAndContextRefIdOrderByIdAsc(TermsConsentContext.CREATOR_APPLICATION,
                application.getId())).isEmpty();
        Users reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(reloaded.isServiceAgree()).isTrue();
        assertThat(reloaded.isAgeAgree()).isTrue();
        assertThat(reloaded.isMarketingAgree()).isTrue();
    }

    @Test
    @DisplayName("C2 — 어드민 소비자 동의 내역은 기록된 문서 · 버전을 먼저 쓴다(가입일 추정은 기록 없는 옛 회원만)")
    void adminConsentListPrefersRecordedVersion() {
        effective("소비자 이용약관", TermsType.TERMS_OF_SERVICE, TermsTarget.USER, "1.4");
        Users user = consumer("consent-admin", "1990-05-01");
        LocalDateTime agreedAt = LocalDateTime.now().minusDays(3).withNano(0);
        recorder.record(TermsTarget.USER, user.getId(), TermsConsentContext.USER_SIGNUP, null,
                Map.of(TermsType.TERMS_OF_SERVICE, true), agreedAt);

        AdminUserDto.ConsentList list = consentReader.read(user.getId());
        AdminUserDto.ConsentRow terms = list.content().get(0);
        assertThat(terms.termsType()).isEqualTo(TermsType.TERMS_OF_SERVICE);
        assertThat(terms.termsName()).isEqualTo("소비자 이용약관");
        assertThat(terms.version()).isEqualTo("1.4");
        assertThat(terms.agreedAt()).isEqualTo(agreedAt);
    }

    private TermsVersion effective(String name, TermsType type, TermsTarget target, String version) {
        TermsDocument document = documents.save(TermsDocument.builder().name(name).type(type).target(target).build());
        TermsVersion saved = TermsVersion.builder().document(document).versionNumber(version)
                .effectiveDate(LocalDate.now().minusDays(10)).content("본문").build();
        saved.takeEffect();
        return versions.save(saved);
    }

    private Users consumer(String username, String birthday) {
        LocalDateTime now = LocalDateTime.now();
        Users user = new Users(username, username, username + "@showroomz.test", "Y", null, ProviderType.KAKAO,
                RoleType.USER, now, now);
        user.setAgeAgree(true);
        user.setServiceAgree(true);
        user.setPrivacyAgree(true);
        user.updateMarketingAgree(true);
        if (birthday != null) {
            user.updateIdentity("김신청", birthday, "F", "01012345678", now);
        }
        return userRepository.save(user);
    }

    private static CreatorApplicationRequest request(boolean marketing) {
        CreatorApplicationRequest request = new CreatorApplicationRequest();
        request.setSnsType(SnsType.INSTAGRAM);
        request.setChannelUrl("https://instagram.com/applicant");
        request.setAccountId("applicant");
        request.setFollowerCount(10_000);
        request.setBusinessEmail("applicant-biz@showroomz.test");
        request.setAgreeTermsOfService(true);
        request.setAgreeOperationalPolicy(true);
        request.setAgreePrivacyPolicy(true);
        request.setAgreeMarketingPolicy(marketing);
        return request;
    }
}
