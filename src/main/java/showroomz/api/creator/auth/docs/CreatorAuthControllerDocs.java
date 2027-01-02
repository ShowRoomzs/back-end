package showroomz.api.creator.auth.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.DTO.RefreshTokenRequest;
import showroomz.api.app.auth.DTO.SocialLoginRequest;
import showroomz.api.app.auth.DTO.TokenResponse;
import showroomz.api.creator.auth.DTO.CreatorCompleteRegistrationRequest;
import showroomz.api.creator.auth.DTO.CreatorRegistrationInfoResponse;
import showroomz.api.creator.auth.DTO.ShowroomNameCheckResponse;

@Tag(name = "Creator - Auth", description = "크리에이터 인증/추가정보 API")
public interface CreatorAuthControllerDocs {

    @Operation(
            summary = "크리에이터 소셜 로그인",
            description = "카카오, 네이버, 구글, 애플 소셜 로그인으로 크리에이터 계정을 인증합니다.\n\n" +
                    "**유저 로그인과의 차이:**\n" +
                    "- 승인된 크리에이터(`role=CREATOR`)만 크리에이터 토큰 발급\n" +
                    "- 신청 이력이 없는 경우: **USER** access/refresh 토큰과 함께 사유(`code`, `message`) 반환\n" +
                    "- 최근 신청이 반려된 경우: 신청 이력 없음과 **같은 USER 토큰**(신청서 작성용)과 함께 `code`(ACCOUNT_REJECTED), `rejectReasonType`, `rejectReasonLabel`(신청자에게 보이는 사유) 반환. 새 신청서를 낼 때까지 로그인할 때마다 같다\n" +
                    "- 승인 대기(PENDING)인 경우 로그인 불가 (403)\n" +
                    "- **회원이 아님(미가입 · 가입 미완료 · 탈퇴, AF-61)**: 오류 대신 200 + `code: USER_NOT_REGISTERED` + `registerToken`(**10분**, `role: GUEST`). `isNewMember` 는 없다. " +
                    "이어서 소비자 앱 API 그대로 — `POST /v1/user/identity-verifications`(`origin: STUDIO` → 만 19세 미만은 `CREATOR_APPLICATION_UNDER_AGE`) · `/complete` · `POST /v1/user/auth/social/signup`(`platform: WEB`). " +
                    "가입할 이메일이 다른 계정에 있으면 409 `DUPLICATE_EMAIL`\n\n" +
                    "**추가 정보 미입력 (`isNewMember=true`):**\n" +
                    "- 셀러와 동일하게 `registerToken`만 반환 (access/refresh 미발급, 30분 유효)\n" +
                    "- 이후 `POST /v1/creator/auth/complete-registration`으로 추가 정보 입력"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "로그인 성공 (크리에이터 토큰 / 사유와 함께 유저 토큰 / 반려 시 유저 토큰과 반려 사유)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "추가 정보 입력 완료",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"CREATOR\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "추가 정보 미입력",
                                            value = "{\n" +
                                                    "  \"isNewMember\": true,\n" +
                                                    "  \"registerToken\": \"eyJhbGciOiJIUzI1Ni...\",\n" +
                                                    "  \"role\": \"CREATOR\"\n" +
                                                    "}",
                                            description = "관리자 승인 직후 첫 로그인 시 registerToken(30분 유효)이 반환됩니다."
                                    ),
                                    @ExampleObject(
                                            name = "신청 이력 없음 (유저 토큰)",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"USER\",\n" +
                                                    "  \"code\": \"ACCOUNT_ROLE_MISMATCH\",\n" +
                                                    "  \"message\": \"크리에이터 권한 신청 이력이 없습니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "신청 반려 (유저 토큰 + 반려 사유)",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"USER\",\n" +
                                                    "  \"code\": \"ACCOUNT_REJECTED\",\n" +
                                                    "  \"message\": \"가입 승인이 반려된 계정입니다.\",\n" +
                                                    "  \"rejectReasonType\": \"SUSPECTED_FAKE_FOLLOWERS\",\n" +
                                                    "  \"rejectReasonLabel\": \"채널 운영 기준 미충족\",\n" +
                                                    "  \"rejectedAt\": \"2026-07-22T15:30:00\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "승인 대기 — 요청에 `inviteCode` 를 실었으면 그 초대를 심사 중인 신청에 묶고 결과를 `inviteOutcome` 으로 함께 내린다"
                            + "(APPLICATION_PENDING: 묶음 · 승인되면 수락된다 / CLOSED: 닫힌 링크). 초대를 처리하지 못했으면 키가 없다",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "승인 대기",
                                            value = "{\"code\": \"ACCOUNT_NOT_APPROVED\", \"message\": \"관리자 승인 대기 중인 계정입니다.\"}"
                                    ),
                                    @ExampleObject(
                                            name = "승인 대기 — 초대 코드를 함께 보냄",
                                            value = "{\"code\": \"ACCOUNT_NOT_APPROVED\", \"message\": \"관리자 승인 대기 중인 계정입니다.\", "
                                                    + "\"inviteOutcome\": \"APPLICATION_PENDING\"}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 오류 / USER가 아닌 비크리에이터 계정",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "계정 유형 불일치",
                                            value = "{\"code\": \"ACCOUNT_ROLE_MISMATCH\", \"message\": \"해당 계정의 유형이 올바르지 않습니다.\"}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "소셜 로그인 요청 — 카카오 웹은 token 대신 authorizationCode + redirectUri 를 보낸다(유저 소셜 로그인과 같은 규칙)",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = SocialLoginRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "카카오 로그인",
                                    value = "{\n" +
                                            "  \"providerType\": \"KAKAO\",\n" +
                                            "  \"token\": \"kakao-access-token\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<TokenResponse> socialLogin(
            HttpServletRequest request,
            @Valid @RequestBody SocialLoginRequest socialLoginRequest);

