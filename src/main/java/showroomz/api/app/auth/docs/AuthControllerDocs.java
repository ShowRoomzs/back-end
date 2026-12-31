package showroomz.api.app.auth.docs;      

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import showroomz.api.app.auth.DTO.*;
import showroomz.api.app.user.DTO.WithdrawalRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

@Tag(name = "User - Auth", description = "사용자 인증 API")
public interface AuthControllerDocs {

    @Operation(
            summary = "소셜 로그인",
            description = "카카오, 네이버, 구글, 애플 소셜 로그인을 처리합니다. 신규 회원인 경우 registerToken을 반환하고, 기존 회원인 경우 accessToken과 refreshToken을 반환합니다.\n\n" +
                    "**registerToken 유효기간:** 5분 (회원가입 완료에 사용)\n" +
                    "**role:** 사용자 권한 (USER, GUEST)\n" +
                    "**카카오 웹 로그인:** 카카오 JS SDK 는 웹에서 액세스 토큰 대신 인가 코드만 줍니다. `token` 대신 `authorizationCode` + `redirectUri` 를 보내면 " +
                    "서버가 카카오에 토큰을 교환한 뒤 같은 로직으로 처리합니다. 코드가 만료 · 재사용됐으면 401 `INVALID_AUTHORIZATION_CODE`, " +
                    "허용 목록에 없는 redirectUri 는 400 `INVALID_REDIRECT_URI`.\n" +
                    "**웹(platform=WEB) 리프레시 토큰:** 바디의 `refreshToken` 을 빼고 httpOnly · Secure 쿠키(`showroomz_rt`, Path=/v1/user/auth)로 내립니다. " +
                    "브라우저는 `credentials: 'include'` 로 호출해야 쿠키를 받고 보냅니다. 앱(ANDROID · IOS · 미지정)은 지금처럼 바디로 받습니다.\n" +
                    "\n**크리에이터 로그인:** `POST /v1/creator/auth/social/login`을 사용하세요."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "로그인 성공 (기존 회원) - Status: 200 OK",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 시",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"USER\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "199",
                    description = "로그인 성공 (신규 회원) - Status: 200 OK\nregisterToken 유효기간: 5분",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "신규 회원일 시",
                                            value = "{\n" +
                                                    "  \"isNewMember\": true,\n" +
                                                    "  \"registerToken\": \"eyJhbGciOiJIUzI1Ni...\",\n" +
                                                    "  \"role\": \"GUEST\"\n" +
                                                    "}",
                                            description = "registerToken은 5분간 유효하며, 회원가입 완료에 사용됩니다."
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "399",
                    description = "필수 파라미터 누락",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"token은 필수 입력값입니다.\"\n" +
                                                    "}",
                                            description = "token 필드가 누락된 경우"
                                    ),
                                    @ExampleObject(
                                            name = "providerType 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"providerType은 필수 입력값입니다.\"\n" +
                                                    "}",
                                            description = "providerType 필드가 누락된 경우"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "지원하지 않는 소셜 공급자",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "잘못된 공급자",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_SOCIAL_PROVIDER\",\n" +
                                                    "  \"message\": \"지원하지 않는 소셜 공급자입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "소셜 토큰 만료 또는 유효하지 않음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"유효하지 않은 액세스 토큰입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "소셜 로그인 일시 중단 - 해당 소셜 로그인이 관리자에 의해 비활성화됨",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "소셜 로그인 비활성화",
                                            value = "{\n" +
                                                    "  \"code\": \"DISABLED_SOCIAL_VENDOR\",\n" +
                                                    "  \"message\": \"해당 소셜 로그인은 현재 일시 중단되었습니다.\"\n" +
                                                    "}",
                                            description = "관리자가 해당 소셜 로그인 제공자를 비활성화한 경우 발생합니다."
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "이메일 중복 - 이미 다른 소셜 계정에서 사용 중인 이메일",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이메일 중복",
                                            value = "{\n" +
                                                    "  \"code\": \"DUPLICATE_EMAIL\",\n" +
                                                    "  \"message\": \"이미 다른 계정에서 사용 중인 이메일입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "서버 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "서버 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INTERNAL_SERVER_ERROR\",\n" +
                                                    "  \"message\": \"서버 내부 오류가 발생했습니다. 잠시 후 다시 시도해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "소셜 로그인 요청 정보\n" +
                    "- providerType: 필수, 소셜 공급자 타입 (KAKAO, NAVER, GOOGLE, APPLE)\n" +
                    "- token: 필수(카카오 인가 코드 로그인만 생략), 애플은 idToken, 카카오/네이버/구글은 accessToken\n" +
                    "- authorizationCode · redirectUri: 카카오 웹 로그인 전용. token 대신 보낸다\n" +
                    "- name: 선택, 애플 로그인에서만 사용 (첫 로그인 시 이름)\n" +
                    "- fcmToken: 선택, 푸시 알림 전송용 FCM 토큰. 보내면 이 기기가 발송 대상으로 등록된다(같은 토큰이 다른 계정에 등록돼 있었다면 이번 로그인 계정으로 옮겨진다)\n" +
                    "- platform: 선택, ANDROID / IOS / WEB. 보내지 않으면 UNKNOWN으로 저장된다. WEB 이면 리프레시 토큰을 쿠키로 내린다",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = SocialLoginRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "네이버 로그인 예시",
                                    value = "{\n" +
                                            "  \"providerType\": \"NAVER\",\n" +
                                            "  \"token\": \"eyJhbGciOiJIUzI1NiJ9...\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "카카오 로그인 예시",
                                    value = "{\n" +
                                            "  \"providerType\": \"KAKAO\",\n" +
                                            "  \"token\": \"eyJhbGciOiJIUzI1NiJ9...\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "카카오 웹 로그인 예시 (인가 코드)",
                                    value = "{\n" +
                                            "  \"providerType\": \"KAKAO\",\n" +
                                            "  \"authorizationCode\": \"Xb3kR9...\",\n" +
                                            "  \"redirectUri\": \"https://showroomz.co.kr/auth/kakao/callback\",\n" +
                                            "  \"platform\": \"WEB\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "구글 로그인 예시",
                                    value = "{\n" +
                                            "  \"providerType\": \"GOOGLE\",\n" +
                                            "  \"token\": \"eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9...\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "애플 로그인 예시 (첫 로그인)",
                                    value = "{\n" +
                                            "  \"providerType\": \"APPLE\",\n" +
                                            "  \"token\": \"eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9...\",\n" +
                                            "  \"name\": \"홍길동\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<?> socialLogin(
            @Parameter(
                    description = "클라이언트 IP 및 User-Agent 추출용",
                    required = false,
                    hidden = true
            )
            HttpServletRequest request,
            @RequestBody SocialLoginRequest socialLoginRequest);

