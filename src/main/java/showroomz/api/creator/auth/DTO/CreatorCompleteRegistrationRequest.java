package showroomz.api.creator.auth.DTO;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import showroomz.domain.member.creator.type.CreatorBusinessType;

@Getter
@Setter
@Schema(description = "크리에이터 승인 후 추가 정보 입력 요청")
public class CreatorCompleteRegistrationRequest {

    @NotBlank(message = "쇼룸명은 필수 입력값입니다.")
    @Size(min = 2, max = 20, message = "쇼룸명은 2~20자로 입력해주세요.")
    @Pattern(
            regexp = "^[가-힣a-zA-Z0-9 ]+$",
            message = "쇼룸명은 한글·영문·숫자·공백만 사용할 수 있습니다."
    )
    @Schema(description = "쇼룸명 (2~20자, 한글·영문·숫자·공백만, 중복 불가)", example = "마이 쇼룸")
    private String showroomName;

    @NotNull(message = "사업자 여부는 필수 입력값입니다.")
    @Schema(
            description = "사업자 여부 (기본값 INDIVIDUAL: 개인/비사업자, BUSINESS: 개인사업자 — 법인은 받지 않는다)",
            example = "INDIVIDUAL",
            allowableValues = {"INDIVIDUAL", "BUSINESS"}
    )
    private CreatorBusinessType businessType = CreatorBusinessType.INDIVIDUAL;

    @Pattern(
            regexp = "^\\d{3}-\\d{2}-\\d{5}$",
            message = "올바른 사업자등록번호 형식으로 입력해 주세요. (예: 000-00-00000)"
    )
    @Schema(description = "사업자등록번호 (사업자 선택 시 필수)", example = "123-45-67890")
    private String businessRegistrationNumber;

    @Schema(description = "사업자등록증 URL (사업자 선택 시 필수)", example = "https://s3.../license.jpg")
    private String businessLicenseImageUrl;

    /** 과세유형(2026-12-10 2-1) — 사업자 필수 · 비사업자는 무시한다. 운영팀 홈택스 확인 전에도 저장된다(PENDING). */
    @Schema(description = "과세유형 — 사업자 필수(GENERAL 일반과세자 · SIMPLIFIED_INVOICE 간이과세자(세금계산서 발급 가능) · "
            + "SIMPLIFIED_RECEIPT 간이과세자(세금계산서 발급 불가)). 면세사업자는 받지 않는다. 비사업자는 보내지 않는다",
            example = "GENERAL", nullable = true)
    private showroomz.domain.member.creator.type.CreatorTaxType taxType;

    /**
     * 주민등록번호 — 비사업자(INDIVIDUAL) 필수 · 사업자는 무시한다. 리워드를 SHOWROOMZ 가 지급하고 원천징수(2027-01-01 지급분부터 2.2%)를
     * 신고하는 데 쓴다. 암호화해 저장하고 어떤 응답에도 원문을 내리지 않는다.
     */
    @Schema(description = "주민등록번호 13자리 — 비사업자 필수 · 하이픈 허용(900101-1234567). 사업자는 보내지 않는다",
            example = "9001011234567", nullable = true)
    private String residentRegistrationNumber;

    @Override
    public String toString() {
        // 요청 로깅에 고유식별정보가 남지 않게 한다.
        return "CreatorCompleteRegistrationRequest(showroomName=" + showroomName + ", businessType=" + businessType
                + ", residentRegistrationNumber=" + (residentRegistrationNumber == null ? null : "****") + ")";
    }

    @NotBlank(message = "은행 코드는 필수 입력값입니다.")
    @Size(min = 3, max = 3, message = "은행 코드는 3자리여야 합니다.")
    @Schema(description = "은행 표준 코드 (GET /v1/common/banks 조회)", example = "004")
    private String bankCode;

    @NotBlank(message = "계좌번호는 필수 입력값입니다.")
    @Pattern(
            regexp = "^[0-9]{10,16}$",
            message = "계좌번호는 10~16자리 숫자로 입력해 주세요."
    )
    @Schema(description = "계좌번호 (하이픈 없이 숫자 10~16자리)", example = "12345678901234")
    private String accountNumber;

    @NotBlank(message = "통장 사본 URL은 필수 입력값입니다.")
    @Schema(description = "통장 사본 URL", example = "https://s3.../bankbook.jpg")
    private String bankBookImageUrl;
}
