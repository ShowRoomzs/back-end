package showroomz.api.admin.terms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.terms.type.TermsContentFormat;

/** 약관 본문 미리보기 응답(12-03 수정요청 D-3) — 등록하면 저장될 본문 그대로. */
@Schema(name = "AdminTermsContentPreviewResponse")
public record AdminTermsContentPreviewResponse(
        @Schema(description = "정리된 본문 — 등록하면 이 값이 저장된다", example = "<h2>제1조(목적)</h2><p>이 약관은 ...</p>")
        String content,
        @Schema(description = "본문 형식 — 등록은 언제나 HTML", example = "HTML")
        TermsContentFormat contentFormat
) {
}
