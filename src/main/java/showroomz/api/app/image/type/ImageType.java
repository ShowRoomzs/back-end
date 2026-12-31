package showroomz.api.app.image.type;

import java.util.EnumSet;
import java.util.Set;

public enum ImageType {
    PROFILE,
    REVIEW,
    INQUIRY,
    POST,
    PRODUCT,
    MARKET,
    CATEGORY,
    SIGNUP_DOCUMENT, // 판매자 회원가입 증빙 서류
    CREATOR_DOCUMENT, // 크리에이터 추가 정보(사업자등록증·통장사본 등)
    CHANGE_REQUEST_DOCUMENT, // 브랜드 기본정보 변경 요청 증빙(§15-6)
    SHOWROOM_PROFILE, // 쇼룸 프로필 이미지(§22-1) — 소비자 공개, 앱 계정 프로필(PROFILE)과 별개
    NOTICE, // 공지 본문 사진 — 운영자가 올리고 소비자 앱에 보인다(68 계획 · AJ-6)
    CLAIM; // 반품·교환 사진 — 소비자 신청 사진(C10-3) · 브랜드 검수 반려 증빙(§35). 양쪽이 서로의 사진을 본다

    public static final Set<ImageType> USER_ALLOWED_TYPES =
            EnumSet.of(PROFILE, REVIEW, INQUIRY, CLAIM);

    public static final Set<ImageType> SELLER_ALLOWED_TYPES =
            EnumSet.of(MARKET, PRODUCT, CHANGE_REQUEST_DOCUMENT, CLAIM);

    /** 로그인 인플루언서 — 스튜디오 기본정보의 서류 재제출(통장 사본 · 사업자등록증 · 폐업사실증명원 · 50 설계서 9-1)도 여기로 올린다. */
    public static final Set<ImageType> CREATOR_ALLOWED_TYPES =
            EnumSet.of(POST, PRODUCT, MARKET, SHOWROOM_PROFILE, CREATOR_DOCUMENT);

    public static final Set<ImageType> ADMIN_ALLOWED_TYPES =
            EnumSet.of(CATEGORY, NOTICE);

    /** 비로그인(공개) 업로드 허용 타입 */
    public static final Set<ImageType> PUBLIC_ALLOWED_TYPES =
            EnumSet.of(SIGNUP_DOCUMENT, CREATOR_DOCUMENT);
}
