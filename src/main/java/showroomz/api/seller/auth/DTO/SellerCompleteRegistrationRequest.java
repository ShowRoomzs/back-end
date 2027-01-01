package showroomz.api.seller.auth.DTO;

import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "판매자 승인 후 필수 정보(배송 설정) 입력 요청")
public class SellerCompleteRegistrationRequest {

    @NotBlank(message = "받는 사람 이름을 입력해 주세요.")
    @Pattern(
            regexp = "^[가-힣a-zA-Z\\s]+$",
            message = "받는 사람 이름은 한글·영문·공백만 입력할 수 있습니다."
    )
    @Schema(description = "받는 사람 이름 (한글·영문·공백만)", example = "김담당")
    private String recipientName;

    @NotBlank(message = "받는 사람 연락처를 입력해 주세요.")
    @Pattern(
            regexp = "^01(?:0|1|[6-9])-\\d{3,4}-\\d{4}$",
            message = "올바른 휴대폰 번호 형식으로 입력해 주세요. (예: 010-1234-5678)"
    )
    @Schema(description = "받는 사람 연락처 (하이픈 포함)", example = "010-1234-5678")
    private String contact;

    @NotBlank(message = "주소를 검색해 입력해 주세요.")
    @Schema(description = "주소 (우편번호 검색 결과)", example = "서울특별시 강남구 테헤란로 123")
    private String address;

    @NotBlank(message = "상세 주소를 입력해 주세요.")
    @Schema(description = "상세 주소", example = "4층 401호")
    private String detailAddress;

    @NotNull(message = "기본 배송비를 입력해 주세요.")
    @Min(value = 0, message = "기본 배송비는 0 이상이어야 합니다.")
    @Schema(description = "기본 배송비", example = "3000")
    private Integer defaultDeliveryFee;

    @Min(value = 0, message = "무료배송 기준금액은 0 이상이어야 합니다.")
    @Schema(description = "무료배송 기준금액 (선택) — 비우거나 0 이면 무료배송 없음(0 은 null 로 저장)", example = "50000", nullable = true)
    private Integer freeShippingThreshold;

    @Min(value = 0, message = "제주 추가비는 0 이상이어야 합니다.")
    @Schema(description = "제주 추가비 (선택 · 미입력 시 0원)", example = "5000", nullable = true)
    private Integer jejuSurcharge;

    @Min(value = 0, message = "도서산간 추가비는 0 이상이어야 합니다.")
    @Schema(description = "도서산간 추가비 — 제주 제외 (선택 · 미입력 시 0원)", example = "5000", nullable = true)
    private Integer remoteAreaSurcharge;

    @NotNull(message = "발송 기한을 입력해 주세요.")
    @Min(value = 1, message = "발송 기한은 1~7영업일로 입력해 주세요.")
    @Max(value = 7, message = "발송 기한은 1~7영업일로 입력해 주세요.")
    @Schema(description = "발송 기한 — 공구 종료 후 N영업일(주말·공휴일 제외) · 1~7. "
            + "소비자 상품 상세에 「공구 종료 후 N영업일 이내 발송」으로 자동 표시된다", example = "3")
    private Integer shippingLeadDays;

    @NotBlank(message = "대표자 생년월일을 입력해 주세요.")
    @Pattern(regexp = "^\\d{4}-?\\d{2}-?\\d{2}$", message = "생년월일 형식이 올바르지 않습니다. (예: 1985-03-14)")
    @Schema(description = "대표자 생년월일 — 필수(파트너센터 약관 제9조① · 12-03new 수정요청 I-6). 법인 · 개인 구분 없이 받는다(이니시스 서브몰 "
            + "bthDt 필수 · 사업자 구분 필드 없음). `yyyy-MM-dd` 또는 `yyyyMMdd` · 암호화해 저장하고 조회 응답에는 값 대신 등록 여부만 내린다",
            example = "1985-03-14")
    private String representativeBirthdate;

    // 브랜드 프로필(1226 AK-20) — 검증은 PUT /v1/seller/basic-info/profile 과 같다. 저장은 BrandProfileWriter 한 곳에서 한다.
    @Schema(description = "브랜드명 — 2~20자 · 한글 · 영문 · 숫자 · 공백 · 중복 불가. 프로필을 보낼 때 필수. "
            + "값이 없으면(null) 프로필을 보내지 않은 것으로 보고 가입할 때 적은 브랜드명을 그대로 둔다",
            example = "코코브라운", nullable = true)
    private String marketName;

    @Size(max = 512)
    @Schema(description = "프로필 이미지 URL(선택) — `POST /v1/seller/images?type=MARKET` 이 돌려준 값(registerToken 으로 올릴 수 있다)",
            example = "https://cdn.showroomz.co.kr/market/12.jpg", nullable = true)
    private String marketImageUrl;

    @Size(max = 1000, message = "브랜드 소개는 1,000자까지 쓸 수 있어요.")
    @Schema(description = "브랜드 소개(선택) — 최대 1,000자 · 줄바꿈 가능", example = "건성·민감 피부를 위한 보습 스킨케어 브랜드예요.", nullable = true)
    private String marketDescription;

    @Size(max = 512)
    @Pattern(regexp = "^$|^https?://.+$", message = "http:// 또는 https://로 시작하는 주소를 넣어 주세요.")
    @Schema(description = "브랜드 사이트 링크(선택) — http:// · https:// 로 시작", example = "https://cocobrown.example", nullable = true)
    private String brandSiteUrl;
    // 반품비 · 교환비 입력은 1021 결정 노트 기-18 로 폐기 — 반품 · 교환 배송비는 상품 배송비로 자동 계산한다. 구 FE 가 보내도 무시된다.
}
