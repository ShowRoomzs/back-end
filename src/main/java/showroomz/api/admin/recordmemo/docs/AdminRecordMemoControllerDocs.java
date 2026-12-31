package showroomz.api.admin.recordmemo.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.global.dto.PagingRequest;

@Tag(name = "Admin - Record Memo", description = "주문 · 반품·교환 · 환불 · 정산 운영자 메모(68 계획 3-10)")
public interface AdminRecordMemoControllerDocs {

    @Operation(
            summary = "운영자 메모 목록",
            description = """
                    한 기록에 쌓인 운영자 메모 — 최근 순. 운영자만 본다(브랜드 · 소비자 화면에 나가지 않는다).

                    `targetType` — ORDER(하위주문 id · AH-20) · CLAIM(반품·교환 id · AH-27) · REFUND(환불 id · AH-33) · SETTLEMENT(정산 id · AI-28)

                    **권한:** ADMIN
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "ADMIN_RECORD_MEMO_TARGET_NOT_FOUND",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    AdminRecordMemoDto.MemoPage memos(@Parameter(description = "ORDER · CLAIM · REFUND · SETTLEMENT") RecordMemoTarget targetType,
                                      Long targetId, @ParameterObject PagingRequest paging,
                                      @Parameter(hidden = true) UserPrincipal principal);

    @Operation(
            summary = "운영자 메모 남기기",
            description = """
                    300자 · 쌓이기만 한다 — **고치거나 지울 수 없다**(AF-59와 같은 규칙). 여러 건 화면에서 고른 기록 모두에 같은 글을 한 행씩 저장한다
                    (`targetIds` 1 ~ 100개 · 하나라도 없는 기록이면 아무것도 저장하지 않는다).

                    **권한:** ADMIN
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장"),
            @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE — 빈 글 · 300자 초과 · 대상 0개 · 101개 이상",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "ADMIN_RECORD_MEMO_TARGET_NOT_FOUND",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    AdminRecordMemoDto.CreateResponse create(RecordMemoTarget targetType, AdminRecordMemoDto.CreateRequest request,
                                             @Parameter(hidden = true) UserPrincipal principal);
}