    @Operation(
            summary = "회원가입 완료",
            description = "소셜 로그인 후 닉네임과 약관 동의를 입력하여 회원가입을 완료합니다. Register Token이 필요합니다.\n\n" +
                    "**입력 항목:** 닉네임 + 약관 동의 4종([필수] 만 14세 이상 · 서비스 이용약관 · 개인정보 수집·이용 / [선택] 광고성 정보 수신)\n" +
                    "**실명·생년월일·성별·연락처:** 본인인증(포트원 KCP) 결과로 저장되므로 요청에 포함하지 않습니다.\n" +
                    "**본인인증(선행 · 57 설계서 3-3):** 같은 registerToken 으로 `POST /v1/user/identity-verifications`(purpose=SIGNUP) → " +
                    "포트원 SDK 창 → `POST /v1/user/identity-verifications/{id}/complete` 가 10분 안에 끝나 있어야 합니다. " +
                    "없으면 400 `IDENTITY_VERIFICATION_REQUIRED`. 만 14세 차단(403 `UNDER_MIN_AGE`)과 명의 중복(409)은 완료 API 에서 납니다. " +
                    "registerToken 이 만료돼 다시 로그인해도 10분 안의 인증은 그대로 쓰입니다.\n\n" +
                    "**웹:** `platform: \"WEB\"` 을 보내면 리프레시 토큰을 바디 대신 httpOnly 쿠키로 내립니다(소셜 로그인과 같은 규칙)."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "201",
                    description = "회원가입 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJrYWthb18xMjM0NTY3ODkwIiwicm9sZSI6IlJPTEVfVVNFUiIsImV4cCI6MTc3MjAwMDAwMH0.example\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4gZXhhbXBsZQ\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"role\": \"USER\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 형식 오류 · 본인인증 미완료(`IDENTITY_VERIFICATION_REQUIRED` — 완료 API 가 선행되지 않았거나 10분이 지남)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ValidationErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "본인인증 미완료",
                                            value = "{\n" +
                                                    "  \"code\": \"IDENTITY_VERIFICATION_REQUIRED\",\n" +
                                                    "  \"message\": \"본인인증을 먼저 완료해 주세요.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "입력값 오류 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"입력값이 올바르지 않습니다.\",\n" +
                                                    "  \"errors\": [\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"nickname\",\n" +
                                                    "      \"reason\": \"닉네임은 2자 이상 10자 이하이어야 합니다.\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"nickname\",\n" +
                                                    "      \"reason\": \"닉네임에 특수문자나 이모티콘을 사용할 수 없습니다.\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"nickname\",\n" +
                                                    "      \"reason\": \"부적절한 단어가 포함되어 있습니다.\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"ageAgree\",\n" +
                                                    "      \"reason\": \"만 14세 이상만 가입할 수 있습니다.\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"serviceAgree\",\n" +
                                                    "      \"reason\": \"서비스 이용약관에 동의해야 합니다.\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"privacyAgree\",\n" +
                                                    "      \"reason\": \"개인정보 수집 및 이용에 동의해야 합니다.\"\n" +
                                                    "    }\n" +
                                                    "  ]\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Register Token 만료",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 만료 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"회원가입 유효 시간이 만료되었습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "399",
                    description = "이미 회원가입 완료 (Status: 400 Bad Request)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이미 회원가입 완료 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"ALREADY_REGISTERED\",\n" +
                                                    "  \"message\": \"이미 회원가입이 완료된 사용자입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "본인인증 명의 중복 — 같은 명의의 활성 회원이 동시에 가입을 끝낸 경쟁(완료 API 의 409 와 같은 코드)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "명의 중복",
                                            value = "{\n" +
                                                    "  \"code\": \"IDENTITY_ALREADY_REGISTERED\",\n" +
                                                    "  \"message\": \"이미 가입된 본인인증 정보입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "닉네임 중복",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "닉네임 중복 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"DUPLICATE_NICKNAME\",\n" +
                                                    "  \"message\": \"이미 사용 중인 닉네임입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "회원가입 정보",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = RegisterRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "요청 예시",
                                    value = "{\n" +
                                            "  \"nickname\": \"홍길동\",\n" +
                                            "  \"ageAgree\": true,\n" +
                                            "  \"serviceAgree\": true,\n" +
                                            "  \"privacyAgree\": true,\n" +
                                            "  \"marketingAgree\": true,\n" +
                                            "  \"marketingPrivacyAgree\": true\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<?> register(
            @Parameter(
                    description = "Authorization 헤더에 Bearer {registerToken} 형식으로 전달",
                    required = true,
                    hidden = true
            )
            HttpServletRequest request,
            @RequestBody RegisterRequest registerRequest
    );

