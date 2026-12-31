package showroomz.api.admin.notice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Schema(description = "공지 수정 요청 (기획 §20-2) — 저장은 상태를 건드리지 않는다. "
        + "게시 종료 상태에서 저장해도 재게시되지 않는다.")
public class AdminNoticeUpdateRequest {

    @NotBlank(message = "제목은 필수 입력값입니다.")
    @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
    @Schema(description = "제목 (필수 · 100자)", maxLength = 100, example = "SHOWROOMZ 앱 v1.2 업데이트 안내")
    private String title;

    @NotBlank(message = "본문은 필수 입력값입니다.")
    @Schema(description = "본문 (필수, 리치 에디터 HTML · 글자 수 제한 없음). 문단 · 제목 1 ~ 3 · 굵게 · 기울임 · 밑줄 · 취소선 · 목록 · 링크 · 사진 · 표 · 구분선만 남기고 저장한다. "
            + "사진은 3장, 합계 10MB까지", example = "<p>안녕하세요, SHOWROOMZ입니다.</p>")
    private String content;

    @Schema(description = "중요 표시 여부 — 수정 시 해제도 가능하다 (미입력 시 false)", example = "true")
    private Boolean pinned;

    public boolean isPinned() {
        return Boolean.TRUE.equals(pinned);
    }
}
