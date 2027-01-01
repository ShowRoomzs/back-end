package showroomz.api.seller.auth.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.DTO.RefreshTokenRequest;
import showroomz.api.app.auth.DTO.TokenResponse;
import showroomz.api.seller.auth.DTO.SellerDto;
import showroomz.api.seller.auth.DTO.SellerPasswordConfirmDto;
import showroomz.api.seller.auth.DTO.SellerLoginRequest;
import showroomz.api.seller.auth.DTO.SellerSignUpRequest;
import showroomz.api.seller.auth.DTO.SellerCompleteRegistrationRequest;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@Tag(name = "Seller - Auth", description = "파트너센터 인증 API")
public interface SellerAuthControllerDocs {

    @Operation(
            summary = "관리자(판매자) 회원가입 요청",
            description = "계정, 판매자, 마켓 정보를 입력받아 관리자(판매자) 계정을 생성합니다.\n\n" +
                    "**주의사항:**\n" +
                    "- 회원가입 직후에는 **승인 대기(PENDING)** 상태가 되며 로그인이 불가능합니다.\n" +
                    "- 슈퍼 관리자의 승인 완료 후 로그인이 가능해집니다.\n" +
                    "- 따라서 회원가입 성공 시 토큰 대신 안내 메시지를 반환합니다.\n\n" +
                    "**반려된 계정 재가입:**\n" +
                    "- 이전에 반려(REJECTED)된 계정의 경우, 동일한 이메일로 재가입 시 기존 정보를 업데이트하고 상태를 PENDING으로 변경합니다.\n" +
                    "- 반려 사유는 초기화되며, 새로운 정보로 재심사를 받을 수 있습니다.\n" +
                    "- 재가입 성공 시 \"재가입 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.\" 메시지를 반환합니다.\n\n" +
                    "**승인 상태:**\n" +
                    "- **PENDING**: 승인 대기 상태 (로그인 불가)\n" +
                    "- **APPROVED**: 승인 완료 상태 (로그인 가능)\n" +
                    "- **REJECTED**: 승인 반려 상태 (로그인 불가, 재가입 가능)\n\n" +
                    "**권한:** 없음 (회원가입은 인증 불필요)"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "201",
                    description = "회원가입 신청 성공 - Status: 201 Created",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = Map.class),
                            examples = {
                                    @ExampleObject(
                                            name = "신규 가입 성공 예시",
                                            value = "{\n" +
                                                    "  \"message\": \"회원가입 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "재가입 성공 예시",
                                            value = "{\n" +
                                                    "  \"message\": \"재가입 신청이 완료되었습니다. 관리자 승인 후 로그인이 가능합니다.\"\n" +
                                                    "}",
                                            description = "반려된 계정의 재가입 시 반환되는 메시지입니다."
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "398",
                    description = "입력값 형식 오류 - Status: 400 Bad Request (@Valid 실패 시 첫 번째 필드 오류 메시지 반환)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이메일 형식 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"이메일 형식이 올바르지 않습니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "비밀번호 형식 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"비밀번호는 8~16자의 영문자, 숫자, 특수문자를 포함해야 합니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "브랜드명 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"브랜드명 공백·특수문자를 제외하고 입력해 주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "399",
                    description = "비밀번호 불일치 - Status: 400 Bad Request",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "비밀번호 불일치 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"BAD_REQUEST\",\n" +
                                                    "  \"message\": \"비밀번호가 일치하지 않습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "이메일 중복 - Status: 400 Bad Request\n\n" +
                            "**참고:** 반려(REJECTED)된 계정은 동일한 이메일로 재가입이 가능합니다. " +
                            "승인 대기(PENDING) 또는 승인 완료(APPROVED) 상태의 계정만 중복 에러가 발생합니다.",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이메일 중복 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"DUPLICATE_EMAIL\",\n" +
                                                    "  \"message\": \"이미 사용 중인 이메일입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "397",
                    description = "마켓명 중복 - Status: 400 Bad Request",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "마켓명 중복 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"DUPLICATE_MARKET_NAME\",\n" +
                                                    "  \"message\": \"이미 사용 중인 마켓명입니다.\"\n" +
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
            description = "관리자(판매자) 회원가입 정보\n\n" +
                    "**[1차] 계정/마켓 정보:**\n" +
                    "- email: 필수, 아이디로 사용되는 이메일\n" +
                    "- password / passwordConfirm: 필수, 8~16자 영문+숫자+특수문자 조합\n" +
                    "- sellerName: 필수, 판매 담당자 이름\n" +
                    "- sellerContact: 필수, 판매 담당자 연락처\n" +
                    "- marketName: 필수, 브랜드명 (공백·특수문자 제외)\n" +
                    "- csNumber: 필수, 고객센터 전화번호\n\n" +
                    "**[2차] 사업자 기본 정보:**\n" +
                    "- businessType: 필수, 사업자 구분 (예: 개인사업자)\n" +
                    "- representativeName: 필수, 대표자명\n" +
                    "- representativeContact: 필수, 대표자 연락처\n" +
                    "- companyName: 필수, 상호명(법인명)\n" +
                    "- businessRegistrationNumber: 필수, 사업자등록번호\n" +
                    "- businessCondition: 필수, 업태/종목\n" +
                    "- businessAddress: 필수, 사업장 주소\n" +
                    "- detailAddress: 선택, 상세 주소\n" +
                    "- taxEmail: 필수, 세금계산서 수신 이메일\n" +
                    "- businessLicenseImageUrl: 필수, 사업자등록증 사본 URL\n" +
                    "- mailOrderRegImageUrl: 선택, 통신판매업 신고증 사본 URL\n" +
                    "- mailOrderRegNumberYear: 선택, 통신판매업 신고번호(년도)\n" +
                    "- mailOrderRegNumberRegion: 선택, 통신판매업 신고번호(지역)\n" +
                    "- mailOrderRegNumberSeq: 선택, 통신판매업 신고번호(일련번호)\n\n" +
                    "**[3차] 정산 계좌 및 약관 동의:**\n" +
                    "- bankCode: 필수, 은행 표준 코드 (`GET /v1/common/banks` 조회, 서버에서 은행명으로 저장)\n" +
                    "- accountHolder: 필수, 예금주명\n" +
                    "- accountNumber: 필수, 계좌번호\n" +
                    "- bankbookImageUrl: 필수, 통장 사본 URL\n" +
                    "- agreePrivacyPolicy: 필수, 개인정보 처리방침 동의 여부 (true)\n" +
                    "- agreeTermsOfService: 필수, 서비스 이용약관 동의 여부 (true)\n" +
                    "- agreeOperationPolicy: 필수, 운영정책 동의 여부 (true)",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = SellerSignUpRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "요청 예시 (1~3차 전체 포함)",
                                    value = "{\n" +
                                            "  \"email\": \"seller@example.com\",\n" +
                                            "  \"password\": \"Seller123!\",\n" +
                                            "  \"passwordConfirm\": \"Seller123!\",\n" +
                                            "  \"sellerName\": \"김담당\",\n" +
                                            "  \"sellerContact\": \"010-1234-5678\",\n" +
                                            "  \"marketName\": \"쇼룸즈\",\n" +
                                            "  \"csNumber\": \"02-1234-5678\",\n" +
                                            "  \"businessType\": \"개인사업자\",\n" +
                                            "  \"representativeName\": \"홍길동\",\n" +
                                            "  \"representativeContact\": \"010-1234-5678\",\n" +
                                            "  \"companyName\": \"쇼룸즈 컴퍼니\",\n" +
                                            "  \"businessRegistrationNumber\": \"123-45-67890\",\n" +
                                            "  \"businessCondition\": \"도소매업 / 전자상거래\",\n" +
                                            "  \"businessAddress\": \"서울특별시 강남구 테헤란로 123\",\n" +
                                            "  \"detailAddress\": \"10층 1001호\",\n" +
                                            "  \"taxEmail\": \"tax@example.com\",\n" +
                                            "  \"businessLicenseImageUrl\": \"https://s3.amazonaws.com/bucket/license.jpg\",\n" +
                                            "  \"mailOrderRegImageUrl\": \"https://s3.amazonaws.com/bucket/mail_order.jpg\",\n" +
                                            "  \"mailOrderRegNumberYear\": \"2024\",\n" +
                                            "  \"mailOrderRegNumberRegion\": \"서울강남\",\n" +
                                            "  \"mailOrderRegNumberSeq\": \"1234\",\n" +
                                            "  \"bankCode\": \"004\",\n" +
                                            "  \"accountHolder\": \"홍길동\",\n" +
                                            "  \"accountNumber\": \"123456-01-123456\",\n" +
                                            "  \"bankbookImageUrl\": \"https://s3.amazonaws.com/bucket/bankbook.jpg\",\n" +
                                            "  \"agreePrivacyPolicy\": true,\n" +
                                            "  \"agreeTermsOfService\": true,\n" +
                                            "  \"agreeOperationPolicy\": true\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<?> registerAdmin(@RequestBody SellerSignUpRequest request);

    @Operation(
            summary = "이메일 중복 체크",
            description = "관리자 회원가입 시 사용할 이메일의 중복 여부를 확인합니다.\n\n" +
                    "**응답:**\n" +
                    "- `isAvailable`: true면 사용 가능, false면 중복\n" +
                    "- `code`: 응답 코드 (AVAILABLE: 사용 가능, DUPLICATE: 중복)\n" +
                    "- `message`: 결과 메시지"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "중복 체크 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = SellerDto.CheckEmailResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "사용 가능한 경우",
                                            value = "{\n" +
                                                    "  \"isAvailable\": true,\n" +
                                                    "  \"code\": \"AVAILABLE\",\n" +
                                                    "  \"message\": \"사용 가능한 이메일입니다.\"\n" +
                                                    "}",
                                            description = "이메일을 사용할 수 있습니다."
                                    ),
                                    @ExampleObject(
                                            name = "중복인 경우",
                                            value = "{\n" +
                                                    "  \"isAvailable\": false,\n" +
                                                    "  \"code\": \"DUPLICATE\",\n" +
                                                    "  \"message\": \"이미 사용 중인 이메일입니다.\"\n" +
                                                    "}",
                                            description = "이메일이 이미 사용 중입니다."
                                    )
                            }
                    )
            )
    })
    ResponseEntity<SellerDto.CheckEmailResponse> checkEmail(
            @Parameter(
                    description = "중복 체크할 이메일 주소",
                    required = true,
                    example = "seller@showroomz.co.kr"
            )
            @RequestParam String email
    );

    @Operation(
            summary = "사업자등록번호 중복 체크",
            description = "마켓 회원가입 시 사용할 사업자등록번호의 중복 여부를 확인합니다.\n\n" +
                    "**조회 대상:** 승인(APPROVED)·심사대기(PENDING) 계정만 중복으로 판단합니다.\n" +
                    "**제외:** 반려(REJECTED)·탈퇴 계정은 재사용 가능합니다.\n\n" +
                    "**응답:**\n" +
                    "- `isAvailable`: true면 사용 가능, false면 중복\n" +
                    "- `code`: 응답 코드 (AVAILABLE: 사용 가능, DUPLICATE: 중복)\n" +
                    "- `message`: 결과 메시지"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "중복 체크 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = SellerDto.CheckBusinessRegistrationNumberResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "사용 가능한 경우",
                                            value = "{\n" +
                                                    "  \"isAvailable\": true,\n" +
                                                    "  \"code\": \"AVAILABLE\",\n" +
                                                    "  \"message\": \"사용 가능한 사업자등록번호입니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "중복인 경우",
                                            value = "{\n" +
                                                    "  \"isAvailable\": false,\n" +
                                                    "  \"code\": \"DUPLICATE\",\n" +
                                                    "  \"message\": \"이미 사용 중인 사업자등록번호입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<SellerDto.CheckBusinessRegistrationNumberResponse> checkBusinessRegistrationNumber(
            @Parameter(
                    description = "중복 체크할 사업자등록번호 (- 포함)",
                    required = true,
                    example = "123-45-67890"
            )
            @RequestParam String businessRegistrationNumber
    );

    @Operation(
            summary = "판매자 로그인",
            description = "이메일과 비밀번호로 판매자 계정에 로그인합니다.\n\n" +
                    "**응답:**\n" +
                    "- `role`: 판매자 권한 (SELLER: 일반 브랜드, CREATOR: 크리에이터)\n" +
                    "- `isNewMember`: 승인 후 필수 정보(배송 설정) 미입력 시 `true`\n" +
                    "- `isNewMember`가 `true`이면 `registerToken`만 반환되며, access/refresh 토큰은 발급되지 않습니다.\n\n" +
                    "**오류 메시지:**\n" +
                    "- 이메일 미입력: `이메일을 입력해 주세요.`\n" +
                    "- 비밀번호 미입력: `비밀번호를 입력해 주세요.`\n" +
                    "- 미가입·탈퇴·심사대기·반려: `등록되지 않은 이메일입니다.`\n" +
                    "- 승인 계정 + 비밀번호 불일치: `비밀번호가 일치하지 않습니다.`\n" +
                    "- 서버 오류: `일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.`"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "로그인 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "일반 판매자 로그인 성공",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"SELLER\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "크리에이터 로그인 성공",
                                            value = "{\n" +
                                                    "  \"tokenType\": \"Bearer\",\n" +
                                                    "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ...\",\n" +
                                                    "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                                    "  \"accessTokenExpiresIn\": 3600,\n" +
                                                    "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                                    "  \"isNewMember\": false,\n" +
                                                    "  \"role\": \"CREATOR\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "승인 후 필수 정보 미입력 (신규 회원)",
                                            value = "{\n" +
                                                    "  \"isNewMember\": true,\n" +
                                                    "  \"registerToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ...\",\n" +
                                                    "  \"role\": \"SELLER\"\n" +
                                                    "}",
                                            description = "관리자 승인 직후 첫 로그인 시 registerToken(30분 유효)이 반환됩니다."
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 누락",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이메일 미입력",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"이메일을 입력해 주세요.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "비밀번호 미입력",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"비밀번호를 입력해 주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "로그인 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "등록되지 않은 이메일",
                                            value = "{\n" +
                                                    "  \"code\": \"EMAIL_NOT_REGISTERED\",\n" +
                                                    "  \"message\": \"등록되지 않은 이메일입니다.\"\n" +
                                                    "}",
                                            description = "미가입·탈퇴·심사대기·반려 계정 포함"
                                    ),
                                    @ExampleObject(
                                            name = "비밀번호 불일치",
                                            value = "{\n" +
                                                    "  \"code\": \"PASSWORD_MISMATCH\",\n" +
                                                    "  \"message\": \"비밀번호가 일치하지 않습니다.\"\n" +
                                                    "}",
                                            description = "승인된 이메일은 맞지만 비밀번호가 틀린 경우"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "서버 일시 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "서버 일시 오류",
                                            value = "{\n" +
                                                    "  \"code\": \"INTERNAL_SERVER_ERROR\",\n" +
                                                    "  \"message\": \"일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "판매자 로그인 정보\n" +
                    "- email: 필수, 판매자 이메일\n" +
                    "- password: 필수, 비밀번호",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = SellerLoginRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "일반 판매자 로그인",
                                    value = "{\n" +
                                            "  \"email\": \"seller@example.com\",\n" +
                                            "  \"password\": \"Seller123!\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "크리에이터 로그인",
                                    value = "{\n" +
                                            "  \"email\": \"creator11@example.com\",\n" +
                                            "  \"password\": \"Creator123!\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "슈퍼 관리자 로그인",
                                    value = "{\n" +
                                            "  \"email\": \"super\",\n" +
                                            "  \"password\": \"super\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<TokenResponse> login(@RequestBody SellerLoginRequest request);

    @Operation(
            summary = "판매자 필수 정보(배송 설정) 입력 완료",
            description = "관리자 승인 후 첫 로그인에서 받은 `registerToken`으로 배송/반품 필수 정보를 등록합니다.\n\n" +
                    "**요청 헤더:** `Authorization: Bearer {registerToken}`\n\n" +
                    "**필수 입력:**\n" +
                    "- 받는 사람 이름 (한글·영문·공백만)\n" +
                    "- 받는 사람 연락처 (`010/011/016/017/018/019-xxxx-xxxx` 형식)\n" +
                    "- 주소 (우편번호 검색 결과), 상세 주소\n" +
                    "- 기본 배송비\n" +
                    "- 발송 기한 `shippingLeadDays` — 공구 종료 후 N영업일 · 1~7 · **생략하면 400**\n" +
                    "- 대표자 생년월일 `representativeBirthdate` — `yyyy-MM-dd` · `yyyyMMdd` · 법인 · 개인 모두 · **생략하면 400**" +
                    "(파트너센터 약관 제9조① · 12-03new 수정요청 I-6). 암호화 저장 · 이후 기본정보 사업자 정보 탭에서 수정\n\n" +
                    "**선택 입력:**\n" +
                    "- 무료배송 기준금액 — 비우거나 0 이면 무료배송 없음(0 은 null 로 저장)\n" +
                    "- 제주 추가비 (미입력 시 0원)\n" +
                    "- 도서산간 추가비 — 제주 제외 (미입력 시 0원)\n" +
                    "- 반품비 · 교환비 입력은 폐기(1021 기-18) — 보내도 무시한다\n\n" +
                    "**완료 후:** `isNewMember`가 `false`로 변경되며 access/refresh 토큰이 발급됩니다."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "201",
                    description = "필수 정보 입력 완료 및 토큰 발급",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = TokenResponse.class),
                            examples = @ExampleObject(
                                    name = "완료 후 토큰 발급",
                                    value = "{\n" +
                                            "  \"tokenType\": \"Bearer\",\n" +
                                            "  \"accessToken\": \"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ...\",\n" +
                                            "  \"refreshToken\": \"dGhpcyBpcyBhIHJlZnJlc2ggdG9rZW4...\",\n" +
                                            "  \"accessTokenExpiresIn\": 3600,\n" +
                                            "  \"refreshTokenExpiresIn\": 1209600,\n" +
                                            "  \"isNewMember\": false,\n" +
                                            "  \"role\": \"SELLER\"\n" +
                                            "}"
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
                                    value = "{\n" +
                                            "  \"code\": \"UNAUTHORIZED\",\n" +
                                            "  \"message\": \"회원가입 유효 시간이 만료되었습니다. 다시 로그인해주세요.\"\n" +
                                            "}"
                            )
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "이미 필수 정보 입력 완료 · 입력값 검증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "이미 완료",
                                            value = "{\n" +
                                                    "  \"code\": \"ALREADY_REGISTERED\",\n" +
                                                    "  \"message\": \"이미 회원가입이 완료된 사용자입니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "발송 기한 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"발송 기한을 입력해 주세요.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "대표자 생년월일 누락",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"대표자 생년월일을 입력해 주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "배송/반품 필수 정보",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = SellerCompleteRegistrationRequest.class),
                    examples = @ExampleObject(
                            name = "필수 정보 입력 예시",
                            value = "{\n" +
                                    "  \"recipientName\": \"김담당\",\n" +
                                    "  \"contact\": \"010-1234-5678\",\n" +
                                    "  \"address\": \"서울특별시 강남구 테헤란로 123\",\n" +
                                    "  \"detailAddress\": \"4층 401호\",\n" +
                                    "  \"defaultDeliveryFee\": 3000,\n" +
                                    "  \"freeShippingThreshold\": 50000,\n" +
                                    "  \"jejuSurcharge\": 5000,\n" +
                                    "  \"remoteAreaSurcharge\": 5000,\n" +
                                    "  \"shippingLeadDays\": 3,\n" +
                                    "  \"representativeBirthdate\": \"1985-03-14\"\n" +
                                    "}"
                    )
            )
    )
    ResponseEntity<TokenResponse> completeRegistration(
            HttpServletRequest request,
            @RequestBody SellerCompleteRegistrationRequest registrationRequest
    );

    @Operation(
            summary = "Access Token 재발급",
            description = "Refresh Token을 사용하여 새로운 Access Token을 발급받습니다. Refresh Token이 만료 3일 이내인 경우 새로운 Refresh Token도 함께 발급됩니다.\n\n" +
                    "**권한:** : 없음\n" +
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
                                                    "  \"role\": \"SELLER\"\n" +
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
                    responseCode = "404",
                    description = "관리자를 찾을 수 없음 - Status: 404 Not Found",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "관리자 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"NOT_FOUND\",\n" +
                                                    "  \"message\": \"사용자를 찾을 수 없습니다.\"\n" +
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
            description = "Refresh Token 재발급 요청",
            required = true,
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
    ResponseEntity<TokenResponse> refreshToken(@RequestBody RefreshTokenRequest request);

    @Operation(
            summary = "로그아웃",
            description = "관리자를 로그아웃 처리합니다. Authorization 헤더에 Bearer {access_token}이 필요하며, Body에 refreshToken을 전달해야 합니다.\n\n" +
                    "**권한:** SELLER\n" +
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
            description = "로그아웃 요청 (Refresh Token 필요)",
            required = true,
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
    ResponseEntity<?> logout(
            @Parameter(
                    description = "Authorization 헤더에 Bearer {access_token} 형식으로 전달",
                    required = true,
                    hidden = true
            )
            HttpServletRequest request,
            @RequestBody RefreshTokenRequest refreshTokenRequest
    );

    @Operation(
            summary = "판매자 회원 탈퇴",
            description = "인증된 판매자의 회원 탈퇴를 처리합니다. 판매자 계정과 관련된 모든 리프레시 토큰, 마켓 정보가 삭제됩니다.\n\n" +
                    "**브랜드(SELLER)는 즉시 탈퇴할 수 없습니다** — 409 `BRAND_WITHDRAWAL_REQUIRES_REQUEST`. 브랜드 탈퇴는 신청 → 운영자 승인제입니다(§51-5 · 52 설계서 0-5). 신청은 `POST /v1/seller/basic-info/withdrawal-requests`, 조건 · 상태는 `GET /v1/seller/basic-info/account` 의 `withdrawal` 입니다(51 설계서).\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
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
                                                    "  \"message\": \"판매자 회원 탈퇴가 완료되었습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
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
                    responseCode = "404",
                    description = "관리자를 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "관리자 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"NOT_FOUND\",\n" +
                                                    "  \"message\": \"사용자를 찾을 수 없습니다.\"\n" +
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
    ResponseEntity<?> withdraw(
            @Parameter(
                    description = "Authorization 헤더에 Bearer {accessToken} 형식으로 전달 (Access Token만 필요)",
                    required = true,
                    hidden = true
            )
            HttpServletRequest request
    );

    @Operation(summary = "비밀번호 다시 확인 (파트너센터 13 W2)",
            description = """
                    주민등록번호가 든 파일 — **원천세 신고 자료 엑셀**(AI-32)과 **원천징수영수증**(AI-35) — 을 받기 전에 로그인 비밀번호를 다시 확인합니다.

                    **권한:** SELLER

                    - 맞으면 5분짜리 `token` 을 줍니다. 파일을 받을 때 `X-Password-Confirm-Token` 헤더로 보냅니다. 5분 안에는 여러 번 쓸 수 있고, 다시 확인하면 앞의 토큰은 못 씁니다.
                    - 틀리면 400 `SELLER_PASSWORD_CONFIRM_MISMATCH`(「비밀번호가 맞지 않아요」). **5번 연속** 틀리면 10분 동안 429 `SELLER_PASSWORD_CONFIRM_LOCKED`.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "확인됨",
                    content = @Content(schema = @Schema(implementation = SellerPasswordConfirmDto.Response.class), examples = @ExampleObject(value = """
                            {"token": "q8t1m0Yb3e7Yd0i1QJ3Xv7bJf2r4l9a8cN6w5sKpXyE", "expiresAt": "2027-01-04T01:05:00Z"}
                            """))),
            @ApiResponse(responseCode = "400", description = "비밀번호가 맞지 않음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = """
                            {"code": "SELLER_PASSWORD_CONFIRM_MISMATCH", "message": "비밀번호가 맞지 않아요."}
                            """))),
            @ApiResponse(responseCode = "429", description = "5번 연속 틀림 — 10분 뒤 다시",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = """
                            {"code": "SELLER_PASSWORD_CONFIRM_LOCKED", "message": "비밀번호를 5번 틀렸어요. 10분 뒤에 다시 시도해 주세요."}
                            """)))
    })
    ResponseEntity<SellerPasswordConfirmDto.Response> confirmPassword(SellerPasswordConfirmDto.Request request);
}

