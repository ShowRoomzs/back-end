package showroomz.global.error.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum ErrorCode {

    /* * 1. 공통 (Common)
     */
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."),
    INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "입력값이 올바르지 않습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found"),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS", "요청이 너무 많아요. 잠시 후 다시 시도해 주세요."),
    NOT_FOUND_DATA(HttpStatus.NOT_FOUND, "NOT_FOUND_DATA", "데이터를 찾을 수 없습니다."),

    /* * 2. 소셜 로그인 (Social Login)
     */
    MISSING_TOKEN(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "token은 필수 입력값입니다."),
    MISSING_PROVIDER_TYPE(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "providerType은 필수 입력값입니다."),
    INVALID_SOCIAL_PROVIDER(HttpStatus.BAD_REQUEST, "INVALID_SOCIAL_PROVIDER", "지원하지 않는 소셜 공급자입니다."),
    INVALID_ACCESS_TOKEN(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "유효하지 않은 액세스 토큰입니다."),
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "DUPLICATE_EMAIL", "이미 다른 계정에서 사용 중인 이메일입니다."),
    SOCIAL_LOGIN_SUSPENDED(HttpStatus.FORBIDDEN, "DISABLED_SOCIAL_VENDOR", "해당 소셜 로그인은 현재 일시 중단되었습니다."),
    INVALID_AUTHORIZATION_CODE(HttpStatus.UNAUTHORIZED, "INVALID_AUTHORIZATION_CODE", "유효하지 않거나 만료된 인가 코드입니다. 다시 로그인해 주세요."),
    INVALID_REDIRECT_URI(HttpStatus.BAD_REQUEST, "INVALID_REDIRECT_URI", "허용되지 않은 redirectUri입니다."),

    /* * 3. 회원가입 & 회원 정보 (Register & User Info)
     */
    REGISTER_EXPIRED(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "회원가입 유효 시간이 만료되었습니다. 다시 로그인해주세요."),
    DUPLICATE_USERNAME(HttpStatus.BAD_REQUEST, "DUPLICATE_USERNAME", "이미 사용 중인 아이디입니다."),
    DUPLICATE_EMAIL_SIGNUP(HttpStatus.BAD_REQUEST, "DUPLICATE_EMAIL", "이미 사용 중인 이메일입니다."),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "DUPLICATE_NICKNAME", "이미 사용 중인 닉네임입니다."),
    INVALID_NICKNAME_FORMAT(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "닉네임 형식이 올바르지 않습니다."),
    PROFANITY_DETECTED(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "부적절한 닉네임입니다."),
    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "비밀번호가 일치하지 않습니다."),
    ALREADY_REGISTERED(HttpStatus.BAD_REQUEST, "ALREADY_REGISTERED", "이미 회원가입이 완료된 사용자입니다."),
    UNDER_MIN_AGE(HttpStatus.FORBIDDEN, "UNDER_MIN_AGE", "만 14세 미만은 가입할 수 없습니다."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "존재하지 않는 회원입니다."),
    /** 쇼룸 스튜디오 로그인 — 회원이 아니어서 가입용 토큰을 함께 준다(200 응답의 code · AF-61). */
    USER_NOT_REGISTERED(HttpStatus.OK, "USER_NOT_REGISTERED", "아직 SHOWROOMZ 회원이 아니에요. 회원가입부터 진행해 주세요."),
    CREATOR_NOT_FOUND(HttpStatus.NOT_FOUND, "CREATOR_NOT_FOUND", "존재하지 않는 크리에이터입니다."),
    
    // UserController 유효성 검증 에러 추가
    INVALID_AUTH_INFO(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "인증 정보가 유효하지 않습니다. 다시 로그인해주세요."),
    INVALID_NICKNAME_LENGTH(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "닉네임은 2자 이상 10자 이하이어야 합니다."),
    INVALID_NICKNAME_CHAR(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "닉네임에 특수문자나 이모티콘을 사용할 수 없습니다."),
    PROFANITY_CONTAINS(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "부적절한 단어가 포함되어 있습니다."),
    INVALID_BIRTHDAY_FORMAT(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "생년월일 형식이 올바르지 않습니다."),
    INVALID_GENDER_FORMAT(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "성별은 MALE 또는 FEMALE만 가능합니다."),

    /* * 4. 토큰 재발급 (Refresh) 
     */
    MISSING_REFRESH_TOKEN(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "refreshToken은 필수 입력값입니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "유효하지 않은 토큰입니다."),
    REFRESH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_EXPIRED", "리프레시 토큰이 만료되었습니다. 다시 로그인해주세요."),

    /* * 5. 로그아웃 & 탈퇴 & 권한 (Logout & Withdraw & Authorization) 
     */
    USER_WITHDRAWN(HttpStatus.FORBIDDEN, "USER_WITHDRAWN", "탈퇴한 회원입니다."),
    // C15-4 탈퇴 확인 — 진행 중 주문이 있으면 배송·교환·환불이 끝날 때까지 탈퇴를 막는다
    WITHDRAWAL_BLOCKED_BY_ORDER(HttpStatus.CONFLICT, "WITHDRAWAL_BLOCKED_BY_ORDER", "진행 중인 주문이 있어 지금은 탈퇴할 수 없습니다."),
    WITHDRAWAL_CONSENT_REQUIRED(HttpStatus.BAD_REQUEST, "WITHDRAWAL_CONSENT_REQUIRED", "계정과 활동 기록이 삭제되는 데 동의해야 합니다."),
    // 인플루언서는 스튜디오 탈퇴 신청 → 운영자 승인(§51-5) — 소비자 탈퇴로 심사를 우회하지 않는다(정합 계획서 E-2)
    USER_WITHDRAWAL_REQUIRES_CREATOR_REVIEW(HttpStatus.CONFLICT, "USER_WITHDRAWAL_REQUIRES_CREATOR_REVIEW", "인플루언서 계정은 쇼룸 스튜디오 기본정보에서 탈퇴를 신청해 주세요."),
    // C15-2 회원정보 변경 — 재인증은 가입 시 동의와 별개의 새 수집 행위라 매번 다시 동의를 받는다
    IDENTITY_CONSENT_REQUIRED(HttpStatus.BAD_REQUEST, "IDENTITY_CONSENT_REQUIRED", "본인확인을 위한 개인정보 수집·이용에 동의해야 합니다."),
    // 포트원 KCP 본인인증(57 설계서 7-3) — 가입 · 재인증은 완료 API 뒤에만 성공한다
    IDENTITY_VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "IDENTITY_VERIFICATION_REQUIRED", "본인인증을 먼저 완료해 주세요."),
    IDENTITY_VERIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "IDENTITY_VERIFICATION_NOT_FOUND", "본인인증 요청을 찾을 수 없습니다."),
    IDENTITY_VERIFICATION_NOT_COMPLETED(HttpStatus.CONFLICT, "IDENTITY_VERIFICATION_NOT_COMPLETED", "본인인증이 완료되지 않았습니다. 다시 시도해 주세요."),
    IDENTITY_VERIFICATION_EXPIRED(HttpStatus.CONFLICT, "IDENTITY_VERIFICATION_EXPIRED", "본인인증 유효 시간이 지났습니다. 다시 시도해 주세요."),
    IDENTITY_VERIFICATION_CONSUMED(HttpStatus.CONFLICT, "IDENTITY_VERIFICATION_CONSUMED", "이미 사용된 본인인증입니다."),
    IDENTITY_VERIFICATION_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "IDENTITY_VERIFICATION_FAILED", "본인인증에 실패했습니다. 다시 시도해 주세요."),
    IDENTITY_ALREADY_REGISTERED(HttpStatus.CONFLICT, "IDENTITY_ALREADY_REGISTERED", "이미 가입된 본인인증 정보입니다."),
    IDENTITY_GATEWAY_ERROR(HttpStatus.BAD_GATEWAY, "IDENTITY_GATEWAY_ERROR", "인증사 통신에 실패했습니다. 잠시 후 다시 시도해 주세요."),
    UNAUTHORIZED_ACCESS(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "인증 정보가 유효하지 않습니다."),
    MISSING_REFRESH_TOKEN_LOGOUT(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "Refresh Token이 필요합니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "아이디 또는 비밀번호가 올바르지 않습니다."),
    EMAIL_NOT_REGISTERED(HttpStatus.UNAUTHORIZED, "EMAIL_NOT_REGISTERED", "등록되지 않은 이메일입니다."),
    LOGIN_PASSWORD_MISMATCH(HttpStatus.UNAUTHORIZED, "PASSWORD_MISMATCH", "비밀번호가 일치하지 않습니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "FORBIDDEN", "접근 권한이 없습니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "해당 리소스에 대한 접근 권한이 없습니다."),
    
    // 승인 대기 중 로그인 시도 에러
    ACCOUNT_NOT_APPROVED(HttpStatus.FORBIDDEN, "ACCOUNT_NOT_APPROVED", "관리자 승인 대기 중인 계정입니다."),
    ACCOUNT_REJECTED(HttpStatus.FORBIDDEN, "ACCOUNT_REJECTED", "가입 승인이 반려된 계정입니다."),
    ACCOUNT_REJECTED_WITH_REASON(HttpStatus.FORBIDDEN, "ACCOUNT_REJECTED_WITH_REASON", "가입 승인이 반려된 계정입니다."),
    ACCOUNT_NOT_PENDING(HttpStatus.BAD_REQUEST, "ACCOUNT_NOT_PENDING", "승인 대기 상태인 계정만 처리할 수 있습니다."),
    ACCOUNT_ROLE_MISMATCH(HttpStatus.BAD_REQUEST, "ACCOUNT_ROLE_MISMATCH", "해당 계정의 유형이 올바르지 않습니다."),
    DUPLICATE_APPLICATION(HttpStatus.BAD_REQUEST, "DUPLICATE_APPLICATION", "이미 검수 대기 중인 신청이 있습니다."),
    CREATOR_APPLICATION_UNDER_AGE(HttpStatus.BAD_REQUEST, "CREATOR_APPLICATION_UNDER_AGE", "만 19세 이상만 크리에이터로 신청할 수 있습니다."),
    APPLICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "APPLICATION_NOT_FOUND", "존재하지 않는 신청입니다."),
    INVALID_APPLICATION_STATUS(HttpStatus.BAD_REQUEST, "INVALID_APPLICATION_STATUS", "검수 대기 상태인 신청만 처리할 수 있습니다."),

    /* * 6. 마켓 (Market) 
     */
    DUPLICATE_MARKET_NAME(HttpStatus.BAD_REQUEST, "DUPLICATE_MARKET_NAME", "이미 사용 중인 마켓명입니다."),
    DUPLICATE_SHOWROOM_NAME(HttpStatus.BAD_REQUEST, "DUPLICATE_SHOWROOM_NAME", "이미 사용 중인 쇼룸명입니다. 다른 이름을 입력해 주세요."),
    MARKET_NOT_FOUND(HttpStatus.NOT_FOUND, "MARKET_NOT_FOUND", "존재하지 않는 마켓입니다."),
    SELLER_NOT_FOUND(HttpStatus.NOT_FOUND, "SELLER_NOT_FOUND", "존재하지 않는 판매자입니다."),

    /* * 7. 이미지 (Image)
     */
    INVALID_IMAGE_TYPE(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "유효하지 않은 이미지 타입입니다. (PROFILE, REVIEW, INQUIRY, POST, PRODUCT, MARKET, CATEGORY, SIGNUP_DOCUMENT, CREATOR_DOCUMENT, CHANGE_REQUEST_DOCUMENT, SHOWROOM_PROFILE, NOTICE)"),
    EMPTY_FILE_EXCEPTION(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "업로드할 파일이 존재하지 않습니다."),
    INVALID_FILE_EXTENSION(HttpStatus.BAD_REQUEST, "INVALID_FILE_TYPE", "지원하지 않는 이미지 형식입니다"),
    FILE_SIZE_EXCEEDED(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_SIZE_EXCEEDED", "이미지 용량은 최대 20MB까지 등록 가능합니다."),
    INVALID_FILE_NAME(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "파일명이 올바르지 않습니다."),
    FILE_UPLOAD_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "파일 업로드 중 오류가 발생했습니다."),
    
    // 마켓 이미지 전용 검증 에러
    IMAGE_RESOLUTION_TOO_LOW(HttpStatus.BAD_REQUEST, "IMAGE_RESOLUTION_TOO_LOW", "이미지는 최소 160×160px 이상이어야 합니다."),
    IMAGE_RATIO_NOT_SQUARE(HttpStatus.BAD_REQUEST, "IMAGE_RATIO_NOT_SQUARE", "정비율의 이미지만 업로드 가능합니다."),

    /* * 8. 상품 (Product)
     */
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND", "존재하지 않는 카테고리입니다."),
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "존재하지 않는 상품입니다."),
    PRODUCT_NOT_OWNED_BY_SELLER(HttpStatus.FORBIDDEN, "PRODUCT_NOT_OWNED_BY_SELLER", "해당 판매자 소유의 상품이 아닙니다."),
    PRODUCT_LIST_EMPTY(HttpStatus.NOT_FOUND, "PRODUCT_LIST_EMPTY", "해당 상품이 존재하지 않습니다."),
    VARIANT_NOT_FOUND(HttpStatus.NOT_FOUND, "VARIANT_NOT_FOUND", "존재하지 않는 옵션입니다."),
    VARIANT_NOT_AVAILABLE(HttpStatus.BAD_REQUEST, "VARIANT_NOT_AVAILABLE", "노출되지 않는 옵션입니다."),
    INSUFFICIENT_STOCK(HttpStatus.BAD_REQUEST, "INSUFFICIENT_STOCK", "재고가 부족합니다."),
    INVALID_VARIANT_OPTIONS(HttpStatus.BAD_REQUEST, "INVALID_VARIANT_OPTIONS", "옵션 조합이 올바르지 않습니다."),
    /* 진행 중인 계약·공구가 옵션(variant)을 참조한다 — 재생성하면 계약 옵션 행과 판매 가격이 끊긴다(옵션 계획서 6-1). */
    PRODUCT_OPTION_LOCKED_BY_CONTRACT(HttpStatus.BAD_REQUEST, "PRODUCT_OPTION_LOCKED_BY_CONTRACT", "진행 중인 계약·공구에 포함된 상품은 옵션 구성을 변경할 수 없습니다. 재고만 수정할 수 있습니다."),
    /* 상품 삭제 = 숨김(1220 수정계획 6-1). 공구 · 진행 중 계약에 묶인 상품은 숨길 수 없다. */
    PRODUCT_DELETE_NOT_ALLOWED(HttpStatus.CONFLICT, "PRODUCT_DELETE_NOT_ALLOWED", "공구에 연결된 상품은 삭제할 수 없어요"),
    PRODUCT_ALREADY_DELETED(HttpStatus.CONFLICT, "PRODUCT_ALREADY_DELETED", "브랜드가 삭제한 상품이라 진열 상태를 바꿀 수 없습니다."),
    PRODUCT_DISPLAY_LOCKED(HttpStatus.CONFLICT, "PRODUCT_DISPLAY_LOCKED", "운영팀이 미진열한 상품이라 진열 상태를 바꿀 수 없습니다. 상품 정보를 고치면 운영팀이 다시 검토합니다."),
    PRODUCT_NOT_PENDING_REVIEW(HttpStatus.CONFLICT, "PRODUCT_NOT_PENDING_REVIEW", "재검토를 기다리는 상품만 미진열을 유지할 수 있습니다."),
    PRODUCT_EDIT_RESTRICTED(HttpStatus.BAD_REQUEST, "PRODUCT_EDIT_RESTRICTED",
            "진열 중이며 공구 진행 중인 상품은 옵션·재고만 수정할 수 있습니다."),
    CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND", "장바구니 항목을 찾을 수 없습니다."),
    CART_ITEM_NOT_PURCHASABLE(HttpStatus.BAD_REQUEST, "CART_ITEM_NOT_PURCHASABLE", "마감되었거나 품절되어 주문할 수 없는 상품입니다."),
    DUPLICATE_CATEGORY_NAME(HttpStatus.BAD_REQUEST, "DUPLICATE_CATEGORY_NAME", "이미 존재하는 카테고리명입니다."),
    CATEGORY_IN_USE(HttpStatus.BAD_REQUEST, "CATEGORY_IN_USE", "사용 중인 카테고리는 삭제할 수 없습니다."),
    /* 카테고리 대 · 중 · 소와 고시 양식(수정요청 AE · 64 설계서 4절) */
    CATEGORY_NOT_SELECTABLE(HttpStatus.BAD_REQUEST, "CATEGORY_NOT_SELECTABLE", "소분류까지 골라 주세요."),
    PRODUCT_NOTICE_REQUIRED(HttpStatus.BAD_REQUEST, "PRODUCT_NOTICE_REQUIRED", "상품 정보 제공 고시를 적어 주세요."),
    PRODUCT_CATEGORY_LOCKED(HttpStatus.CONFLICT, "PRODUCT_CATEGORY_LOCKED",
            "공구에 연결된 상품이라 카테고리와 고시 양식을 바꿀 수 없어요. 공구가 끝나면 바꿀 수 있어요."),

    /* * 9. 은행 (Bank)
     */
    BANK_NOT_FOUND(HttpStatus.NOT_FOUND, "BANK_NOT_FOUND", "존재하지 않는 은행 코드입니다."),

    /* * 10. 배송지 (Address)
     */
    ADDRESS_NOT_FOUND(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND", "존재하지 않는 배송지입니다."),
    MAX_ADDRESS_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "MAX_ADDRESS_LIMIT_EXCEEDED", "배송지는 최대 10개까지만 등록 가능합니다."),
    ADDRESS_ACCESS_DENIED(HttpStatus.FORBIDDEN, "ADDRESS_ACCESS_DENIED", "해당 배송지에 대한 권한이 없습니다."),
    DEFAULT_ADDRESS_DELETE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "DEFAULT_ADDRESS_DELETE_NOT_ALLOWED", "기본 배송지는 삭제할 수 없습니다. 다른 배송지를 기본으로 지정 후 삭제해주세요."),

    /* 11. 1:1 문의 (Inquiry)
     */
    INQUIRY_ALREADY_ANSWERED(HttpStatus.BAD_REQUEST, "INQUIRY_ALREADY_ANSWERED", "이미 답변이 등록된 문의입니다. 답변은 1회만 등록할 수 있습니다."),
    INVALID_INQUIRY_TYPE(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "올바르지 않은 문의 유형입니다. (DELIVERY, CANCEL_EXCHANGE_RETURN, ORDER_PAYMENT, SERVICE, ACCOUNT)"),
    // 없는 주문도 같은 코드로 막는다 — 404로 나누면 남의 주문 ID가 있는지 없는지를 알려 주게 된다.
    ORDER_ACCESS_DENIED(HttpStatus.FORBIDDEN, "ORDER_ACCESS_DENIED", "해당 주문에 대한 권한이 없습니다."),

    /* 11-1. 상품 문의 (§23 파트너센터 문의 관리)
     */
    INQUIRY_NOT_ANSWERED(HttpStatus.BAD_REQUEST, "INQUIRY_NOT_ANSWERED", "아직 답변이 등록되지 않은 문의입니다."),
    INQUIRY_UNDER_DELETE_REVIEW(HttpStatus.BAD_REQUEST, "INQUIRY_UNDER_DELETE_REVIEW", "삭제 요청을 운영자가 검토 중인 문의입니다. 검토 결과가 나올 때까지 조작할 수 없습니다."),
    INQUIRY_DELETE_ALREADY_REQUESTED(HttpStatus.BAD_REQUEST, "INQUIRY_DELETE_ALREADY_REQUESTED", "이미 삭제를 요청한 문의입니다. 요청은 취소할 수 없습니다."),
    INQUIRY_DELETE_NOT_REQUESTED(HttpStatus.BAD_REQUEST, "INQUIRY_DELETE_NOT_REQUESTED", "삭제 요청이 없는 문의입니다."),
    INQUIRY_DELETE_REASON_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "기타(직접 입력) 사유는 상세 설명이 필요합니다."),
    ANSWER_TEMPLATE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "ANSWER_TEMPLATE_LIMIT_EXCEEDED", "답변 템플릿은 50개까지 저장할 수 있어요. 안 쓰는 템플릿을 지우고 다시 등록해 주세요."),
    ANSWER_TEMPLATE_TITLE_DUPLICATED(HttpStatus.CONFLICT, "ANSWER_TEMPLATE_TITLE_DUPLICATED", "같은 제목의 템플릿이 있어요. 다른 제목을 입력해 주세요."),
    INQUIRY_ALREADY_DELETED(HttpStatus.BAD_REQUEST, "INQUIRY_ALREADY_DELETED", "이미 삭제된 문의입니다."),
    // 1017 알림함
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "존재하지 않는 알림입니다."),

    /* 12. 쿠폰 (Coupon)
     */
    COUPON_NOT_FOUND(HttpStatus.NOT_FOUND, "COUPON_NOT_FOUND", "존재하지 않거나 유효하지 않은 쿠폰 코드입니다."),
    COUPON_EXPIRED(HttpStatus.BAD_REQUEST, "COUPON_EXPIRED", "만료되었거나 아직 사용 기간이 아닌 쿠폰입니다."),
    COUPON_QUANTITY_EXHAUSTED(HttpStatus.BAD_REQUEST, "COUPON_QUANTITY_EXHAUSTED", "발급 가능한 쿠폰 수량이 모두 소진되었습니다."),
    COUPON_ALREADY_REGISTERED(HttpStatus.BAD_REQUEST, "COUPON_ALREADY_REGISTERED", "이미 등록된 쿠폰입니다."),
    COUPON_CODE_DUPLICATE(HttpStatus.BAD_REQUEST, "COUPON_CODE_DUPLICATE", "이미 사용 중인 쿠폰 코드입니다."),
    USER_COUPON_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_COUPON_NOT_FOUND", "보유하지 않은 사용자 쿠폰입니다."),
    COUPON_MIN_ORDER_AMOUNT_NOT_MET(HttpStatus.BAD_REQUEST, "COUPON_MIN_ORDER_AMOUNT_NOT_MET", "최소 주문 금액을 충족하지 않습니다."),
    INVALID_COUPON_VALIDITY_PERIOD(HttpStatus.BAD_REQUEST, "INVALID_COUPON_VALIDITY_PERIOD", "유효 시작 일시는 유효 종료 일시보다 이전이어야 합니다."),

     /* 13. 리뷰 (Review)
     */
    ORDER_PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "ORDER_PRODUCT_NOT_FOUND", "주문 상품을 찾을 수 없습니다."),
    REVIEW_ALREADY_EXISTS(HttpStatus.BAD_REQUEST, "REVIEW_ALREADY_EXISTS", "이미 해당 주문 상품에 리뷰를 작성하셨습니다."),
    ORDER_PRODUCT_NOT_WRITABLE(HttpStatus.BAD_REQUEST, "ORDER_PRODUCT_NOT_WRITABLE", "리뷰 작성이 가능한 상태가 아닙니다. (구매 확정 완료 상품만 리뷰 작성 가능)"),
    ORDER_PRODUCT_ACCESS_DENIED(HttpStatus.FORBIDDEN, "ORDER_PRODUCT_ACCESS_DENIED", "해당 주문 상품에 대한 권한이 없습니다."),
    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "리뷰를 찾을 수 없습니다."),
    REVIEW_ACCESS_DENIED(HttpStatus.FORBIDDEN, "REVIEW_ACCESS_DENIED", "해당 리뷰에 대한 수정/삭제 권한이 없습니다."),

   /* 14. 게시글 (Post)
     */
   POST_NOT_FOUND(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "존재하지 않는 게시글입니다."),
   POST_ACCESS_DENIED(HttpStatus.FORBIDDEN, "POST_ACCESS_DENIED", "해당 게시글에 대한 권한이 없습니다."),

   /* 14-1. 쇼룸 포스트 (§24)
    * 사진·본문 미입력은 FE에서 버튼 비활성으로만 표현되지만(§24-3), API 직접 호출로 빈 게시물이
    * 생기는 것을 막기 위해 서버도 거절한다. 문구가 화면에 뜰 일은 없다.
    */
   POST_IMAGE_REQUIRED(HttpStatus.BAD_REQUEST, "POST_IMAGE_REQUIRED", "게시하려면 사진이 최소 1장 필요합니다."),
   POST_EMPTY(HttpStatus.BAD_REQUEST, "POST_EMPTY", "사진 또는 본문 중 하나는 입력해야 합니다."),
   POST_IMAGE_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "POST_IMAGE_LIMIT_EXCEEDED", "사진은 게시물당 최대 20장까지 등록할 수 있습니다."),
   POST_CONTENT_TOO_LONG(HttpStatus.BAD_REQUEST, "POST_CONTENT_TOO_LONG", "본문은 최대 2,000자까지 입력할 수 있습니다."),
   POST_ASPECT_RATIO_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "POST_ASPECT_RATIO_OUT_OF_RANGE", "사진 비율은 1.91:1 ~ 4:5 범위여야 합니다."),
   POST_NOT_EDITABLE(HttpStatus.CONFLICT, "POST_NOT_EDITABLE", "노출 중지·심사 중인 게시물은 수정할 수 없습니다."),
   POST_NOT_DELETABLE(HttpStatus.CONFLICT, "POST_NOT_DELETABLE", "이의 심사 중인 게시물은 삭제할 수 없습니다."),
   POST_ALREADY_PUBLISHED(HttpStatus.CONFLICT, "POST_ALREADY_PUBLISHED", "이미 게시된 게시물입니다."),
   POST_NOT_SUSPENDED(HttpStatus.CONFLICT, "POST_NOT_SUSPENDED", "노출 중지된 게시물이 아닙니다."),
   POST_SUSPENSION_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "POST_SUSPENSION_DETAIL_REQUIRED", "기타 사유를 선택한 경우 상세 사유는 필수입니다."),
   POST_APPEAL_NOT_FOUND(HttpStatus.NOT_FOUND, "POST_APPEAL_NOT_FOUND", "존재하지 않는 이의 신청입니다."),
   POST_APPEAL_ALREADY_SUBMITTED(HttpStatus.CONFLICT, "POST_APPEAL_ALREADY_SUBMITTED", "이의 신청은 게시물당 1회만 가능합니다."),
   POST_APPEAL_DEADLINE_PASSED(HttpStatus.CONFLICT, "POST_APPEAL_DEADLINE_PASSED", "이의 신청 기한이 지났습니다."),
   POST_APPEAL_ALREADY_REVIEWED(HttpStatus.CONFLICT, "POST_APPEAL_ALREADY_REVIEWED", "이미 심사가 끝난 이의 신청입니다."),
   POST_ORIGINAL_DOWNLOAD_UNAVAILABLE(HttpStatus.FORBIDDEN, "POST_ORIGINAL_DOWNLOAD_UNAVAILABLE", "원본을 다운로드할 수 있는 기간이 아닙니다."),

   /* 14-2. 게시물 신고 (C4 ⋯ 시트 · 하단 고지)
    * 조치(§24-5)의 입구다. 접수만 하고 자동 조치는 일어나지 않는다 — 반려가 곧 영구 삭제인 절차라
    * 자동화하면 경쟁 쇼룸을 신고로 내리는 길이 열린다.
    */
   POST_REPORT_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "POST_REPORT_DETAIL_REQUIRED", "기타 사유를 선택한 경우 상세 사유는 필수입니다."),
   POST_REPORT_SELF_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "POST_REPORT_SELF_NOT_ALLOWED", "자신의 게시물은 신고할 수 없습니다."),
   POST_REPORT_ALREADY_SUBMITTED(HttpStatus.CONFLICT, "POST_REPORT_ALREADY_SUBMITTED", "이미 신고한 게시물입니다."),
   POST_REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "POST_REPORT_NOT_FOUND", "존재하지 않는 신고입니다."),
   POST_REPORT_ALREADY_HANDLED(HttpStatus.CONFLICT, "POST_REPORT_ALREADY_HANDLED", "이미 처리가 끝난 신고입니다."),
   // 어드민 일반 게시물 모니터링 (§54 · 54 설계 2-5)
   POST_POLICY_CLAUSE_REQUIRED(HttpStatus.BAD_REQUEST, "POST_POLICY_CLAUSE_REQUIRED", "근거 규정을 선택해 주세요."),
   POST_APPEAL_REJECT_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "POST_APPEAL_REJECT_REASON_REQUIRED", "반려 사유를 입력해 주세요."),
   POST_REPORT_NOTHING_TO_CLOSE(HttpStatus.CONFLICT, "POST_REPORT_NOTHING_TO_CLOSE", "종료할 신고가 없습니다."),
   POST_SUSPENSION_NOT_CANCELABLE(HttpStatus.CONFLICT, "POST_SUSPENSION_NOT_CANCELABLE", "노출 중지 상태인 게시물만 조치를 취소할 수 있습니다."),
   POST_IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "POST_IMAGE_NOT_FOUND", "게시물에서 사진을 찾을 수 없습니다."),

   /* 15. 위시리스트 (Wishlist)
    */
   WISHLIST_ALREADY_EXISTS(HttpStatus.BAD_REQUEST, "WISHLIST_ALREADY_EXISTS", "이미 위시리스트에 추가된 항목입니다."),

   /* 16. 상품 공지 (ProductAnnouncement) */
   PRODUCT_ANNOUNCEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "PRODUCT_ANNOUNCEMENT_NOT_FOUND", "상품 공지사항을 찾을 수 없습니다."),
   PRODUCT_ANNOUNCEMENT_TARGET_REQUIRED(HttpStatus.BAD_REQUEST, "PRODUCT_ANNOUNCEMENT_TARGET_REQUIRED", "지정 노출(SPECIFIC)인 경우 대상 상품 ID가 1개 이상 필요합니다."),
   PRODUCT_ANNOUNCEMENT_TARGET_NOT_ALLOWED_FOR_ALL(HttpStatus.BAD_REQUEST, "PRODUCT_ANNOUNCEMENT_TARGET_NOT_ALLOWED_FOR_ALL", "전체 노출(ALL)인 경우 대상 상품 ID를 지정할 수 없습니다."),
   PRODUCT_NOT_FOUND_FOR_ANNOUNCEMENT(HttpStatus.BAD_REQUEST, "PRODUCT_NOT_FOUND_FOR_ANNOUNCEMENT", "존재하지 않는 상품 ID가 포함되어 있습니다."),

    /* * 17. 연결·소통 (Connection)
     */
    CONNECTION_ALREADY_EXISTS(HttpStatus.CONFLICT, "CONNECTION_ALREADY_EXISTS", "이미 연결되었거나 요청중인 상대입니다."),
    CONNECTION_NOT_FOUND(HttpStatus.NOT_FOUND, "CONNECTION_NOT_FOUND", "존재하지 않는 연결 요청입니다."),
    CONNECTION_CODE_INVALID(HttpStatus.BAD_REQUEST, "CONNECTION_CODE_INVALID", "연결코드는 영문 대문자와 숫자로만 입력할 수 있습니다."),
    CONNECTION_INVALID_STATUS(HttpStatus.CONFLICT, "CONNECTION_INVALID_STATUS", "처리할 수 없는 연결 상태입니다."),
    CONNECTION_ACCESS_DENIED(HttpStatus.FORBIDDEN, "CONNECTION_ACCESS_DENIED", "해당 연결 요청에 대한 권한이 없습니다."),
    CONNECTION_TARGET_REQUIRED(HttpStatus.BAD_REQUEST, "CONNECTION_TARGET_REQUIRED", "creatorId 또는 connectionCode 중 하나는 필수입니다."),
    CONNECTION_TARGET_AMBIGUOUS(HttpStatus.BAD_REQUEST, "CONNECTION_TARGET_AMBIGUOUS", "creatorId와 connectionCode는 동시에 지정할 수 없습니다."),
    CONNECTION_TARGET_NOT_CONNECTABLE(HttpStatus.BAD_REQUEST, "CONNECTION_TARGET_NOT_CONNECTABLE", "연결할 수 없는 상대입니다."),
    CONNECTION_ALREADY_CONNECTED(HttpStatus.CONFLICT, "CONNECTION_ALREADY_CONNECTED", "이미 연결된 상대입니다. 스레드에서 이어가 주세요."),
    CONNECTION_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "CONNECTION_REQUEST_NOT_FOUND", "존재하지 않는 연결 요청입니다."),
    CONNECTION_REQUEST_CANCELED(HttpStatus.GONE, "CONNECTION_REQUEST_CANCELED", "브랜드가 요청을 취소했어요."),
    CONNECTION_REQUEST_EXPIRED(HttpStatus.CONFLICT, "CONNECTION_REQUEST_EXPIRED", "회신 기한이 지난 요청입니다."),
    CONNECTION_REQUEST_NOT_PENDING(HttpStatus.CONFLICT, "CONNECTION_REQUEST_NOT_PENDING", "이미 처리된 연결 요청입니다."),
    CONNECTION_REQUEST_ATTACHMENT_INVALID(HttpStatus.BAD_REQUEST, "CONNECTION_REQUEST_ATTACHMENT_INVALID", "첨부는 PDF · JPG · PNG 파일만, 1개 20MB까지 3개까지 올릴 수 있어요."),

    /* * 17-1. 공구 제안서 (Proposal · 61 설계서 11절)
     */
    PROPOSAL_NOT_FOUND(HttpStatus.NOT_FOUND, "PROPOSAL_NOT_FOUND", "제안서를 찾을 수 없습니다."),
    PROPOSAL_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "PROPOSAL_LIMIT_EXCEEDED", "제안서는 10개까지 만들 수 있어요."),
    PROPOSAL_VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "PROPOSAL_VALIDATION_FAILED", "고칠 곳이 있어요."),
    PROPOSAL_NOTE_CONTACT_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "PROPOSAL_NOTE_CONTACT_NOT_ALLOWED", "연락처는 담당자 칸에 적어 주세요."),
    PROPOSAL_VERSION_CONFLICT(HttpStatus.CONFLICT, "PROPOSAL_VERSION_CONFLICT", "다른 곳에서 먼저 고쳤어요. 새로 불러와 주세요."),
    PROPOSAL_ITEMS_INVALID(HttpStatus.CONFLICT, "PROPOSAL_ITEMS_INVALID", "상품을 고쳐야 보낼 수 있어요."),
    PROPOSAL_ALREADY_PENDING(HttpStatus.CONFLICT, "PROPOSAL_ALREADY_PENDING", "이 제안서의 답을 기다리는 중이에요."),
    PROPOSAL_SEND_NOT_FOUND(HttpStatus.NOT_FOUND, "PROPOSAL_SEND_NOT_FOUND", "보낸 제안을 찾을 수 없습니다."),
    PROPOSAL_SEND_NOT_PENDING(HttpStatus.CONFLICT, "PROPOSAL_SEND_NOT_PENDING", "이미 답했거나 끝난 제안이에요."),
    /** 수락하려는 사이 브랜드가 제안서를 고침(71 계획 3-10) — 새 내용을 보고 다시 답한다. */
    PROPOSAL_CONTENT_CHANGED(HttpStatus.CONFLICT, "PROPOSAL_CONTENT_CHANGED", "브랜드가 조금 전에 제안서를 수정했어요. 새 내용을 확인하고 답해 주세요."),
    PROPOSAL_REPLY_EXPIRED(HttpStatus.CONFLICT, "PROPOSAL_REPLY_EXPIRED", "회신 기한이 지났어요."),
    PROPOSAL_ANSWER_IN_REQUEST_INBOX(HttpStatus.CONFLICT, "PROPOSAL_ANSWER_IN_REQUEST_INBOX", "연결 요청함에서 답해 주세요."),
    PROPOSAL_INVITE_CLOSED(HttpStatus.CONFLICT, "PROPOSAL_INVITE_CLOSED", "더 이상 답할 수 없는 제안이에요."),
    /** 공용 링크를 닫은 제안서 — [새 링크 만들기]로만 다시 연다(68 계획 · AK-52). */
    PROPOSAL_PUBLIC_LINK_CLOSED(HttpStatus.CONFLICT, "PROPOSAL_PUBLIC_LINK_CLOSED", "공용 링크를 닫았어요. 새 링크를 만들어 주세요."),
    /** 연락처 받기가 꺼져 있음 · 쇼룸 판매 제안(69 계획 3-9). */
    PROPOSAL_CONTACT_CLOSED(HttpStatus.CONFLICT, "PROPOSAL_CONTACT_CLOSED", "지금은 연락처를 받지 않아요."),
    PROPOSAL_CONTACT_NOT_FOUND(HttpStatus.NOT_FOUND, "PROPOSAL_CONTACT_NOT_FOUND", "연락처를 찾을 수 없습니다."),
    PROPOSAL_PDF_GENERATION_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "PROPOSAL_PDF_GENERATION_FAILED", "제안서 PDF 를 만들지 못했어요. 잠시 뒤 다시 받아 주세요."),
    PROPOSAL_IMPORT_NOT_ALLOWED(HttpStatus.CONFLICT, "PROPOSAL_IMPORT_NOT_ALLOWED", "수락한 제안만 계약으로 가져올 수 있어요."),
    /** 공구 전용 링크로 파는 제안은 쇼룸에서 계약하지 않는다(AK-83). */
    PROPOSAL_CONTRACT_NOT_ALLOWED(HttpStatus.CONFLICT, "PROPOSAL_CONTRACT_NOT_ALLOWED", "공구 전용 링크로 판매하는 제안은 계약을 만들지 않아요."),
    CONNECTION_NOT_CONNECTED(HttpStatus.CONFLICT, "CONNECTION_NOT_CONNECTED", "연결된 상대에게만 스레드로 보낼 수 있어요."),

    /* * 18. 소통 스레드 (Message)
     */
    THREAD_NOT_FOUND(HttpStatus.NOT_FOUND, "THREAD_NOT_FOUND", "존재하지 않는 스레드입니다."),
    THREAD_ACCESS_DENIED(HttpStatus.FORBIDDEN, "THREAD_ACCESS_DENIED", "해당 스레드에 대한 권한이 없습니다."),
    THREAD_DORMANT(HttpStatus.CONFLICT, "THREAD_DORMANT", "연결이 해제된 스레드입니다. 열람만 가능합니다."),
    THREAD_READ_ONLY(HttpStatus.CONFLICT, "THREAD_READ_ONLY", "탈퇴한 회원의 채널에는 메시지를 보낼 수 없습니다."),
    MESSAGE_CARD_NOT_FOUND(HttpStatus.NOT_FOUND, "MESSAGE_CARD_NOT_FOUND", "요청 카드를 찾을 수 없습니다."),
    /** 요청 이름과 맞지 않거나 그 회원의 것이 아닌 대상(68 계획 AJ-51 ②). */
    MESSAGE_REQUEST_TARGET_INVALID(HttpStatus.BAD_REQUEST, "MESSAGE_REQUEST_TARGET_INVALID", "요청 대상을 확인할 수 없습니다."),
    MESSAGE_REPLY_TARGET_INVALID(HttpStatus.BAD_REQUEST, "MESSAGE_REPLY_TARGET_INVALID", "답할 수 있는 요청이 아닙니다."),
    /** 다른 운영자가 먼저 답한 요청 — 그 답변 · 운영자 · 시각을 함께 내린다(68 계획 AJ-51 ③). */
    MESSAGE_REQUEST_ALREADY_ANSWERED(HttpStatus.CONFLICT, "MESSAGE_REQUEST_ALREADY_ANSWERED", "이미 답변한 요청입니다."),
    THREAD_NOTHING_TO_CONFIRM(HttpStatus.CONFLICT, "THREAD_NOTHING_TO_CONFIRM", "확인할 메시지가 없습니다."),
    THREAD_CONFIRM_NOT_FOUND(HttpStatus.CONFLICT, "THREAD_CONFIRM_NOT_FOUND", "취소할 확인 완료가 없습니다."),
    BROADCAST_RECIPIENT_REQUIRED(HttpStatus.BAD_REQUEST, "BROADCAST_RECIPIENT_REQUIRED", "받을 수 있는 회원이 없습니다."),
    BROADCAST_NOT_FOUND(HttpStatus.NOT_FOUND, "BROADCAST_NOT_FOUND", "전체 메시지를 찾을 수 없습니다."),
    QUICK_REPLY_NOT_FOUND(HttpStatus.NOT_FOUND, "QUICK_REPLY_NOT_FOUND", "자주 쓰는 답변을 찾을 수 없습니다."),
    MESSAGE_EMPTY(HttpStatus.BAD_REQUEST, "MESSAGE_EMPTY", "메시지 내용 또는 첨부 중 하나는 필요합니다."),
    ATTACHMENT_COUNT_EXCEEDED(HttpStatus.BAD_REQUEST, "ATTACHMENT_COUNT_EXCEEDED", "첨부는 메시지 1건당 최대 20개까지 가능합니다."),
    ATTACHMENT_SIZE_EXCEEDED(HttpStatus.BAD_REQUEST, "ATTACHMENT_SIZE_EXCEEDED", "첨부 총 용량은 메시지 1건당 500MB를 초과할 수 없습니다."),
    ATTACHMENT_EXTENSION_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "ATTACHMENT_EXTENSION_NOT_ALLOWED", "허용되지 않는 파일 형식입니다."),
    ATTACHMENT_NOT_UPLOADED(HttpStatus.BAD_REQUEST, "ATTACHMENT_NOT_UPLOADED", "업로드가 완료되지 않은 첨부입니다."),
    ATTACHMENT_ACCESS_DENIED(HttpStatus.FORBIDDEN, "ATTACHMENT_ACCESS_DENIED", "해당 첨부에 대한 권한이 없습니다."),
    ATTACHMENT_ALREADY_ATTACHED(HttpStatus.CONFLICT, "ATTACHMENT_ALREADY_ATTACHED", "이미 다른 메시지에 연결된 첨부입니다."),

    /* * 19. 브랜드 기본정보 · 변경 요청 (Brand Basic Info / Change Request, §15·§16)
     */
    CHANGE_REQUEST_ALREADY_PENDING(HttpStatus.CONFLICT, "CHANGE_REQUEST_ALREADY_PENDING", "이미 검토 중인 변경 요청이 있습니다."),
    CHANGE_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "CHANGE_REQUEST_NOT_FOUND", "존재하지 않는 변경 요청입니다."),
    CHANGE_REQUEST_NOT_PENDING(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_NOT_PENDING", "검토 대기 상태인 요청만 처리할 수 있습니다."),
    CHANGE_REQUEST_ACCESS_DENIED(HttpStatus.FORBIDDEN, "CHANGE_REQUEST_ACCESS_DENIED", "해당 변경 요청에 대한 권한이 없습니다."),
    CHANGE_REQUEST_FIELD_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_FIELD_NOT_ALLOWED", "요청할 수 없는 항목입니다."),
    CHANGE_REQUEST_VALUE_UNCHANGED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_VALUE_UNCHANGED", "현재 값과 동일한 항목은 요청할 수 없습니다."),
    CHANGE_REQUEST_ITEMS_REQUIRED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_ITEMS_REQUIRED", "변경 항목을 선택해주세요."),
    CHANGE_REQUEST_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_REASON_REQUIRED", "변경 사유를 입력해주세요."),
    CHANGE_REQUEST_EVIDENCE_REQUIRED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_EVIDENCE_REQUIRED", "증빙 서류를 첨부해주세요."),
    CHANGE_REQUEST_REJECT_REASON_TYPE_MISMATCH(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_REJECT_REASON_TYPE_MISMATCH", "해당 유형에 사용할 수 없는 반려 사유입니다."),
    CHANGE_REQUEST_REJECT_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_REJECT_DETAIL_REQUIRED", "기타 사유를 선택한 경우 상세 사유는 필수입니다."),
    // 인플루언서 사업자 구분 변경 편입(16 rev.7 · 50 설계서 10절 · 구현 계획서 2-2)
    CHANGE_REQUEST_TYPE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "CHANGE_REQUEST_TYPE_NOT_ALLOWED", "요청할 수 없는 변경 유형입니다."),
    CHANGE_REQUEST_BUSINESS_TYPE_MISMATCH(HttpStatus.CONFLICT, "CHANGE_REQUEST_BUSINESS_TYPE_MISMATCH", "현재 사업자 구분에서는 요청할 수 없습니다. 새로고침 후 다시 시도해 주세요."),
    /** 사업자 여부 · 과세유형 변경 요청은 한 번에 하나(2026-12-10 2-3) — 메시지에 대기 중인 요청 종류를 싣는다. 계좌 변경은 병행 가능. */
    CHANGE_REQUEST_PROFILE_PENDING(HttpStatus.CONFLICT, "CHANGE_REQUEST_PROFILE_PENDING", "확인 중인 사업자 정보 변경 요청이 있어 새로 요청할 수 없습니다."),
    /** 지급 예정 정산이 있으면 계좌 변경 불가(2026-12-10 2-3) — 메시지에 건수 · 금액 · 입금 예정일을 싣는다. */
    CHANGE_REQUEST_ACCOUNT_LOCKED(HttpStatus.CONFLICT, "CHANGE_REQUEST_ACCOUNT_LOCKED", "지급 예정인 정산이 있어 지금은 계좌를 변경할 수 없습니다."),
    CREATOR_TAX_TYPE_REQUIRED(HttpStatus.BAD_REQUEST, "CREATOR_TAX_TYPE_REQUIRED", "사업자는 과세유형을 선택해 주세요."),
    /** AK-42 — 주민등록번호 앞 6자리 + 7번째 숫자로 구한 생년월일 ≠ 본인인증 생년월일. */
    CREATOR_RESIDENT_NUMBER_BIRTHDAY_MISMATCH(HttpStatus.BAD_REQUEST, "CREATOR_RESIDENT_NUMBER_BIRTHDAY_MISMATCH", "본인인증한 생년월일과 달라요. 주민등록번호를 다시 확인해 주세요."),
    CREATOR_TAX_TYPE_NOT_PENDING(HttpStatus.CONFLICT, "CREATOR_TAX_TYPE_NOT_PENDING", "확인 중인 과세유형이 아닙니다."),
    CHANGE_REQUEST_PG_RESYNC_PENDING(HttpStatus.CONFLICT, "CHANGE_REQUEST_PG_RESYNC_PENDING", "PG 셀러가 연결된 인플루언서의 사업자 구분 변경은 PG 재등록 절차가 준비된 뒤 승인할 수 있습니다."),
    EMAIL_CHANGE_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "EMAIL_CHANGE_LIMIT_EXCEEDED", "로그인 이메일은 월 1회만 변경할 수 있습니다."),
    NEW_PASSWORD_CONFIRM_MISMATCH(HttpStatus.BAD_REQUEST, "NEW_PASSWORD_CONFIRM_MISMATCH", "비밀번호가 일치하지 않습니다."),

    /* * 20. 쇼룸 관리 (Showroom, §22)
     */
    INVALID_BRAND_NAME_FORMAT(HttpStatus.BAD_REQUEST, "INVALID_BRAND_NAME_FORMAT", "브랜드명은 2~20자, 한글 · 영문 · 숫자 · 공백만 쓸 수 있어요."),
    INVALID_SHOWROOM_NAME_FORMAT(HttpStatus.BAD_REQUEST, "INVALID_SHOWROOM_NAME_FORMAT", "쇼룸명은 2~20자, 한글·영문·숫자·공백만 사용할 수 있습니다."),
    SHOWROOM_INTRODUCTION_TOO_LONG(HttpStatus.BAD_REQUEST, "SHOWROOM_INTRODUCTION_TOO_LONG", "쇼룸 소개글은 최대 50자까지 입력할 수 있습니다."),
    INVALID_INSTAGRAM_URL(HttpStatus.BAD_REQUEST, "INVALID_INSTAGRAM_URL", "https://로 시작하는 올바른 URL을 입력해 주세요."),
    SHOWROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "SHOWROOM_NOT_FOUND", "존재하지 않는 쇼룸입니다."),

    /* * 21. 계약 관리 (Contract, §25~§28)
     */
    CONTRACT_REVIEW_NOT_PENDING(HttpStatus.CONFLICT, "CONTRACT_REVIEW_NOT_PENDING", "검토 대기 상태의 계약이 아닙니다."),
    CONTRACT_SIGNATURE_TIME_INVALID(HttpStatus.BAD_REQUEST, "CONTRACT_SIGNATURE_TIME_INVALID", "발송 일시·서명 기한의 순서가 올바르지 않습니다."),
    CONTRACT_CHECKLIST_REQUIRED(HttpStatus.BAD_REQUEST, "CONTRACT_CHECKLIST_REQUIRED", "모두싸인 처리 확인이 필요합니다."),
    CONTRACT_REJECT_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "CONTRACT_REJECT_DETAIL_REQUIRED", "브랜드에게 전달할 설명을 입력해 주세요."),
    CONTRACT_SIGNATURE_UPDATE_LOCKED(HttpStatus.CONFLICT, "CONTRACT_SIGNATURE_UPDATE_LOCKED", "성립된 계약의 서명 기록은 변경할 수 없습니다."),
    CONTRACT_DOCUMENT_REQUIRED(HttpStatus.CONFLICT, "CONTRACT_DOCUMENT_REQUIRED", "서명 PDF와 감사추적인증서가 모두 필요합니다."),
    CONTRACT_DOCUMENT_LOCKED(HttpStatus.CONFLICT, "CONTRACT_DOCUMENT_LOCKED", "성립된 계약의 문서는 변경할 수 없습니다."),
    CONTRACT_EXPIRE_NOT_DUE(HttpStatus.CONFLICT, "CONTRACT_EXPIRE_NOT_DUE", "서명 기한이 지나지 않았습니다."),
    CONTRACT_SIGNATURE_DEADLINE_PASSED(HttpStatus.CONFLICT, "CONTRACT_SIGNATURE_DEADLINE_PASSED", "서명 기한이 지나 계약이 성립하지 않습니다. 기한 후 서명은 입력할 수 없습니다."),
    CONTRACT_DOCUMENT_INVALID(HttpStatus.BAD_REQUEST, "CONTRACT_DOCUMENT_INVALID", "업로드한 PDF 문서 정보를 확인해 주세요."),
    CONTRACT_PDF_INCOMPLETE(HttpStatus.CONFLICT, "CONTRACT_PDF_INCOMPLETE", "계약서에 확정되지 않은 내용이 있어 만들 수 없습니다. 반려한 뒤 다시 제출받아 주세요."),
    CONTRACT_PDF_GENERATION_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "CONTRACT_PDF_GENERATION_FAILED", "계약서 생성에 실패했습니다. 다시 시도해 주세요."),
    CONTRACT_NOT_FOUND(HttpStatus.NOT_FOUND, "CONTRACT_NOT_FOUND", "존재하지 않는 계약입니다."),
    CONTRACT_NOT_OWNED_BY_SELLER(HttpStatus.FORBIDDEN, "CONTRACT_NOT_OWNED_BY_SELLER", "해당 브랜드의 계약이 아닙니다."),
    CONTRACT_EDIT_LOCKED(HttpStatus.CONFLICT, "CONTRACT_EDIT_LOCKED", "검토 요청 후에는 수정할 수 없습니다."),
    CONTRACT_STATUS_CONFLICT(HttpStatus.CONFLICT, "CONTRACT_STATUS_CONFLICT", "계약 상태가 이미 변경되었습니다. 새로고침 후 다시 시도해 주세요."),
    CONTRACT_MODIFIED_ELSEWHERE(HttpStatus.CONFLICT, "CONTRACT_MODIFIED_ELSEWHERE", "다른 곳에서 먼저 저장되었습니다."),
    CONTRACT_WARNING_MISMATCH(HttpStatus.CONFLICT, "CONTRACT_WARNING_MISMATCH", "확인한 주의 항목이 현재 내용과 다릅니다. 다시 확인해 주세요."),
    CONTRACT_COUNTERPARTY_NOT_CONNECTED(HttpStatus.BAD_REQUEST, "CONTRACT_COUNTERPARTY_NOT_CONNECTED", "연결됨 상태인 상대만 선택할 수 있습니다."),
    CONTRACT_COUNTERPARTY_FIXED(HttpStatus.BAD_REQUEST, "CONTRACT_COUNTERPARTY_FIXED", "스레드에서 시작한 계약은 상대를 바꿀 수 없습니다."),
    CONTRACT_PRODUCT_NOT_DISPLAYED(HttpStatus.BAD_REQUEST, "CONTRACT_PRODUCT_NOT_DISPLAYED", "진열 상태인 상품만 선택할 수 있습니다."),
    CONTRACT_PRODUCT_NOT_OWNED(HttpStatus.BAD_REQUEST, "CONTRACT_PRODUCT_NOT_OWNED", "해당 브랜드의 상품이 아닙니다."),
    CONTRACT_ITEM_OPTION_NOT_OF_PRODUCT(HttpStatus.BAD_REQUEST, "CONTRACT_ITEM_OPTION_NOT_OF_PRODUCT", "선택한 상품의 옵션이 아닙니다."),
    CONTRACT_ITEM_OPTION_DUPLICATED(HttpStatus.BAD_REQUEST, "CONTRACT_ITEM_OPTION_DUPLICATED", "같은 옵션이 두 번 입력되었습니다."),
    CONTRACT_FIXED_FEE_NOTICE_REQUIRED(HttpStatus.BAD_REQUEST, "CONTRACT_FIXED_FEE_NOTICE_REQUIRED", "원고료(고정 지급) 지급 조건 확인이 필요합니다."),
    CONTRACT_GROUP_BUY_ALREADY_CREATED(HttpStatus.CONFLICT, "CONTRACT_GROUP_BUY_ALREADY_CREATED", "이미 공구가 생성된 계약입니다."),
    CONTRACT_DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "CONTRACT_DOCUMENT_NOT_FOUND", "체결 문서가 아직 등록되지 않았습니다."),
    /* 하드 검증 H1~H8 실패. 응답 바디에 위반 항목 목록(hardViolations)이 함께 실린다(설계서 2-2·2-4). */
    CONTRACT_VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "CONTRACT_VALIDATION_FAILED", "계약 내용을 다시 확인해 주세요."),
    CONTRACT_CANCEL_REASON_MEMO_REQUIRED(HttpStatus.BAD_REQUEST, "CONTRACT_CANCEL_REASON_MEMO_REQUIRED", "기타 사유는 상세 설명이 필요합니다."),
    /* 요청자·경로·시각 조합 위반. 어느 값이 문제인지는 message로 알린다(28-1 수정계획 1-3). */
    CONTRACT_CANCEL_REQUESTER_INVALID(HttpStatus.BAD_REQUEST, "CONTRACT_CANCEL_REQUESTER_INVALID", "취소 요청자 정보를 다시 확인해 주세요."),
    CONTRACT_NOT_DUPLICABLE(HttpStatus.CONFLICT, "CONTRACT_NOT_DUPLICABLE", "종료되었거나 체결된 계약만 같은 조건으로 다시 작성할 수 있습니다."),
    CONTRACT_CLAUSE_VERSION_NOT_FOUND(HttpStatus.NOT_FOUND, "CONTRACT_CLAUSE_VERSION_NOT_FOUND", "시행중인 표준 조항이 없습니다."),

    // ── §27 쇼룸 스튜디오 계약 관리 ────────────────────────────────────────────
    // CONTRACT_NOT_RECEIVED의 문구가 CONTRACT_NOT_FOUND와 같다(설계서 7). 미도착과 부재를
    // 화면에서 구분할 수 없어야 하기 때문이다 — 403을 주면 인플루언서가 「브랜드가 내 앞으로
    // 계약을 작성 중」이라는 사실을, 반려된 계약이라면 「운영자에게 막혔다」까지 알게 된다.
    // 코드를 따로 두는 것은 서버 로그에서만 구분하기 위해서다 — 전자는 정상 동작이고
    // 후자는 잘못된 링크라 운영상 의미가 완전히 다르다.
    CONTRACT_NOT_RECEIVED(HttpStatus.NOT_FOUND, "CONTRACT_NOT_RECEIVED", "존재하지 않는 계약입니다."),
    CONTRACT_ALREADY_SIGNED(HttpStatus.CONFLICT, "CONTRACT_ALREADY_SIGNED", "이미 서명한 계약은 거절할 수 없습니다."),
    CONTRACT_DECLINE_NOT_ALLOWED(HttpStatus.CONFLICT, "CONTRACT_DECLINE_NOT_ALLOWED", "지금은 거절할 수 없는 상태입니다."),
    CONTRACT_RESEND_NOT_ALLOWED(HttpStatus.CONFLICT, "CONTRACT_RESEND_NOT_ALLOWED", "서명이 필요한 계약에서만 요청할 수 있습니다."),

    // ── §29·§30 공구 관리 ────────────────────────────────────────────────────
    // 필수 미입력은 FE에서 버튼 비활성이다(§30-5). 서버의 400은 규칙 위반 또는 FE 우회 호출뿐이다.
    GROUP_BUY_NOT_FOUND(HttpStatus.NOT_FOUND, "GROUP_BUY_NOT_FOUND", "존재하지 않는 공구입니다."),
    GROUP_BUY_NOT_OWNED_BY_SELLER(HttpStatus.FORBIDDEN, "GROUP_BUY_NOT_OWNED_BY_SELLER", "해당 브랜드의 공구가 아닙니다."),
    GROUP_BUY_STATUS_CONFLICT(HttpStatus.CONFLICT, "GROUP_BUY_STATUS_CONFLICT", "공구 상태가 이미 변경되었습니다. 새로고침 후 다시 시도해 주세요."),
    GROUP_BUY_ACTION_NOT_ALLOWED(HttpStatus.CONFLICT, "GROUP_BUY_ACTION_NOT_ALLOWED", "지금 상태에서는 요청할 수 없습니다."),
    GROUP_BUY_STOCK_ALREADY_CONFIRMED(HttpStatus.CONFLICT, "GROUP_BUY_STOCK_ALREADY_CONFIRMED", "이미 최소 준비 물량 확보를 확인했습니다."),
    GROUP_BUY_EXTENSION_ALREADY_USED(HttpStatus.CONFLICT, "GROUP_BUY_EXTENSION_ALREADY_USED", "기간 연장은 공구당 1회만 요청할 수 있습니다."),
    GROUP_BUY_EXTENSION_WINDOW_CLOSED(HttpStatus.CONFLICT, "GROUP_BUY_EXTENSION_WINDOW_CLOSED", "공구 종료 12시간 전까지만 연장을 요청할 수 있습니다."),
    GROUP_BUY_EXTENSION_EXCEEDS_LIMIT(HttpStatus.BAD_REQUEST, "GROUP_BUY_EXTENSION_EXCEEDS_LIMIT", "총 공구 기간은 30일을 넘을 수 없습니다."),
    GROUP_BUY_REQUEST_ALREADY_PENDING(HttpStatus.CONFLICT, "GROUP_BUY_REQUEST_ALREADY_PENDING", "검토 중인 요청이 있어 추가로 요청할 수 없습니다."),
    GROUP_BUY_REASON_MEMO_REQUIRED(HttpStatus.BAD_REQUEST, "GROUP_BUY_REASON_MEMO_REQUIRED", "기타 사유를 선택하면 메모를 입력해야 합니다."),
    GROUP_BUY_APPEAL_NOT_OPEN(HttpStatus.CONFLICT, "GROUP_BUY_APPEAL_NOT_OPEN", "의견을 낼 수 있는 중단 예고가 없습니다."),
    GROUP_BUY_APPEAL_ALREADY_SUBMITTED(HttpStatus.CONFLICT, "GROUP_BUY_APPEAL_ALREADY_SUBMITTED", "이미 의견을 제출했습니다."),
    GROUP_BUY_APPEAL_DEADLINE_PASSED(HttpStatus.CONFLICT, "GROUP_BUY_APPEAL_DEADLINE_PASSED", "의견 제출 기한이 지났습니다."),
    GROUP_BUY_APPEAL_ATTACHMENT_INVALID(HttpStatus.BAD_REQUEST, "GROUP_BUY_APPEAL_ATTACHMENT_INVALID", "PNG · JPG · PDF 10MB 이하 파일만 첨부할 수 있습니다."),
    GROUP_BUY_ISSUE_ALREADY_OPEN(HttpStatus.CONFLICT, "GROUP_BUY_ISSUE_ALREADY_OPEN", "이미 진행 중인 이슈가 있습니다."),
    GROUP_BUY_FULFILLMENT_ALREADY_CHECKED(HttpStatus.CONFLICT, "GROUP_BUY_FULFILLMENT_ALREADY_CHECKED", "이미 이행 확인을 제출했습니다."),
    GROUP_BUY_FULFILLMENT_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "GROUP_BUY_FULFILLMENT_REASON_REQUIRED", "미이행 사유를 입력해 주세요."),
    // 이슈·미이행 3자 스레드는 연결·소통의 스레드 모델 변경이 선행돼야 한다(설계서 5-3). 그 전까지 이 코드로 막는다.
    GROUP_BUY_THREAD_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "GROUP_BUY_THREAD_UNAVAILABLE", "지금은 스레드를 열 수 없습니다. 운영자에게 문의해 주세요."),

    // 쇼룸 스튜디오 공구 관리(31 설계 7절)
    // 남의 공구는 403이 아니라 404 GROUP_BUY_NOT_FOUND 다 — 공구번호가 추측 가능해 403이나 별도 코드는 「그 번호의 공구가 있다」를
    // 알려준다(31 설계 0-4). 구분은 CreatorGroupBuyReader 의 서버 로그로만 한다.
    GROUP_BUY_POST_NOT_WRITABLE(HttpStatus.CONFLICT, "GROUP_BUY_POST_NOT_WRITABLE", "지금은 게시물을 작성할 수 없습니다."),
    GROUP_BUY_POST_UNDER_REVIEW(HttpStatus.CONFLICT, "GROUP_BUY_POST_UNDER_REVIEW", "검토 중에는 게시물을 수정할 수 없습니다."),
    GROUP_BUY_POST_NOT_EDITABLE(HttpStatus.CONFLICT, "GROUP_BUY_POST_NOT_EDITABLE", "지금 상태에서는 게시물을 수정할 수 없습니다."),
    CLAIM_OVERTURN_NOT_APPLICABLE(HttpStatus.CONFLICT, "CLAIM_OVERTURN_NOT_APPLICABLE", "착불(브랜드 책임)로 신청한 건만 사유를 번복할 수 있습니다."),
    CLAIM_OVERTURN_EVIDENCE_REQUIRED(HttpStatus.BAD_REQUEST, "CLAIM_OVERTURN_EVIDENCE_REQUIRED", "판정 근거 설명과 증빙 사진을 입력해 주세요."),
    REFUND_TRANSFER_ACCOUNT_REQUIRED(HttpStatus.BAD_REQUEST, "REFUND_TRANSFER_ACCOUNT_REQUIRED", "송금한 계좌(은행 · 계좌번호 · 예금주)와 송금 완료 확인이 필요합니다."),
    REFUND_TRANSFER_NOT_PENDING(HttpStatus.CONFLICT, "REFUND_TRANSFER_NOT_PENDING", "송금 대기 중인 환급 항목이 아닙니다."),
    GROUP_BUY_POST_TITLE_LOCKED(HttpStatus.BAD_REQUEST, "GROUP_BUY_POST_TITLE_LOCKED", "판매 중인 공구 게시물은 본문만 수정할 수 있습니다."),
    GROUP_BUY_POST_EMPTY_DRAFT(HttpStatus.BAD_REQUEST, "GROUP_BUY_POST_EMPTY_DRAFT", "제목이나 본문 중 하나는 입력해 주세요."),
    GROUP_BUY_POST_REQUIRED_FIELD(HttpStatus.BAD_REQUEST, "GROUP_BUY_POST_REQUIRED_FIELD", "제목과 본문을 모두 입력해 주세요."),
    GROUP_BUY_POST_TOO_LONG(HttpStatus.BAD_REQUEST, "GROUP_BUY_POST_TOO_LONG", "제목은 40자, 본문은 2,000자까지 입력할 수 있습니다."),
    GROUP_BUY_EXTENSION_NOT_PENDING(HttpStatus.CONFLICT, "GROUP_BUY_EXTENSION_NOT_PENDING", "응답할 연장 요청이 없습니다."),
    GROUP_BUY_EXTENSION_RESPONSE_CLOSED(HttpStatus.CONFLICT, "GROUP_BUY_EXTENSION_RESPONSE_CLOSED", "공구 종료 시각이 지나 연장 요청에 응답할 수 없습니다."),

    // 어드민 공구 관리(32 설계 10절)
    // *_REQUIRED · SCHEDULE_INVALID · EXECUTION_NOT_DUE는 FE가 버튼을 비활성으로 그리면 보이지 않는 에러다 — 그래도 서버가 막는다.
    // CHANGED_SINCE_VIEW만은 운영자에게 보이는 게 정상이다 — 경합의 정상 결과이고 문구가 다음 행동을 말한다.
    GROUP_BUY_OPEN_REVIEW_NOT_PENDING(HttpStatus.CONFLICT, "GROUP_BUY_OPEN_REVIEW_NOT_PENDING", "오픈 승인 대기 중인 게시물이 아닙니다."),
    GROUP_BUY_REJECT_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "GROUP_BUY_REJECT_DETAIL_REQUIRED", "인플루언서에게 전달할 설명을 입력해 주세요."),
    GROUP_BUY_POST_NOT_HIDEABLE(HttpStatus.CONFLICT, "GROUP_BUY_POST_NOT_HIDEABLE", "지금 상태에서는 게시물을 숨길 수 없습니다."),
    GROUP_BUY_POST_ALREADY_HIDDEN(HttpStatus.CONFLICT, "GROUP_BUY_POST_ALREADY_HIDDEN", "이미 노출 중지된 게시물입니다."),
    GROUP_BUY_POST_NOT_HIDDEN(HttpStatus.CONFLICT, "GROUP_BUY_POST_NOT_HIDDEN", "노출 중지 상태인 게시물이 아닙니다."),
    GROUP_BUY_POST_CHANGED_SINCE_VIEW(HttpStatus.CONFLICT, "GROUP_BUY_POST_CHANGED_SINCE_VIEW", "확인하신 뒤 게시물이 수정되었습니다. 최신 본문을 확인한 후 다시 시도해 주세요."),
    GROUP_BUY_REQUEST_DECIDE_FIRST(HttpStatus.CONFLICT, "GROUP_BUY_REQUEST_DECIDE_FIRST", "검토 중인 요청을 먼저 판정해 주세요."),
    GROUP_BUY_SUSPENSION_ALREADY_NOTICED(HttpStatus.CONFLICT, "GROUP_BUY_SUSPENSION_ALREADY_NOTICED", "이미 보낸 중단 예고가 있습니다."),
    GROUP_BUY_SUSPENSION_SCHEDULE_INVALID(HttpStatus.BAD_REQUEST, "GROUP_BUY_SUSPENSION_SCHEDULE_INVALID", "중단 예정 일시·의견 제출 기한이 규정을 충족하지 않습니다."),
    GROUP_BUY_SUSPENSION_NOT_NOTICED(HttpStatus.CONFLICT, "GROUP_BUY_SUSPENSION_NOT_NOTICED", "진행 중인 중단 예고가 없습니다."),
    GROUP_BUY_SUSPENSION_EXECUTION_NOT_DUE(HttpStatus.CONFLICT, "GROUP_BUY_SUSPENSION_EXECUTION_NOT_DUE", "중단 예정 일시가 되지 않았습니다."),
    GROUP_BUY_CHANGE_REQUEST_NOT_PENDING(HttpStatus.CONFLICT, "GROUP_BUY_CHANGE_REQUEST_NOT_PENDING", "검토 중인 요청이 아닙니다."),
    GROUP_BUY_DECISION_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "GROUP_BUY_DECISION_REASON_REQUIRED", "양측에 전달할 사유를 입력해 주세요."),
    GROUP_BUY_SETTLEMENT_NOT_READY(HttpStatus.CONFLICT, "GROUP_BUY_SETTLEMENT_NOT_READY", "정산 확인 조건이 충족되지 않았습니다."),
    GROUP_BUY_APPEAL_ATTACHMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "GROUP_BUY_APPEAL_ATTACHMENT_NOT_FOUND", "존재하지 않는 의견 첨부입니다."),
    GROUP_BUY_FULFILLMENT_NOT_AGREED(HttpStatus.CONFLICT, "GROUP_BUY_FULFILLMENT_NOT_AGREED", "양측 합의 전에는 정산 보류를 해제할 수 없습니다."),

    // 주문·결제 (결제 계획서 5-8). ORDER_ACCESS_DENIED는 문의 주문 소유 검증에서 앞당겨 만들었다(3절).
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "주문을 찾을 수 없습니다."),
    ORDER_ITEMS_EMPTY(HttpStatus.BAD_REQUEST, "ORDER_ITEMS_EMPTY", "주문할 상품이 없습니다."),
    ORDER_ADDRESS_REQUIRED(HttpStatus.BAD_REQUEST, "ORDER_ADDRESS_REQUIRED", "배송지를 선택해 주세요."),
    ORDER_AMOUNT_CHANGED(HttpStatus.CONFLICT, "ORDER_AMOUNT_CHANGED", "상품 가격 또는 배송비가 변경되었습니다. 주문서를 다시 확인해 주세요."),
    ORDER_ALREADY_CLOSED(HttpStatus.CONFLICT, "ORDER_ALREADY_CLOSED", "이미 만료되었거나 취소된 주문입니다."),
    ORDER_NOT_CANCELLABLE(HttpStatus.CONFLICT, "ORDER_NOT_CANCELLABLE", "지금 상태에서는 주문을 취소할 수 없습니다."),
    PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "결제 정보를 찾을 수 없습니다."),
    PAYMENT_METHOD_UNAVAILABLE(HttpStatus.BAD_REQUEST, "PAYMENT_METHOD_UNAVAILABLE", "현재 이용할 수 없는 결제수단입니다."),
    PAYMENT_ALREADY_IN_PROGRESS(HttpStatus.CONFLICT, "PAYMENT_ALREADY_IN_PROGRESS", "진행 중인 결제가 있습니다. 잠시 후 다시 시도해 주세요."),
    PAYMENT_CANCEL_IN_PROGRESS(HttpStatus.CONFLICT, "PAYMENT_CANCEL_IN_PROGRESS", "이미 취소 처리 중인 주문입니다."),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.CONFLICT, "PAYMENT_AMOUNT_MISMATCH", "결제 금액이 주문 금액과 일치하지 않아 결제가 취소되었습니다."),
    PAYMENT_GATEWAY_ERROR(HttpStatus.BAD_GATEWAY, "PAYMENT_GATEWAY_ERROR", "결제사 통신에 실패했습니다. 잠시 후 다시 시도해 주세요."),
    PAYMENT_CANCEL_FAILED(HttpStatus.BAD_GATEWAY, "PAYMENT_CANCEL_FAILED", "결제 취소에 실패했습니다. 고객센터로 문의해 주세요."),
    WEBHOOK_SIGNATURE_INVALID(HttpStatus.UNAUTHORIZED, "WEBHOOK_SIGNATURE_INVALID", "웹훅 서명이 올바르지 않습니다."),

    // 파트너센터 주문 관리(34 설계서 4-4). 내 마켓 아님도 404 — 존재를 노출하지 않는다.
    ORDER_GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "ORDER_GROUP_NOT_FOUND", "존재하지 않는 주문입니다."),
    ORDER_SEARCH_RANGE_EXCEEDED(HttpStatus.BAD_REQUEST, "ORDER_SEARCH_RANGE_EXCEEDED", "조회 기간은 최대 1년까지 설정할 수 있습니다."),
    ORDER_SEARCH_RANGE_INVALID(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "조회 시작일은 종료일보다 늦을 수 없습니다."),
    ORDER_PAGE_SIZE_INVALID(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "페이지 크기는 1~100 사이로 입력해 주세요."),
    ORDER_STATE_CHANGED(HttpStatus.CONFLICT, "ORDER_STATE_CHANGED", "주문 상태가 변경되었습니다. 새로고침 후 다시 확인해 주세요."),
    INVOICE_DUPLICATE(HttpStatus.CONFLICT, "INVOICE_DUPLICATE", "이미 등록된 송장번호예요. 다른 주문에 같은 번호가 등록돼 있어요. 번호를 다시 확인해 주세요."),
    INVOICE_FORMAT_INVALID(HttpStatus.BAD_REQUEST, "INVOICE_FORMAT_INVALID", "송장번호 형식이 올바르지 않아요. 다시 확인해 주세요."),
    CANCEL_REQUEST_ALREADY_DECIDED(HttpStatus.CONFLICT, "CANCEL_REQUEST_ALREADY_DECIDED", "이미 처리된 취소 요청입니다."),
    CANCEL_REQUEST_PENDING_EXISTS(HttpStatus.CONFLICT, "CANCEL_REQUEST_PENDING_EXISTS", "검토 중인 취소 요청이 있습니다. 요청을 먼저 처리해 주세요."),
    CANCEL_REQUEST_NOT_OVERDUE(HttpStatus.CONFLICT, "CANCEL_REQUEST_NOT_OVERDUE", "브랜드 응답 기한이 지나지 않은 취소 요청입니다. 기한이 지난 뒤 운영자가 취소할 수 있습니다."),
    CANCEL_REQUEST_REJECT_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "CANCEL_REQUEST_REJECT_REASON_REQUIRED", "소비자에게 전달할 거절 사유를 입력해 주세요."),
    // 어드민 거래 관리(1009 기획 수정본 8절)
    ORDER_ACT_ON_BEHALF_NOT_ALLOWED(HttpStatus.CONFLICT, "ORDER_ACT_ON_BEHALF_NOT_ALLOWED", "대행 조건(발송 기한 지남 · 자동 알림 무응답)을 충족하지 않았습니다."),
    REFUND_AMOUNT_EXCEEDED(HttpStatus.CONFLICT, "REFUND_AMOUNT_EXCEEDED", "환불액이 취소 가능 잔액보다 큽니다."),
    REFUND_TASK_NOT_FOUND(HttpStatus.NOT_FOUND, "REFUND_TASK_NOT_FOUND", "환불 건을 찾을 수 없습니다."),
    REFUND_TASK_NOT_EXECUTABLE(HttpStatus.CONFLICT, "REFUND_TASK_NOT_EXECUTABLE", "처리할 수 없는 환불 건입니다. 새로고침 후 다시 확인해 주세요."),
    REFUND_TASK_NOT_VOIDABLE(HttpStatus.CONFLICT, "REFUND_TASK_NOT_VOIDABLE", "철회할 수 없는 환불 건입니다. 처리 전 운영자 사유 환불만 철회할 수 있습니다."),
    SELLER_CANCEL_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "SELLER_CANCEL_REASON_REQUIRED", "기타 사유를 선택하면 설명을 입력해야 합니다."),
    PURCHASE_ORDER_COLUMNS_REQUIRED(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_COLUMNS_REQUIRED", "발주서 컬럼을 1개 이상 선택해 주세요."),
    PURCHASE_ORDER_EMPTY(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_EMPTY", "발주서로 다운로드할 주문이 없습니다."),
    PURCHASE_ORDER_TOO_MANY(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_TOO_MANY", "발주서 대상이 너무 많습니다. 기간·검색 조건으로 나눠 다운로드해 주세요."),
    SHIPMENT_FILE_INVALID(HttpStatus.BAD_REQUEST, "SHIPMENT_FILE_INVALID", "엑셀 파일을 읽을 수 없습니다. 양식을 확인해 주세요."),
    SHIPMENT_FILE_TOO_MANY_ROWS(HttpStatus.BAD_REQUEST, "SHIPMENT_FILE_TOO_MANY_ROWS", "엑셀 업로드는 최대 1,000행까지 가능합니다."),
    /** 소비자 앱 — 준비 시작 후에는 취소 요청 경로만 남는다(약관 제17조② · 제18조①). */
    ORDER_CANCEL_WINDOW_CLOSED(HttpStatus.CONFLICT, "ORDER_CANCEL_WINDOW_CLOSED", "배송 준비가 시작되어 바로 취소할 수 없습니다. 판매자에게 취소 요청을 보내 주세요."),
    ORDER_ADDRESS_NOT_CHANGEABLE(HttpStatus.CONFLICT, "ORDER_ADDRESS_NOT_CHANGEABLE", "배송 준비가 시작되어 배송지를 변경할 수 없습니다."),
    SETTLEMENT_ADJUSTMENT_WITHDRAW_NOT_ALLOWED(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_WITHDRAW_NOT_ALLOWED", "요청을 철회할 수 없습니다. 처음 요청한 쪽만, 협의 중이고 기한이 지나기 전에 철회할 수 있어요."),
    ORDER_STALL_CHOICE_NOT_OPEN(HttpStatus.CONFLICT, "ORDER_STALL_CHOICE_NOT_OPEN", "아직 선택할 수 없는 주문입니다. 배송 추적이 멈추고 일정 기간이 지나면 선택할 수 있어요."),
    ORDER_STALL_CHOICE_ALREADY_MADE(HttpStatus.CONFLICT, "ORDER_STALL_CHOICE_ALREADY_MADE", "이미 처리 방법을 선택했습니다."),
    ORDER_ADDRESS_REGION_CHANGED(HttpStatus.CONFLICT, "ORDER_ADDRESS_REGION_CHANGED", "제주 · 도서산간 추가 배송비가 달라지는 배송지로는 변경할 수 없습니다. 주문을 취소한 뒤 다시 주문해 주세요."),
    // 추가 배송비 권역 우편번호 운영 등록(55 계획서 P4 · D4)
    REMOTE_AREA_POSTCODE_NOT_FOUND(HttpStatus.NOT_FOUND, "REMOTE_AREA_POSTCODE_NOT_FOUND", "등록된 우편번호 범위를 찾을 수 없습니다."),
    REMOTE_AREA_POSTCODE_OVERLAP(HttpStatus.CONFLICT, "REMOTE_AREA_POSTCODE_OVERLAP", "이미 등록된 우편번호 범위와 겹칩니다."),

    // 반품·교환(35 설계서 · 앱 클레임 설계서 3-8)
    CLAIM_NOT_FOUND(HttpStatus.NOT_FOUND, "CLAIM_NOT_FOUND", "반품·교환 요청을 찾을 수 없습니다."),
    CLAIM_NOT_ELIGIBLE(HttpStatus.CONFLICT, "CLAIM_NOT_ELIGIBLE", "반품·교환을 요청할 수 없는 상품입니다."),
    CLAIM_QUANTITY_EXCEEDED(HttpStatus.CONFLICT, "CLAIM_QUANTITY_EXCEEDED", "요청할 수 있는 수량을 초과했습니다."),
    CLAIM_REASON_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "CLAIM_REASON_DETAIL_REQUIRED", "상세 내용을 입력해 주세요."),
    CLAIM_STATE_CHANGED(HttpStatus.CONFLICT, "CLAIM_STATE_CHANGED", "요청 상태가 변경되었습니다. 새로고침 후 다시 확인해 주세요."),
    CLAIM_INVOICE_NOT_EDITABLE(HttpStatus.CONFLICT, "CLAIM_INVOICE_NOT_EDITABLE", "이미 조회되는 송장이거나 수정 기한이 지나 송장을 수정할 수 없습니다."),
    CLAIM_WITHDRAW_NOT_ALLOWED(HttpStatus.CONFLICT, "CLAIM_WITHDRAW_NOT_ALLOWED", "이미 회수가 시작되어 요청을 철회할 수 없습니다."),
    CLAIM_AMOUNT_CHANGED(HttpStatus.CONFLICT, "CLAIM_AMOUNT_CHANGED", "배송비 금액이 달라졌습니다. 화면을 다시 불러와 확인해 주세요."),
    CLAIM_REJECT_INCOMPLETE(HttpStatus.BAD_REQUEST, "CLAIM_REJECT_INCOMPLETE", "반려 사유 · 상세 설명 · 소비자 메시지 · 증빙 사진을 모두 입력해 주세요."),
    CLAIM_PAYMENT_NOT_REQUIRED(HttpStatus.CONFLICT, "CLAIM_PAYMENT_NOT_REQUIRED", "결제가 필요한 상태가 아닙니다."),
    CLAIM_EXCHANGE_OPTION_INVALID(HttpStatus.BAD_REQUEST, "CLAIM_EXCHANGE_OPTION_INVALID", "교환할 수 없는 옵션입니다."),
    CLAIM_EXCHANGE_SAME_OPTION(HttpStatus.BAD_REQUEST, "CLAIM_EXCHANGE_SAME_OPTION", "같은 옵션은 불량 · 오배송일 때만 교환돼요."),
    CLAIM_EXCHANGE_OUT_OF_STOCK(HttpStatus.CONFLICT, "CLAIM_EXCHANGE_OUT_OF_STOCK", "교환할 옵션의 재고가 없습니다."),
    CLAIM_ADDRESS_NOT_CHANGEABLE(HttpStatus.CONFLICT, "CLAIM_ADDRESS_NOT_CHANGEABLE", "검수가 끝나 배송지를 변경할 수 없습니다."),
    CLAIM_STORAGE_NOT_EXPIRED(HttpStatus.CONFLICT, "CLAIM_STORAGE_NOT_EXPIRED", "보관 기한이 지나지 않아 폐기 처리할 수 없습니다."),
    CLAIM_EXPORT_EMPTY(HttpStatus.BAD_REQUEST, "CLAIM_EXPORT_EMPTY", "다운로드할 재발송 대기 건이 없습니다."),
    CLAIM_EXPORT_COLUMNS_REQUIRED(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "컬럼을 1개 이상 선택해 주세요."),
    CLAIM_UPLOAD_HEADER_MISSING(HttpStatus.BAD_REQUEST, "CLAIM_UPLOAD_HEADER_MISSING", "파일에 접수번호 · 택배사 · 송장번호 열이 있어야 합니다."),
    CLAIM_DISPUTE_ALREADY_EXISTS(HttpStatus.CONFLICT, "CLAIM_DISPUTE_ALREADY_EXISTS", "이미 접수된 이의가 있습니다. 답변 전에는 기존 문의를 수정해 주세요."),
    /** 판정이 끝난 이의(68 계획 · AH-34) — 반려 한 건에 이의는 한 번. 다시 내면 결제 기한이 계속 멈춘다. */
    /** 운영자 메모의 대상(하위주문 · 반품·교환 · 환불 · 정산)이 없다(68 계획 3-10). */
    ADMIN_RECORD_MEMO_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "ADMIN_RECORD_MEMO_TARGET_NOT_FOUND", "메모를 남길 기록을 찾을 수 없어요."),
    /** 반려 이의가 붙은 1:1 문의는 판정 API 로만 답한다(68 계획 · AJ-24). */
    TERMS_VERSION_CANCEL_NOT_ALLOWED(HttpStatus.CONFLICT, "TERMS_VERSION_CANCEL_NOT_ALLOWED", "시행일 전의 시행 예정 버전만 등록을 취소할 수 있어요."),
    INQUIRY_CONTENT_CHANGED(HttpStatus.CONFLICT, "INQUIRY_CONTENT_CHANGED", "소비자가 문의를 고쳤습니다. 다시 읽고 답변해 주세요."),
    INQUIRY_BRAND_CHECK_NOT_ALLOWED(HttpStatus.CONFLICT, "INQUIRY_BRAND_CHECK_NOT_ALLOWED", "주문이 연결된 답변 대기 문의만 브랜드에 확인할 수 있어요."),
    INQUIRY_BRAND_CHECK_ALREADY_REQUESTED(HttpStatus.CONFLICT, "INQUIRY_BRAND_CHECK_ALREADY_REQUESTED", "이미 브랜드에 확인을 요청한 문의예요."),
    INQUIRY_BRAND_CHECK_MARKET_INVALID(HttpStatus.BAD_REQUEST, "INQUIRY_BRAND_CHECK_MARKET_INVALID", "이 주문에 있는 브랜드를 골라 주세요."),
    /** 브랜드 쪽 — 카드의 [답변 쓰기](AK-44 ② · ③). */
    INQUIRY_BRAND_CHECK_ALREADY_ANSWERED(HttpStatus.CONFLICT, "INQUIRY_BRAND_CHECK_ALREADY_ANSWERED", "이미 답변했어요. 더 할 말은 메시지로 보내 주세요."),
    INQUIRY_BRAND_CHECK_CLOSED(HttpStatus.CONFLICT, "INQUIRY_BRAND_CHECK_CLOSED", "운영팀이 소비자에게 답변했어요. 답변하지 않아도 돼요."),
    INQUIRY_DELETED_BY_USER(HttpStatus.NOT_FOUND, "INQUIRY_DELETED_BY_USER", "소비자가 문의를 지웠습니다."),
    PRODUCT_INQUIRY_DELETED_BY_USER(HttpStatus.NOT_FOUND, "PRODUCT_INQUIRY_DELETED_BY_USER", "소비자가 이미 지운 문의입니다."),
    INQUIRY_ANSWER_VIA_DISPUTE(HttpStatus.CONFLICT, "INQUIRY_ANSWER_VIA_DISPUTE", "반려 이의 문의는 반품·교환 화면에서 받아들이기 · 반려 유지로 답해 주세요."),
    /** 이의가 걸린 반려 상품의 재발송(68 계획 · AH-26) — 판정이 끝나면 풀린다. */
    CLAIM_RESHIP_HELD_BY_DISPUTE(HttpStatus.CONFLICT, "CLAIM_RESHIP_HELD_BY_DISPUTE", "이의를 확인하고 있어 지금은 보낼 수 없어요."),
    CLAIM_DISPUTE_CLOSED(HttpStatus.CONFLICT, "CLAIM_DISPUTE_CLOSED", "이의에 대한 답변이 끝난 요청이에요. 같은 요청에는 이의를 한 번만 낼 수 있어요."),

    // 정산 관리(44 어드민 정산관리 설계서 9-2 — 44 시리즈 공통 표)
    SETTLEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "SETTLEMENT_NOT_FOUND", "존재하지 않는 정산입니다."),
    SETTLEMENT_STATE_CHANGED(HttpStatus.CONFLICT, "SETTLEMENT_STATE_CHANGED", "정산 상태가 변경되었습니다. 새로고침 후 다시 확인해 주세요."),
    /** 생성 검산(2-6) 실패 — 내부 오류다. 생성을 롤백하고 다음 회차가 다시 시도한다. */
    SETTLEMENT_GENERATION_INCONSISTENT(HttpStatus.INTERNAL_SERVER_ERROR, "SETTLEMENT_GENERATION_INCONSISTENT", "정산 금액 검산이 맞지 않습니다."),
    SETTLEMENT_STATEMENT_NOT_READY(HttpStatus.CONFLICT, "SETTLEMENT_STATEMENT_NOT_READY", "정산이 확정된 뒤에 명세를 다운로드할 수 있습니다."),
    SETTLEMENT_PAYOUT_RETRY_EXCEEDED(HttpStatus.CONFLICT, "SETTLEMENT_PAYOUT_RETRY_EXCEEDED", "재지급 횟수를 넘었습니다. 수동 이체 절차로 처리해 주세요."),
    SETTLEMENT_ACCOUNT_MISSING(HttpStatus.BAD_REQUEST, "SETTLEMENT_ACCOUNT_MISSING", "수취자의 등록 계좌가 없습니다."),

    // 정산 증빙(44 어드민 정산관리 설계서 5절 · 9-2)
    SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED(HttpStatus.CONFLICT, "SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED", "증빙 상태가 변경되었습니다. 새로고침 후 다시 확인해 주세요."),
    /** AI-34 — 원천징수영수증은 주민등록번호가 있어 운영자(최고관리자 포함)는 내려받을 수 없다. */
    SETTLEMENT_WITHHOLDING_RECEIPT_ADMIN_FORBIDDEN(HttpStatus.FORBIDDEN, "SETTLEMENT_WITHHOLDING_RECEIPT_ADMIN_FORBIDDEN", "원천징수영수증은 주민등록번호가 있어 운영자는 볼 수 없어요."),
    /** AI-32 · AI-35 — 비밀번호 다시 확인 토큰이 없거나 지났다. */
    SELLER_PASSWORD_CONFIRM_REQUIRED(HttpStatus.FORBIDDEN, "SELLER_PASSWORD_CONFIRM_REQUIRED", "비밀번호를 다시 확인해 주세요."),
    SELLER_PASSWORD_CONFIRM_MISMATCH(HttpStatus.BAD_REQUEST, "SELLER_PASSWORD_CONFIRM_MISMATCH", "비밀번호가 맞지 않아요."),
    SELLER_PASSWORD_CONFIRM_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "SELLER_PASSWORD_CONFIRM_LOCKED", "비밀번호를 5번 틀렸어요. 10분 뒤에 다시 시도해 주세요."),
    SETTLEMENT_REPORT_PERIOD_INVALID(HttpStatus.BAD_REQUEST, "SETTLEMENT_REPORT_PERIOD_INVALID", "기간을 확인해 주세요."),
    SETTLEMENT_TAX_INVOICE_NUMBER_INVALID(HttpStatus.BAD_REQUEST, "SETTLEMENT_TAX_INVOICE_NUMBER_INVALID", "승인번호 24자리를 확인해 주세요 — 앞 8자리는 숫자, 뒤 16자리는 숫자나 영어 소문자예요."),
    SETTLEMENT_TAX_INVOICE_NOT_REQUIRED(HttpStatus.CONFLICT, "SETTLEMENT_TAX_INVOICE_NOT_REQUIRED", "세금계산서 증빙 정산만 세금계산서를 제출합니다."),
    SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED(HttpStatus.CONFLICT, "SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED", "간이과세자(세금계산서 발급 불가) 정산만 현금영수증을 제출합니다."),
    SETTLEMENT_TAX_INVOICE_NOT_OPEN(HttpStatus.CONFLICT, "SETTLEMENT_TAX_INVOICE_NOT_OPEN", "지금은 세금계산서를 제출할 수 없습니다."),
    SETTLEMENT_TAX_INVOICE_NOT_ISSUED(HttpStatus.CONFLICT, "SETTLEMENT_TAX_INVOICE_NOT_ISSUED", "세금계산서가 아직 발행되지 않았습니다."),
    SETTLEMENT_RECEIPT_NOT_READY(HttpStatus.CONFLICT, "SETTLEMENT_RECEIPT_NOT_READY", "원천징수영수증이 아직 준비되지 않았습니다."),

    // 어드민 운영 지표(1017 설계서 7절 · 58 계획 1-1)
    /** 같은 기간 계산을 기다리다 상한을 넘겼거나 동시 계산 자리가 없다 — 계산은 계속되고 끝나면 캐시에 남는다. */
    METRICS_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "METRICS_BUSY", "운영 지표를 계산하고 있습니다. 잠시 뒤 다시 시도해 주세요."),

    // 성과 관리(49 스튜디오 성과 설계서 5절)
    /** 진행 중 · 중단 공구 — 성과는 종료 공구 전용이다(§47-0). */
    PERFORMANCE_NOT_READY(HttpStatus.CONFLICT, "PERFORMANCE_NOT_READY", "공구가 종료되면 성과를 열람할 수 있습니다."),
    // 파트너 성과 원가(48 파트너 성과 설계서 8절)
    /** 집계 중(정산 전) 원가 저장 — 확정 수량이 바뀌면 소계도 달라진다(D2). */
    PERFORMANCE_COST_LOCKED(HttpStatus.CONFLICT, "PERFORMANCE_COST_LOCKED", "집계가 끝나면 원가를 입력할 수 있습니다."),
    /** 성과 보고서(63 설계서 6절) — 정산 완료 공구만 · 「원가 · 수익 포함」은 개당 원가를 입력한 상품이 있을 때만. */
    PERFORMANCE_REPORT_NOT_READY(HttpStatus.CONFLICT, "PERFORMANCE_REPORT_NOT_READY", "정산이 완료되면 성과 보고서를 받을 수 있어요."),
    PERFORMANCE_REPORT_COST_REQUIRED(HttpStatus.CONFLICT, "PERFORMANCE_REPORT_COST_REQUIRED", "상품의 개당 원가를 입력하면 원가 · 수익 쪽을 넣을 수 있어요."),
    PERFORMANCE_REPORT_GENERATION_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "PERFORMANCE_REPORT_GENERATION_FAILED", "성과 보고서를 만들지 못했어요. 잠시 뒤 다시 받아 주세요."),
    PERFORMANCE_COST_ITEM_MISMATCH(HttpStatus.BAD_REQUEST, "PERFORMANCE_COST_ITEM_MISMATCH", "계약 상품 목록과 원가 항목이 일치하지 않습니다."),

    // 어드민 회원 관리 — 브랜드 상세 · 제재 · 탈퇴 심사(52 설계서 9-2)
    BRAND_WITHDRAWN(HttpStatus.CONFLICT, "BRAND_WITHDRAWN", "탈퇴한 브랜드입니다."),
    BRAND_ALREADY_SUSPENDED(HttpStatus.CONFLICT, "BRAND_ALREADY_SUSPENDED", "이미 정지된 브랜드입니다."),
    BRAND_NOT_SUSPENDED(HttpStatus.CONFLICT, "BRAND_NOT_SUSPENDED", "정지 상태가 아닌 브랜드입니다."),
    BRAND_SUSPEND_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "BRAND_SUSPEND_DETAIL_REQUIRED", "기타 사유를 선택하면 상세 사유를 입력해야 합니다."),
    BRAND_SUSPENDED(HttpStatus.CONFLICT, "BRAND_SUSPENDED", "이용 정지 중에는 이용할 수 없는 기능입니다."),
    BRAND_STATE_CHANGED(HttpStatus.CONFLICT, "BRAND_STATE_CHANGED", "브랜드 상태가 변경되었습니다. 새로고침 후 다시 확인해 주세요."),
    BRAND_WITHDRAWAL_NOT_FOUND(HttpStatus.NOT_FOUND, "BRAND_WITHDRAWAL_NOT_FOUND", "존재하지 않는 탈퇴 신청입니다."),
    BRAND_WITHDRAWAL_NOT_PENDING(HttpStatus.CONFLICT, "BRAND_WITHDRAWAL_NOT_PENDING", "승인 대기 중인 탈퇴 신청이 아닙니다."),
    BRAND_WITHDRAWAL_ALREADY_PENDING(HttpStatus.CONFLICT, "BRAND_WITHDRAWAL_ALREADY_PENDING", "이미 승인 대기 중인 탈퇴 신청이 있습니다."),
    BRAND_WITHDRAWAL_CONDITION_UNMET(HttpStatus.CONFLICT, "BRAND_WITHDRAWAL_CONDITION_UNMET", "탈퇴 조건이 충족되지 않았습니다."),
    BRAND_WITHDRAWAL_REJECT_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "BRAND_WITHDRAWAL_REJECT_DETAIL_REQUIRED", "기타 사유를 선택하면 브랜드에 전달할 안내를 입력해야 합니다."),
    BRAND_WITHDRAWAL_PENDING(HttpStatus.CONFLICT, "BRAND_WITHDRAWAL_PENDING", "탈퇴 신청 심사 중에는 이용할 수 없는 기능입니다."),
    BRAND_WITHDRAWAL_REQUIRES_REQUEST(HttpStatus.CONFLICT, "BRAND_WITHDRAWAL_REQUIRES_REQUEST", "브랜드는 즉시 탈퇴할 수 없습니다. 기본정보 관리에서 탈퇴를 신청해 주세요."),
    BRAND_MEMO_NOT_FOUND(HttpStatus.NOT_FOUND, "BRAND_MEMO_NOT_FOUND", "존재하지 않는 메모입니다."),
    BRAND_MEMO_NOT_AUTHOR(HttpStatus.FORBIDDEN, "BRAND_MEMO_NOT_AUTHOR", "작성자만 수정·삭제할 수 있습니다."),
    BRAND_MEMO_EDIT_WINDOW_CLOSED(HttpStatus.FORBIDDEN, "BRAND_MEMO_EDIT_WINDOW_CLOSED", "작성 후 24시간이 지난 메모는 수정·삭제할 수 없습니다."),

    // 어드민 회원 관리 — 인플루언서 상세 · 제재 · 탈퇴 심사(53 설계서 6절 · 구현 메모 12절 — CREATOR_ 접두)
    CREATOR_STATE_CHANGED(HttpStatus.CONFLICT, "CREATOR_STATE_CHANGED", "인플루언서 상태가 이미 변경되었습니다. 새로고침 후 다시 확인해 주세요."),
    CREATOR_WITHDRAWN(HttpStatus.CONFLICT, "CREATOR_WITHDRAWN", "탈퇴한 인플루언서입니다. 조치할 수 없습니다."),
    CREATOR_ALREADY_SUSPENDED(HttpStatus.CONFLICT, "CREATOR_ALREADY_SUSPENDED", "이미 정지된 인플루언서입니다."),
    CREATOR_NOT_SUSPENDED(HttpStatus.CONFLICT, "CREATOR_NOT_SUSPENDED", "정지 상태가 아닌 인플루언서입니다."),
    CREATOR_SUSPEND_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "CREATOR_SUSPEND_DETAIL_REQUIRED", "기타 사유를 선택하면 상세 사유를 입력해야 합니다."),
    CREATOR_SUSPENDED(HttpStatus.CONFLICT, "CREATOR_SUSPENDED", "이용 정지 중에는 이용할 수 없는 기능입니다."),
    CREATOR_WITHDRAWAL_PENDING(HttpStatus.CONFLICT, "CREATOR_WITHDRAWAL_PENDING", "탈퇴 신청 심사 중에는 이용할 수 없는 기능입니다."),
    CREATOR_COUNTERPARTY_SUSPENDED(HttpStatus.CONFLICT, "CREATOR_COUNTERPARTY_SUSPENDED", "이용이 정지된 인플루언서에게는 서명 요청을 보낼 수 없습니다."),
    CREATOR_COUNTERPARTY_WITHDRAWAL_PENDING(HttpStatus.CONFLICT, "CREATOR_COUNTERPARTY_WITHDRAWAL_PENDING", "탈퇴 신청 심사 중인 인플루언서에게는 서명 요청을 보낼 수 없습니다."),
    // 1017 설계서 8-3 · 8-6 — 당사자 정지 보류 · 상대 정지
    BRAND_COUNTERPARTY_SUSPENDED(HttpStatus.CONFLICT, "BRAND_COUNTERPARTY_SUSPENDED", "현재 수락할 수 없는 요청입니다."),
    CONTRACT_TERMINATION_NOT_ALLOWED(HttpStatus.CONFLICT, "CONTRACT_TERMINATION_NOT_ALLOWED", "계약 성립 후 공구 오픈 전에만 해지할 수 있습니다. 오픈한 공구는 공구 관리에서 중단을 요청해 주세요."),
    CONTRACT_TERMINATION_ALREADY_PENDING(HttpStatus.CONFLICT, "CONTRACT_TERMINATION_ALREADY_PENDING", "검토 중인 해지 요청이 있습니다."),
    CONTRACT_TERMINATION_REQUEST_NOT_PENDING(HttpStatus.CONFLICT, "CONTRACT_TERMINATION_REQUEST_NOT_PENDING", "검토 중인 해지 요청이 없습니다."),
    /** 해지 요청은 보낸 뒤 취소할 수 없다(수정요청 Y-8 · 디자인 08 C9) — 메서드 단위 기획 제외. */
    CONTRACT_TERMINATION_WITHDRAW_NOT_ALLOWED(HttpStatus.CONFLICT, "CONTRACT_TERMINATION_WITHDRAW_NOT_ALLOWED", "해지 요청은 보낸 뒤 취소할 수 없어요. 운영팀이 확인한 뒤 결과를 알려 드려요."),
    CONTRACT_HELD_BY_SANCTION(HttpStatus.CONFLICT, "CONTRACT_HELD_BY_SANCTION", "이용 정지 중인 당사자가 있어 계약을 진행할 수 없습니다. 정지가 해제되면 이어서 처리해 주세요."),
    GROUP_BUY_HELD_BY_SANCTION(HttpStatus.CONFLICT, "GROUP_BUY_HELD_BY_SANCTION", "이용 정지 중인 당사자가 있어 오픈을 승인할 수 없습니다. 정지가 해제되면 이어서 처리해 주세요."),
    CREATOR_WITHDRAWAL_NOT_FOUND(HttpStatus.NOT_FOUND, "CREATOR_WITHDRAWAL_NOT_FOUND", "존재하지 않는 탈퇴 신청입니다."),
    CREATOR_WITHDRAWAL_NOT_PENDING(HttpStatus.CONFLICT, "CREATOR_WITHDRAWAL_NOT_PENDING", "이미 처리된 탈퇴 신청입니다."),
    CREATOR_WITHDRAWAL_ALREADY_PENDING(HttpStatus.CONFLICT, "CREATOR_WITHDRAWAL_ALREADY_PENDING", "처리 중인 탈퇴 신청이 있습니다."),
    CREATOR_WITHDRAWAL_CONDITION_UNMET(HttpStatus.CONFLICT, "CREATOR_WITHDRAWAL_CONDITION_UNMET", "탈퇴 조건이 충족되지 않았습니다."),
    CREATOR_WITHDRAWAL_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "CREATOR_WITHDRAWAL_REASON_REQUIRED", "탈퇴 사유를 입력해 주세요."),
    CREATOR_WITHDRAWAL_REJECT_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "CREATOR_WITHDRAWAL_REJECT_DETAIL_REQUIRED", "기타 사유를 선택하면 인플루언서에게 전달할 안내를 입력해야 합니다."),
    // 스튜디오 기본정보 관리(50 설계서 10절)
    CREATOR_WITHDRAWAL_NOT_REJECTED(HttpStatus.CONFLICT, "CREATOR_WITHDRAWAL_NOT_REJECTED", "반려된 탈퇴 신청만 확인 처리할 수 있습니다."),
    CREATOR_ACCOUNT_UNCHANGED(HttpStatus.BAD_REQUEST, "CREATOR_ACCOUNT_UNCHANGED", "현재 등록된 계좌와 같습니다."),
    CREATOR_MEMO_NOT_FOUND(HttpStatus.NOT_FOUND, "CREATOR_MEMO_NOT_FOUND", "존재하지 않는 메모입니다."),
    CREATOR_MEMO_NOT_AUTHOR(HttpStatus.FORBIDDEN, "CREATOR_MEMO_NOT_AUTHOR", "작성자만 수정·삭제할 수 있습니다."),
    CREATOR_MEMO_EDIT_WINDOW_CLOSED(HttpStatus.FORBIDDEN, "CREATOR_MEMO_EDIT_WINDOW_CLOSED", "작성 후 24시간이 지난 메모는 수정·삭제할 수 없습니다."),
    CREATOR_PRIVACY_UNMASK_FORBIDDEN(HttpStatus.FORBIDDEN, "CREATOR_PRIVACY_UNMASK_FORBIDDEN", "마스킹 해제 권한이 없습니다."),
    CREATOR_PRIVACY_UNMASK_NOT_AVAILABLE(HttpStatus.CONFLICT, "CREATOR_PRIVACY_UNMASK_NOT_AVAILABLE", "파기된 정보는 해제할 수 없습니다."),

    // 소비자 계정 이용 정지(C20) · 어드민 소비자 제재 · 메모(51-6 설계서 9-3)
    USER_SUSPENDED(HttpStatus.CONFLICT, "USER_SUSPENDED", "이용 정지 중에는 이용할 수 없는 기능이에요."),
    USER_ALREADY_SUSPENDED(HttpStatus.CONFLICT, "USER_ALREADY_SUSPENDED", "이미 정지된 회원입니다."),
    USER_NOT_SUSPENDED(HttpStatus.CONFLICT, "USER_NOT_SUSPENDED", "정지 상태가 아닌 회원입니다."),
    USER_SANCTION_WITHDRAWN(HttpStatus.CONFLICT, "USER_SANCTION_WITHDRAWN", "탈퇴한 회원입니다. 조치할 수 없습니다."),
    USER_SUSPEND_DETAIL_REQUIRED(HttpStatus.BAD_REQUEST, "USER_SUSPEND_DETAIL_REQUIRED", "기타 사유를 선택하면 상세 사유를 입력해야 합니다."),
    USER_RELEASE_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "USER_RELEASE_REASON_REQUIRED", "해제 사유를 선택해 주세요."),
    USER_MEMO_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_MEMO_NOT_FOUND", "존재하지 않는 메모입니다."),
    USER_MEMO_NOT_AUTHOR(HttpStatus.FORBIDDEN, "USER_MEMO_NOT_AUTHOR", "작성자만 수정·삭제할 수 있습니다."),
    USER_MEMO_EDIT_WINDOW_CLOSED(HttpStatus.FORBIDDEN, "USER_MEMO_EDIT_WINDOW_CLOSED", "작성 후 24시간이 지난 메모는 수정·삭제할 수 없습니다."),
    USER_PRIVACY_UNMASK_FORBIDDEN(HttpStatus.FORBIDDEN, "USER_PRIVACY_UNMASK_FORBIDDEN", "마스킹 해제 권한이 없습니다."),
    USER_PRIVACY_UNMASK_NOT_AVAILABLE(HttpStatus.CONFLICT, "USER_PRIVACY_UNMASK_NOT_AVAILABLE", "파기된 정보는 해제할 수 없습니다."),
    SANCTION_APPEAL_NOT_AVAILABLE(HttpStatus.CONFLICT, "SANCTION_APPEAL_NOT_AVAILABLE", "이용 정지 중일 때만 정지에 대한 문의를 남길 수 있어요."),
    SANCTION_APPEAL_ALREADY_EXISTS(HttpStatus.CONFLICT, "SANCTION_APPEAL_ALREADY_EXISTS", "이미 접수된 정지 문의가 있어요. 답변 전에는 기존 문의를 수정해 주세요."),

    // 정산 조정 협의(44 정산조정 이슈스레드 설계서 8-1)
    SETTLEMENT_ADJUSTMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "SETTLEMENT_ADJUSTMENT_NOT_FOUND", "정산 조정 협의를 찾을 수 없습니다."),
    SETTLEMENT_ADJUSTMENT_ACCESS_DENIED(HttpStatus.FORBIDDEN, "SETTLEMENT_ADJUSTMENT_ACCESS_DENIED", "이 정산의 당사자가 아닙니다."),
    SETTLEMENT_ADJUSTMENT_WINDOW_CLOSED(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_WINDOW_CLOSED", "정산 확인 기간에만 조정을 요청할 수 있습니다."),
    SETTLEMENT_ADJUSTMENT_ALREADY_EXISTS(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_ALREADY_EXISTS", "이 정산에는 이미 조정 협의가 있습니다."),
    SETTLEMENT_ADJUSTMENT_REASON_REQUIRED(HttpStatus.BAD_REQUEST, "SETTLEMENT_ADJUSTMENT_REASON_REQUIRED", "조정 사유를 입력해 주세요."),
    SETTLEMENT_ADJUSTMENT_AMOUNT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "SETTLEMENT_ADJUSTMENT_AMOUNT_OUT_OF_RANGE", "리워드 금액이 조정 가능한 범위를 벗어났습니다."),
    SETTLEMENT_ADJUSTMENT_AMOUNT_UNCHANGED(HttpStatus.BAD_REQUEST, "SETTLEMENT_ADJUSTMENT_AMOUNT_UNCHANGED", "제안 금액이 현재 요청 금액과 같습니다. 동의로 응답해 주세요."),
    SETTLEMENT_ADJUSTMENT_NOT_YOUR_TURN(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_NOT_YOUR_TURN", "상대의 응답을 기다리는 중입니다."),
    SETTLEMENT_ADJUSTMENT_DEADLINE_PASSED(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_DEADLINE_PASSED", "합의 기한이 지났습니다."),
    SETTLEMENT_ADJUSTMENT_STATE_CHANGED(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_STATE_CHANGED", "협의 상태가 바뀌었습니다. 화면을 새로 고쳐 주세요."),
    SETTLEMENT_ADJUSTMENT_CLOSED(HttpStatus.CONFLICT, "SETTLEMENT_ADJUSTMENT_CLOSED", "종료된 이슈입니다. 메시지를 보낼 수 없습니다."),
    THREAD_OPERATOR_READ_ONLY(HttpStatus.FORBIDDEN, "THREAD_OPERATOR_READ_ONLY", "운영팀은 이슈를 열람만 합니다."),
    /** 68 계획 AJ-48 · AJ-56 — 브랜드 · 인플루언서 스레드는 사유를 골라 연 뒤 10분 동안만 읽는다. */
    THREAD_VIEW_REASON_REQUIRED(HttpStatus.FORBIDDEN, "THREAD_VIEW_REASON_REQUIRED", "스레드 열람 사유를 선택해 주세요."),
    THREAD_VIEW_REASON_INVALID(HttpStatus.BAD_REQUEST, "THREAD_VIEW_REASON_INVALID", "정산 이슈가 있었던 스레드에서만 고를 수 있는 사유입니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}