    @Operation(
            summary = "쇼룸명 중복 확인",
            description = "`complete-registration`에서 사용할 쇼룸명의 형식·중복 여부를 확인합니다.\n\n" +
                    "**규칙:**\n" +
                    "- 2~20자\n" +
                    "- 한글·영문·숫자·공백만 허용 (이모지·특수문자 불가)\n\n" +
                    "**응답:**\n" +
                    "- `isAvailable`: true면 사용 가능\n" +
                    "- `code`: `AVAILABLE` / `DUPLICATE` / `INVALID_FORMAT`\n" +
                    "- `message`: 결과 메시지"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "중복 체크 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ShowroomNameCheckResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "사용 가능",
                                            value = "{\n" +
                                                    "  \"isAvailable\": true,\n" +
                                                    "  \"code\": \"AVAILABLE\",\n" +
                                                    "  \"message\": \"사용 가능한 쇼룸명입니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "중복",
                                            value = "{\n" +
                                                    "  \"isAvailable\": false,\n" +
                                                    "  \"code\": \"DUPLICATE\",\n" +
                                                    "  \"message\": \"이미 사용 중인 쇼룸명입니다. 다른 이름을 입력해 주세요.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "형식 오류",
                                            value = "{\n" +
                                                    "  \"isAvailable\": false,\n" +
                                                    "  \"code\": \"INVALID_FORMAT\",\n" +
                                                    "  \"message\": \"쇼룸명은 2~20자, 한글·영문·숫자·공백만 사용할 수 있습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<ShowroomNameCheckResponse> checkShowroomName(
            @Parameter(
                    description = "검사할 쇼룸명",
                    required = true,
                    example = "myshowroom"
            )
            @RequestParam("showroomName") String showroomName
    );

