package showroomz.domain.terms.type;

import lombok.Getter;

/**
 * 약관 문서 유형 (기획 §21-2) — 4종. 「운영정책」은 소비자 앱 요청으로 더했다(58 계획 5-2 · D7) — 소비자에게는 <b>열람 전용</b>이고,
 * 브랜드 가입 · 크리에이터 신청은 필수 동의로 받아 {@code terms_consent}에 기록한다(통합 요청 C2 · 2026-12-01 결정).
 *
 * <p>유형은 <b>등록 후 고정</b>이다. 유형이 바뀌면 같은 문서로 볼 수 없어 문서를 새로 만들어야 한다.
 */
@Getter
public enum TermsType {

    TERMS_OF_SERVICE("이용 약관"),
    PRIVACY_POLICY("개인정보처리방침"),
    MARKETING_CONSENT("마케팅 동의"),
    OPERATION_POLICY("운영정책");

    private final String displayName;

    TermsType(String displayName) {
        this.displayName = displayName;
    }
}
