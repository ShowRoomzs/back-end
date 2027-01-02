package showroomz.api.common.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.contract.type.ContractDraftSubmissionStatus;

import java.time.LocalDateTime;

/** 대화방의 콘텐츠 초안(Y-22) — 인플루언서가 초안을 낼 때 가리킨 메시지에 붙는다. 상태는 카드에 박지 않고 지금 값을 읽는다. */
@Schema(name = "ThreadMessageDraft", description = "콘텐츠 초안 — 이 메시지로 낸 초안의 지금 상태. "
        + "승인은 `POST /v1/seller/contracts/{contractId}/draft-approvals`(`submissionId`), 수정 요청은 "
        + "`POST /v1/seller/contracts/{contractId}/draft-submissions/{submissionId}/revision-request`")
public record MessageDraft(
        @Schema(description = "초안 제출 id", example = "21") Long submissionId,
        @Schema(example = "41") Long contractId,
        @Schema(example = "CTR-20260813-041") String contractNumber,
        @Schema(description = "계약 제목(공구명)", example = "겨울 리페어 크림 공구") String contractTitle,
        @Schema(example = "릴스 1차 초안") String title,
        @Schema(description = "인플루언서가 적은 글", nullable = true) String note,
        @Schema(description = "PENDING(회신 대기) · APPROVED · REVISION_REQUESTED · DEEMED_APPROVED(승인 간주)", example = "PENDING")
        ContractDraftSubmissionStatus status,
        @Schema(example = "회신 대기") String statusLabel,
        @Schema(description = "제출 = 브랜드 수령 시각") LocalDateTime submittedAt,
        @Schema(description = "회신 기한 — 지나면 승인 간주") LocalDateTime reviewDueAt,
        @Schema(description = "회신 시각 — 회신 전이면 null", nullable = true) LocalDateTime decidedAt,
        @Schema(description = "수정 요청 내용", nullable = true) String decisionNote,
        @Schema(description = "[파트너센터] 지금 승인 · 수정 요청을 할 수 있는가 — 스튜디오는 항상 false", example = "true") boolean respondable) {
}
