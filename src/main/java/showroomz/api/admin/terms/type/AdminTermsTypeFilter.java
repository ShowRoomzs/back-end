package showroomz.api.admin.terms.type;

import lombok.AllArgsConstructor;
import lombok.Getter;
import showroomz.domain.terms.type.TermsType;

/** 목록 유형 탭 (기획 §21-3) — 기본 진입 탭은 전체다. */
@Getter
@AllArgsConstructor
public enum AdminTermsTypeFilter {

    ALL("전체", null),
    TERMS_OF_SERVICE("이용 약관", TermsType.TERMS_OF_SERVICE),
    PRIVACY_POLICY("개인정보처리방침", TermsType.PRIVACY_POLICY),
    ADVERTISING_CONSENT("광고성 정보 수신 동의", TermsType.ADVERTISING_CONSENT),
    MARKETING_CONSENT("마케팅 목적의 개인정보 수집 및 이용 동의", TermsType.MARKETING_CONSENT),
    OPERATION_POLICY("운영정책", TermsType.OPERATION_POLICY);

    private final String description;
    private final TermsType type;
}