    @Operation(
            summary = "추가 정보 입력용 계정·본인확인 정보 조회",
            description = "관리자 승인 후 소셜 로그인에서 받은 `registerToken`으로 온보딩 화면의 읽기 전용 값을 조회합니다.\n\n" +
                    "**요청 헤더:** `Authorization: Bearer {registerToken}`\n\n" +
                    "**응답:**\n" +
                    "- `accountId`: 신청 시 등록한 SNS 계정 아이디\n" +
                    "- `realName`: 본인확인 실명\n" +
                    "- `maskedRealName`: 예금주 표시값(가운데 마스킹 · 「소*연 🔒 본인 인증값」) — 예금주는 입력받지 않는다\n" +
                    "- `showroomAddress`: 쇼룸 주소 핸들 미리보기 — **계정 아이디(인스타그램 핸들) 기준** 자동 생성 · 수정 불가. " +
                    "선점이 아니므로 제출 사이에 같은 핸들이 쓰이면 등록 시 `_2` 같은 꼬리표가 붙는다\n\n" +
                    "**권한:** registerToken (추가 정보 미입력 상태만)"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = CreatorRegistrationInfoResponse.class),
                            examples = @ExampleObject(
                                    name = "성공",
                                    value = "{\n" +
                                            "  \"accountId\": \"beauty_soyeon\",\n" +
                                            "  \"realName\": \"홍길동\",\n" +
                                            "  \"maskedRealName\": \"홍*동\",\n" +
                                            "  \"showroomAddress\": \"beauty_soyeon\"\n" +
                                            "}"
                            )
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "이미 추가 정보 등록 완료",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "이미 등록 완료",
                                    value = "{\"code\": \"ALREADY_REGISTERED\", \"message\": \"이미 회원가입이 완료된 사용자입니다.\"}"
                            )
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "registerToken 누락 또는 만료",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(
                                    name = "토큰 만료",
                                    value = "{\"code\": \"UNAUTHORIZED\", \"message\": \"회원가입 유효 시간이 만료되었습니다. 다시 로그인해주세요.\"}"
                            )
                    )
            )
    })
    @SecurityRequirement(name = "Authorization")
    ResponseEntity<CreatorRegistrationInfoResponse> getRegistrationInfo(HttpServletRequest request);

    @Operation(
            summary = "크리에이터 추가 정보 입력 (승인 후 최초)",
            description = "관리자 승인 후 크리에이터 소셜 로그인에서 받은 `registerToken`으로 추가 정보를 등록합니다.\n\n" +
                    "**요청 헤더:** `Authorization: Bearer {registerToken}`\n\n" +
                    "**필수 필드:**\n" +
                    "- `showroomName`: 쇼룸명 (2~20자, 한글·영문·숫자·공백만, 중복 불가, 사전 확인: `GET /v1/creator/auth/check-showroom-name`)\n" +
                    "- `businessType`: `INDIVIDUAL`(개인/비사업자, 기본값) 또는 `BUSINESS`(개인사업자 — 법인은 받지 않는다)\n" +
                    "- `residentRegistrationNumber`: **비사업자 필수** 주민등록번호 13자리(하이픈 허용). 리워드를 SHOWROOMZ 가 지급하고 " +
                    "원천징수(2027-01-01 지급분부터 2.2%)를 신고하는 데 쓴다. 암호화 저장 · 어떤 응답에도 원문을 내리지 않는다(내 쇼룸은 `maskedResidentNumber`). " +
                    "형식이 틀리거나 없으면 400 `INVALID_INPUT_VALUE`. 사업자는 보내지 않는다(보내도 무시)\n" +
                    "- `bankCode`: 은행 표준 코드 (`GET /v1/common/banks` 조회)\n" +
                    "- `accountNumber`: 계좌번호 (하이픈 없이 숫자 10~16자리 · 위반 시 「계좌번호는 10~16자리 숫자로 입력해 주세요.」)\n" +
                    "- `bankBookImageUrl`: 통장 사본 URL\n\n" +
                    "**사업자(`BUSINESS`) 선택 시 추가 필수:**\n" +
                    "- `businessRegistrationNumber`: 사업자등록번호 (하이픈 포함 000-00-00000 · 위반 시 「올바른 사업자등록번호 형식으로 입력해 주세요. (예: 000-00-00000)」)\n" +
                    "- `businessLicenseImageUrl`: 사업자등록증 URL\n" +
                    "- `taxType`: 과세유형 — `GENERAL`(일반과세자) · `SIMPLIFIED_INVOICE`(간이과세자 · 세금계산서 발급 가능) · " +
                    "`SIMPLIFIED_RECEIPT`(간이과세자 · 세금계산서 발급 불가). 없으면 400 `CREATOR_TAX_TYPE_REQUIRED`. 면세사업자는 받지 않습니다. " +
                    "운영팀이 홈택스로 확인하기 전에도 저장됩니다(`PENDING`). 정산 증빙이 이 값으로 정해집니다 — 발급 불가 간이과세자는 리워드 전액 + " +
                    "지출증빙용 현금영수증(입금 뒤 5일 안에 제출 · 브랜드 확인)\n\n" +
                    "**서류 업로드:** `POST /v1/common/images?type=CREATOR_DOCUMENT` (jpg, jpeg, png, pdf / **최대 5MB**, 인증 불필요)\n\n" +
                    "**쇼룸 주소:** 계정 아이디(인스타그램 핸들) 기준으로 이 시점에 발급되며 이후 바뀌지 않는다(`registration-info`의 `showroomAddress`가 미리보기)\n\n" +
                    "**완료 후:** `isNewMember`가 `false`로 변경되며 access/refresh 토큰이 발급됩니다."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "추가 정보 등록 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"CREATOR\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 오류 / 이미 등록 완료 / 쇼룸명 중복",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "쇼룸명 중복",
                                            value = "{\"code\": \"DUPLICATE_SHOWROOM_NAME\", \"message\": \"이미 사용 중인 쇼룸명입니다. 다른 이름을 입력해 주세요.\"}"
                                    ),
                                    @ExampleObject(
                                            name = "이미 등록 완료",
                                            value = "{\"code\": \"ALREADY_REGISTERED\", \"message\": \"이미 회원가입이 완료된 사용자입니다.\"}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "registerToken 누락 또는 만료",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "토큰 만료",
                                            value = "{\"code\": \"UNAUTHORIZED\", \"message\": \"회원가입 유효 시간이 만료되었습니다. 다시 로그인해주세요.\"}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "크리에이터 추가 정보",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = CreatorCompleteRegistrationRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "개인(비사업자)",
                                    value = "{\n" +
                                            "  \"showroomName\": \"마이 쇼룸\",\n" +
                                            "  \"businessType\": \"INDIVIDUAL\",\n" +
                                            "  \"residentRegistrationNumber\": \"9001011234567\",\n" +
                                            "  \"bankCode\": \"004\",\n" +
                                            "  \"accountNumber\": \"12345678901234\",\n" +
                                            "  \"bankBookImageUrl\": \"https://s3.../bankbook.jpg\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "개인사업자",
                                    value = "{\n" +
                                            "  \"showroomName\": \"myshowroom\",\n" +
                                            "  \"businessType\": \"BUSINESS\",\n" +
                                            "  \"businessRegistrationNumber\": \"123-45-67890\",\n" +
                                            "  \"businessLicenseImageUrl\": \"https://s3.../license.jpg\",\n" +
                                            "  \"taxType\": \"GENERAL\",\n" +
                                            "  \"bankCode\": \"004\",\n" +
                                            "  \"accountNumber\": \"12345678901234\",\n" +
                                            "  \"bankBookImageUrl\": \"https://s3.../bankbook.jpg\"\n" +
                                            "}"
                            )
                    }
            )
    )
    @SecurityRequirement(name = "Authorization")
    ResponseEntity<TokenResponse> completeRegistration(
            HttpServletRequest request,
            @Valid @RequestBody CreatorCompleteRegistrationRequest registrationRequest);

    @Operation(
            summary = "로그아웃(쇼룸 스튜디오)",
            description = """
                    탑바 [로그아웃](ui-studio-14) — 확인 모달 없이 바로 로그인 화면으로 갑니다. 요청한 refresh token 만 폐기합니다.

                    소비자 앱의 기기 푸시 토큰은 건드리지 않습니다(같은 사람이 앱에서는 로그인 상태일 수 있다). 이미 폐기된 토큰도 204 입니다.

                    **권한:** CREATOR"""
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "로그아웃 완료"),
            @ApiResponse(responseCode = "400", description = "refresh token 누락",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = "{\"code\": \"MISSING_REFRESH_TOKEN_LOGOUT\"}")))
    })
    @SecurityRequirement(name = "Authorization")
    ResponseEntity<Void> logout(@RequestBody RefreshTokenRequest refreshRequest);
}
