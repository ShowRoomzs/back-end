package showroomz.domain.terms.type;

import lombok.Getter;

/**
 * 약관 · 정책 문서 8개(68 계획 · AJ-41) — 문서는 처음부터 정해져 있고 운영자는 버전만 등록한다. 가입 화면과 앱은 유형과 대상으로 문서를
 * 찾으므로 같은 유형 · 대상이 둘이면 어느 것이 나올지 알 수 없다. 선언 순서가 어드민 화면 순서다. 행은 V278 이 만든다.
 */
@Getter
public enum TermsDocumentKey {

    CONSUMER_TERMS("소비자 이용약관", TermsType.TERMS_OF_SERVICE, TermsTarget.USER),
    CONSUMER_MARKETING_CONSENT("마케팅 목적의 개인정보 수집 및 이용 동의", TermsType.MARKETING_CONSENT, TermsTarget.USER),
    CONSUMER_ADVERTISING_CONSENT("광고성 정보 수신 동의", TermsType.ADVERTISING_CONSENT, TermsTarget.USER),
    PARTNER_TERMS("파트너센터 이용약관", TermsType.TERMS_OF_SERVICE, TermsTarget.BRAND),
    STUDIO_TERMS("쇼룸 스튜디오 이용약관", TermsType.TERMS_OF_SERVICE, TermsTarget.INFLUENCER),
    INFLUENCER_MARKETING_CONSENT("마케팅 목적의 개인정보 수집 및 이용 동의", TermsType.MARKETING_CONSENT, TermsTarget.INFLUENCER),
    PRIVACY_POLICY("개인정보 처리방침", TermsType.PRIVACY_POLICY, TermsTarget.ALL),
    OPERATION_POLICY("서비스 운영정책", TermsType.OPERATION_POLICY, TermsTarget.ALL);

    private final String documentName;
    private final TermsType type;
    private final TermsTarget target;

    TermsDocumentKey(String documentName, TermsType type, TermsTarget target) {
        this.documentName = documentName;
        this.type = type;
        this.target = target;
    }
}