    @Operation(
            summary = "Access Token 재발급",
            description = "Refresh Token을 사용하여 새로운 Access Token을 발급받습니다. Refresh Token이 만료 3일 이내인 경우 새로운 Refresh Token도 함께 발급됩니다.\n\n" +
                    "**웹:** 바디의 `refreshToken` 을 비워(또는 바디 없이) 보내면 쿠키(`showroomz_rt`)의 리프레시 토큰을 씁니다. 이때 응답 바디에는 `refreshToken` 이 없고 " +
                    "쿠키가 다시 내려갑니다(`credentials: 'include'` 필요). 바디에 값이 있으면 바디가 우선입니다(앱).\n\n" +
                    "**권한:** 없음\n" +
                    "**요청 헤더:** 없음"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "토큰 재발급 성공 - Status: 200 OK",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 시",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"role\": \"USER\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "필수 파라미터 누락",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"BAD_REQUEST\",\n" +
                                                    "  \"message\": \"refreshToken은 필수 입력값입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "리프레시 토큰 만료 - Status: 401 Unauthorized",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 만료",
                                            value = "{\n" +
                                                    "  \"code\": \"REFRESH_TOKEN_EXPIRED\",\n" +
                                                    "  \"message\": \"리프레시 토큰이 만료되었습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "402",
                    description = "유효하지 않은 토큰 - Status: 401 Unauthorized",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "유효하지 않은 토큰",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_TOKEN\",\n" +
                                                    "  \"message\": \"유효하지 않은 토큰입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "서버 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "서버 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INTERNAL_SERVER_ERROR\",\n" +
                                                    "  \"message\": \"서버 내부 오류가 발생했습니다. 잠시 후 다시 시도해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "Refresh Token 재발급 요청 — 웹은 바디 없이 쿠키로 보낸다",
            required = false,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = RefreshTokenRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "요청 예시",
                                    value = "{\n" +
                                            "  \"refreshToken\": \"string\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<?> refreshToken(
            @Parameter(
                    description = "클라이언트 IP 및 User-Agent 추출용",
                    required = false,
                    hidden = true
            )
            HttpServletRequest request,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest);

