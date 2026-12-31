package showroomz.api.admin.terms.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Getter
@NoArgsConstructor
@Schema(description = "새 버전 등록(개정) 요청 (기획 §21-5) — 문서명·유형·대상은 문서 속성이라 받지 않는다. "
        + "등록 후 상태는 시행 예정이며, 시행일 00:00에 서버 배치가 교체한다.")
public class AdminTermsVersionRegisterRequest {

    @NotBlank(message = "버전 번호는 필수 입력값입니다.")
    @Schema(description = "버전 번호 (필수) — 숫자와 점만. 접두 `v`는 화면 표기라 값에 포함하지 않는다",
            example = "3.2")
    private String versionNumber;

    @NotNull(message = "시행일은 필수 입력값입니다.")
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Schema(description = "시행일 (필수) — 등록일(고지일) + 7일 이후. 불리한 변경이면 + 30일 이후(2026-11-10)",
            example = "2026-09-01", type = "string", format = "date")
    private LocalDate effectiveDate;

    @NotNull(message = "불리한 변경 여부는 필수 입력값입니다.")
    @Schema(description = "이용자에게 불리한 변경인가 (필수) — true 면 시행 30일 전, false 면 7일 전까지 고지해야 한다. "
            + "고지일은 등록일이다(소비자 대상은 등록 즉시 알림함 공지)", example = "false")
    private Boolean unfavorableChange;

    @NotBlank(message = "본문은 필수 입력값입니다.")
    @Schema(description = "본문 (필수) — HTML. 허용 태그(h1~h4 · p · ul · li · table · tr · th · td · br · strong)만 남기고 속성 · 나머지 태그는 지운다. "
            + "태그 없는 일반 텍스트는 줄마다 <p> 로 감싼다. 등록 후 수정할 수 없으니 미리보기(POST /v1/admin/terms/content-preview)로 확인한다",
            example = "<h2>제1조(목적)</h2><p>이 약관은 ...</p>")
    private String content;

    @jakarta.validation.constraints.Size(max = 100, message = "개정 사유는 100자까지 쓸 수 있어요.")
    @Schema(description = "개정 사유(68 계획 · AJ-8) — 소비자 이용약관 · 서비스 운영정책의 새 버전이면 필수(100자). 나머지 문서 · 첫 버전은 "
            + "보내지 않는다(보내도 저장하지 않음)", example = "공동구매 취소 기준을 바꿨어요.", nullable = true)
    private String revisionReason;
}
