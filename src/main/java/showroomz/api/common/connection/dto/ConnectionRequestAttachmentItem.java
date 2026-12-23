package showroomz.api.common.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.type.ConnectionRequestAttachmentStatus;

/** 연결 요청 첨부 한 줄(61 설계서 2-6) — 받기는 {@code GET …/connection-requests/attachments/{attachmentId}/download}. */
@Schema(description = "연결 요청 첨부")
public record ConnectionRequestAttachmentItem(
        @Schema(example = "7") Long attachmentId,
        @Schema(description = "PENDING(업로드 확인 전) · UPLOADED(요청에 붙일 수 있음) · REJECTED(크기 · 형식이 규칙 밖 — 다시 올려야 함)",
                example = "UPLOADED") ConnectionRequestAttachmentStatus status,
        @Schema(description = "원래 파일 이름", example = "브랜드소개서.pdf") String name,
        @Schema(example = "2483011") Long sizeBytes,
        @Schema(example = "application/pdf") String contentType) {

    public static ConnectionRequestAttachmentItem of(ConnectionRequestAttachment a) {
        return new ConnectionRequestAttachmentItem(a.getId(), a.getStatus(), a.getOriginalName(), a.getSizeBytes(),
                a.getContentType());
    }
}