    @Operation(
            summary = "로그아웃",
            description = "사용자를 로그아웃 처리합니다. Authorization 헤더에 Bearer {access_token}이 필요하며, Body에 refreshToken을 전달해야 합니다. " +
                    "웹은 바디의 refreshToken 을 비우면 쿠키의 토큰으로 로그아웃하고, 응답으로 쿠키를 지웁니다.\n\n" +
                    "**권한:** USER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "로그아웃 성공 - Status: 200 OK",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = Map.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 시",
                                            value = "{\n" +
                                                    "  \"message\": \"로그아웃이 완료되었습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Body에 Refresh Token이 없는 경우 - Status: 400 Bad Request",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "Refresh Token 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"Refresh Token이 필요합니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "헤더에 Access Token이 없거나 만료된 경우 - Status: 401 Unauthorized",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "서버 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "서버 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INTERNAL_SERVER_ERROR\",\n" +
                                                    "  \"message\": \"서버 내부 오류가 발생했습니다. 잠시 후 다시 시도해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "로그아웃 요청 (Refresh Token 필요)\n" +
                    "- refreshToken: 필수(웹은 생략 — 쿠키를 쓴다)\n" +
                    "- fcmToken: 선택, 이 기기를 푸시 발송 대상에서 미리 제외한다. 보내지 않으면 로그아웃 후에도 그 기기로 알림이 계속 간다(다른 기기의 로그인은 유지된다)",
            required = false,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = RefreshTokenRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "요청 예시",
                                    value = "{\n" +
                                            "  \"refreshToken\": \"string\",\n" +
                                            "  \"fcmToken\": \"string\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<?> logout(
            @Parameter(
                    description = "Authorization 헤더에 Bearer {access_token} 형식으로 전달",
                    required = true,
                    hidden = true
            )
            HttpServletRequest request,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest
    );

