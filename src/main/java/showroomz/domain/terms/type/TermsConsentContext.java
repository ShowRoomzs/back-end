package showroomz.domain.terms.type;

import lombok.Getter;

/** 약관 동의를 받은 지점(2026-11-26 통합 요청 C2) — 같은 회원이 여러 지점에서 동의하므로 지점별로 행을 남긴다. */
@Getter
public enum TermsConsentContext {

    USER_SIGNUP("소비자 가입"),
    BRAND_SIGNUP("브랜드 가입"),
    CREATOR_APPLICATION("크리에이터 신청"),
    /** 소비자 C15 알림 설정의 「혜택 · 이벤트」(광고성 정보 수신) 토글 */
    MARKETING_SETTING("알림 설정");

    private final String displayName;

    TermsConsentContext(String displayName) {
        this.displayName = displayName;
    }
}
