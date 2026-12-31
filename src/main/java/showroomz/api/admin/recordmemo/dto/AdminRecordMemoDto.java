package showroomz.api.admin.recordmemo.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.global.dto.PaginationInfo;

import java.time.LocalDateTime;
import java.util.List;

/** 거래 기록 운영자 메모(68 계획 3-10 · AH-20 · AH-27 · AH-33 · AI-28). */
public final class AdminRecordMemoDto {

    private AdminRecordMemoDto() {
    }

    @Schema(name = "AdminRecordMemo")
    public record Memo(
            @Schema(example = "301") Long memoId,
            @Schema(description = "ORDER(하위주문) · CLAIM(반품·교환) · REFUND(환불) · SETTLEMENT(정산)", example = "ORDER")
            RecordMemoTarget targetType,
            @Schema(description = "대상 id — ORDER 는 하위주문 id(deliveryGroupId)", example = "1025") Long targetId,
            @Schema(description = "작성 운영자 이름 — 작성 당시", example = "김운영") String authorName,
            @Schema(example = "브랜드 담당자 통화 — 12.31 발송 약속") String content,
            LocalDateTime createdAt,
            @Schema(description = "내가 쓴 메모인가") boolean mine
    ) {
    }

    @Schema(name = "AdminRecordMemoPage")
    public record MemoPage(List<Memo> content, PaginationInfo pageInfo) {
    }

    @Schema(name = "AdminRecordMemoCreateRequest", description = "여러 건에 같은 메모 — 대상마다 한 행씩 저장한다. 300자 · 저장하면 고치거나 지울 수 없다")
    public record CreateRequest(
            @NotEmpty @Size(max = 100) @Schema(description = "대상 id 1 ~ 100개", example = "[1025, 1026]") List<Long> targetIds,
            @NotBlank @Size(max = 300) @Schema(example = "브랜드 담당자 통화 — 12.31 발송 약속") String content
    ) {
    }

    @Schema(name = "AdminRecordMemoCreateResponse")
    public record CreateResponse(@Schema(description = "저장한 메모 — 대상 순서대로") List<Memo> memos) {
    }
}
