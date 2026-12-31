package showroomz.api.admin.terms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** 약관 본문 미리보기 요청(12-03 수정요청 D-3) — 등록 화면 본문 칸의 값 그대로. */
@Schema(name = "AdminTermsContentPreviewRequest")
public record AdminTermsContentPreviewRequest(
        @NotBlank(message = "본문은 필수 입력값입니다.")
        @Schema(description = "본문 — 등록 요청의 content 와 같은 값", example = "<h2>제1조(목적)</h2><p onclick=\"x()\">이 약관은 ...</p><script>x()</script>")
        String content,
        @Schema(description = "문서 ID(68 계획 · AJ-42) — 보내면 그 문서의 마지막 버전과 바뀐 곳(`changes`)을 함께 돌려준다", nullable = true, example = "4")
        Long documentId
) {
}
