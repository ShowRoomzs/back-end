package showroomz.global.utils;

import java.util.regex.Pattern;

/**
 * 브랜드명 규칙(Y-15 · ui-partner-06 4-A · 4-P1) — 2~20자, 한글·영문·숫자·공백만(특수문자 불가), 중복 불가.
 *
 * <p>브랜드 프로필은 쇼룸 스튜디오 「쇼룸 프로필」과 같은 구성이라 {@link ShowroomNamePolicy}와 같은 글자 규칙을 쓴다
 * (61 수정계획 D3). 가입(`SellerSignUpRequest`)도 같은 규칙이다 — 앞뒤 공백은 지우고 검사 · 저장 · 비교한다(68 계획 · AK-53).
 */
public final class BrandNamePolicy {

    public static final Pattern PATTERN = Pattern.compile("^[가-힣a-zA-Z0-9 ]{2,20}$");
    public static final String FORMAT_MESSAGE = "브랜드명은 2~20자, 한글 · 영문 · 숫자 · 공백만 쓸 수 있어요.";
    public static final String DUPLICATE_MESSAGE = "이미 쓰고 있는 브랜드명이에요. 다른 이름을 넣어 주세요.";

    private BrandNamePolicy() {
    }

    public static boolean isValidFormat(String brandName) {
        return brandName != null && PATTERN.matcher(brandName).matches();
    }
}