    @Operation(
            summary = "C15-4 회원 탈퇴",
            description = "인증된 사용자의 회원 탈퇴를 처리합니다. 화면 진입 데이터(차단 여부·삭제될 활동 기록 수·이유 목록)는 " +
                    "`GET /v1/user/withdrawal`에서 먼저 받아옵니다.\n\n" +
                    "**권한:** USER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}\n\n" +
                    "**탈퇴 전 차단 조건:**\n" +
                    "- 진행 중인 주문이 하나라도 있으면 409 `WITHDRAWAL_BLOCKED_BY_ORDER`로 거절합니다. " +
                    "배송과 교환·환불이 모두 끝난 뒤에 탈퇴할 수 있습니다.\n" +
                    "- 정지 중 탈퇴는 설정 `member.sanction.allow-withdrawal-while-suspended`(기본 true = 허용)에 따릅니다. " +
                    "false 이면 정지 중에는 409 `USER_SUSPENDED`로 거절합니다(`GET /v1/user/withdrawal`의 `suspensionBlockedReason`과 같은 문장).\n\n" +
                    "**탈퇴 처리 내용:**\n" +
                    "- 사용자 상태를 WITHDRAWN(탈퇴)으로 변경 (논리 삭제)\n" +
                    "- 관련 리프레시 토큰 삭제\n" +
                    "- 애플 로그인 회원은 `appleAuthorizationCode`(탈퇴 직전 Sign in with Apple 재인증으로 받은 코드)를 보내면 " +
                    "탈퇴가 끝난 뒤 애플 토큰을 철회합니다(App Store 5.1.1(v)). 코드가 없거나 철회에 실패해도 탈퇴는 완료됩니다\n" +
                    "- 탈퇴 사유 및 동의 여부 기록\n" +
                    "- 닉네임·프로필 사진·본인인증 정보(이름·생년월일·성별·휴대폰번호)·환불 계좌 파기\n" +
                    "- 팔로잉·좋아요·장바구니 삭제\n" +
                    "- 주문·결제 기록은 전자상거래법상 법정 기간 동안 분리 보관하므로 삭제하지 않습니다\n\n" +
                    "**탈퇴 사유 (reason) — 선택 항목이라 보내지 않거나 null이어도 탈퇴됩니다:**\n" +
                    "- `NO_GROUP_BUY`: 원하는 공구가 없어요\n" +
                    "- `TOO_MANY_NOTIFICATIONS`: 알림이 너무 많아요\n" +
                    "- `INCONVENIENT_APP`: 앱이 사용하기 불편해요\n" +
                    "- `PRIVACY_CONCERN`: 개인정보가 걱정돼요\n" +
                    "- `REJOIN_OTHER_ACCOUNT`: 다른 계정으로 다시 가입할 거예요\n" +
                    "- `ETC`: 기타 - customReason에 자유 입력을 함께 보낼 수 있습니다."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "회원 탈퇴 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = Map.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"message\": \"회원 탈퇴가 완료되었습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 오류 - 탈퇴 동의 미체크 또는 필수 필드 누락",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "탈퇴 동의 미체크",
                                            value = "{\n" +
                                                    "  \"code\": \"WITHDRAWAL_CONSENT_REQUIRED\",\n" +
                                                    "  \"message\": \"계정과 활동 기록이 삭제되는 데 동의해야 합니다.\"\n" +
                                                    "}",
                                            description = "agreeConsent가 false인 경우"
                                    ),
                                    @ExampleObject(
                                            name = "필수 필드 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"입력값이 올바르지 않습니다.\"\n" +
                                                    "}",
                                            description = "요청 본문 형식이 올바르지 않은 경우 (reason은 선택 항목이라 누락돼도 됩니다)"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패 - Access Token이 없거나 만료됨",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "이미 탈퇴한 회원",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이미 탈퇴한 회원",
                                            value = "{\n" +
                                                    "  \"code\": \"USER_WITHDRAWN\",\n" +
                                                    "  \"message\": \"탈퇴한 회원입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "사용자를 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "사용자 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"USER_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 회원입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "진행 중인 주문이 있어 탈퇴할 수 없음 · 정지 중(설정 false)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "진행 중 주문 존재",
                                            value = "{\n" +
                                                    "  \"code\": \"WITHDRAWAL_BLOCKED_BY_ORDER\",\n" +
                                                    "  \"message\": \"진행 중인 주문이 있어 지금은 탈퇴할 수 없습니다.\"\n" +
                                                    "}",
                                            description = "배송과 교환·환불이 모두 끝난 뒤에 탈퇴할 수 있습니다"
                                    ),
                                    @ExampleObject(
                                            name = "정지 중(설정 false)",
                                            value = "{\n" +
                                                    "  \"code\": \"USER_SUSPENDED\",\n" +
                                                    "  \"message\": \"이용 정지 중에는 탈퇴할 수 없어요.\"\n" +
                                                    "}",
                                            description = "member.sanction.allow-withdrawal-while-suspended = false 일 때만 — 기본은 정지 중에도 탈퇴할 수 있습니다"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "서버 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "서버 오류 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"INTERNAL_SERVER_ERROR\",\n" +
                                                    "  \"message\": \"서버 내부 오류가 발생했습니다. 잠시 후 다시 시도해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "탈퇴 요청 정보\n\n" +
                    "**필수 필드:**\n" +
                    "- `agreeConsent`: \"계정과 활동 기록이 삭제되는 데 동의\" 체크 여부 (true 필수)\n\n" +
                    "**선택 필드:**\n" +
                    "- `reason`: C15-3에서 고른 탈퇴 이유. 고르지 않아도 탈퇴할 수 있으므로 생략하거나 null로 보냅니다.\n" +
                    "- `customReason`: 자유 입력 (최대 1000자). 주로 reason이 ETC일 때 함께 보냅니다.",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = WithdrawalRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "이유를 고른 경우",
                                    value = "{\n" +
                                            "  \"agreeConsent\": true,\n" +
                                            "  \"reason\": \"NO_GROUP_BUY\",\n" +
                                            "  \"customReason\": null\n" +
                                            "}",
                                    description = "원하는 공구가 없는 경우"
                            ),
                            @ExampleObject(
                                    name = "이유를 고르지 않은 경우",
                                    value = "{\n" +
                                            "  \"agreeConsent\": true\n" +
                                            "}",
                                    description = "이유는 선택이라 생략해도 탈퇴됩니다"
                            ),
                            @ExampleObject(
                                    name = "기타 사유",
                                    value = "{\n" +
                                            "  \"agreeConsent\": true,\n" +
                                            "  \"reason\": \"ETC\",\n" +
                                            "  \"customReason\": \"다른 앱을 사용하게 되었습니다.\"\n" +
                                            "}",
                                    description = "기타를 고르고 자유 입력을 함께 보내는 경우"
                            )
                    }
            )
    )
    ResponseEntity<?> withdraw(
            @Parameter(
                    description = "Authorization 헤더에 Bearer {accessToken} 형식으로 전달 (Access Token만 필요)",
                    required = true,
                    hidden = true
            )
            HttpServletRequest request,
            @RequestBody @Valid WithdrawalRequest withdrawalRequest
    );
}