package showroomz.api.admin.broadcast.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.*;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.attachment.dto.AttachmentDownloadRequest;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.util.List;

@Tag(name = "Admin - Broadcast", description = "관리자 운영팀 채널 — 전체 메시지 · 자주 쓰는 답변 API")
public interface AdminBroadcastControllerDocs {

    @Operation(summary = "전체 메시지 — 받는 사람 고르기", description = """
            받을 수 있는 회원을 브랜드와 인플루언서로 나누어 모두 내려 줍니다(나누어 받지 않습니다).
            승인 전 신청자와 탈퇴한 회원은 없고, 정지 중인 회원은 있습니다. 「공구 판매 중 5곳만」은 `selling = true`인 것만 고르면 됩니다.

            **권한:** ADMIN""")
    Candidates candidates();

    @Operation(summary = "전체 메시지 보내기", description = """
            고른 운영팀 채널마다 「공지」 카드(`cardType = OPERATOR_BROADCAST`)를 남기고 「운영팀 공지」 알림을 보냅니다.

            - 저장하면 바로 응답하고, 보내기는 뒤에서 이어집니다. 화면을 닫아도 계속됩니다.
            - 채널의 순서와 미리보기, 「답할 것」은 바뀌지 않습니다.
            - 고르는 사이에 탈퇴한 회원에게는 보내지 않습니다. 「브랜드 7곳에 보냈습니다」의 수는 응답의 `brandCount` · `influencerCount`를 씁니다.
            - 같은 `clientKey`로 다시 요청하면 200과 처음 보낸 메시지를 돌려줍니다.
            - 보낸 뒤에는 고치거나 지울 수 없고 예약 보내기는 없습니다. 쓰던 글은 브라우저에만 저장합니다.

            **권한:** ADMIN""")
    @ApiResponse(responseCode = "201", description = "보냄")
    @ApiResponse(responseCode = "200", description = "이미 보낸 요청")
    @ApiResponse(responseCode = "400", description = "`INVALID_INPUT_VALUE`(제목 · 내용 · 받는 사람) · `BROADCAST_RECIPIENT_REQUIRED`(받을 수 있는 회원이 없음) · "
            + "`ATTACHMENT_COUNT_EXCEEDED` · `ATTACHMENT_NOT_UPLOADED`")
    @ApiResponse(responseCode = "403", description = "`ATTACHMENT_ACCESS_DENIED` — 내가 올리지 않았거나 오래되어 지워진 첨부(올린 지 7일)")
    @ApiResponse(responseCode = "409", description = "`ATTACHMENT_ALREADY_ATTACHED`")
    ResponseEntity<Item> send(SendRequest request, @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "보낸 전체 메시지 목록", description = "최근에 보낸 순입니다. 읽음은 채널의 「읽음」과 같은 기준입니다.\n\n**권한:** ADMIN")
    PageResponse<Item> list(PagingRequest paging);

    @Operation(summary = "보낸 전체 메시지 상세", description = """
            내용 · 첨부와 받은 곳을 내려 줍니다. 읽지 않은 곳(`unread`)과 읽은 곳(`read`)에 담당자 이름과 휴대폰이 있습니다. 이 조회는 개인정보 접근 기록에 남습니다.

            **권한:** ADMIN""")
    @ApiResponse(responseCode = "404", description = "`BROADCAST_NOT_FOUND`")
    Detail detail(@Parameter(example = "12") Long broadcastId);

    @Operation(summary = "전체 메시지 첨부 — 업로드 URL", description = """
            채널 첨부와 같은 순서입니다: 이 API → S3에 PUT → complete. 파일 형식은 채널과 같고, 20개까지 · 한 개 500MB입니다.

            **권한:** ADMIN""")
    @ApiResponse(responseCode = "400", description = "`ATTACHMENT_EXTENSION_NOT_ALLOWED` · `ATTACHMENT_SIZE_EXCEEDED`")
    ResponseEntity<PresignResponse> presign(PresignRequest request, @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "전체 메시지 첨부 — 업로드 완료", description = "크기나 형식이 어긋나면 200과 `status = REJECTED`입니다.\n\n**권한:** ADMIN")
    @ApiResponse(responseCode = "400", description = "`ATTACHMENT_NOT_UPLOADED`")
    Attachment complete(@Parameter(example = "7") Long attachmentId, @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "전체 메시지 첨부 — 다운로드 URL", description = "보낸 메시지의 첨부입니다. URL은 5분 동안 쓸 수 있습니다.\n\n**권한:** ADMIN")
    List<AttachmentDownloadResponse> download(AttachmentDownloadRequest request, @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "자주 쓰는 답변 목록", description = "운영자 모두가 함께 쓰는 목록입니다. 이름순으로 모두 내려 줍니다.\n\n**권한:** ADMIN")
    List<QuickReply> quickReplies();

    @Operation(summary = "자주 쓰는 답변 추가", description = "이름 100자 · 내용 1,000자까지입니다.\n\n**권한:** ADMIN")
    @ApiResponse(responseCode = "201", description = "추가함")
    ResponseEntity<QuickReply> createQuickReply(QuickReplyRequest request, @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "자주 쓰는 답변 수정", description = "마지막에 고친 운영자와 시각을 저장합니다.\n\n**권한:** ADMIN")
    @ApiResponse(responseCode = "404", description = "`QUICK_REPLY_NOT_FOUND`")
    QuickReply updateQuickReply(@Parameter(example = "3") Long quickReplyId, QuickReplyRequest request,
                                @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "자주 쓰는 답변 삭제", description = "**권한:** ADMIN")
    @ApiResponse(responseCode = "204", description = "삭제함")
    @ApiResponse(responseCode = "404", description = "`QUICK_REPLY_NOT_FOUND`")
    ResponseEntity<Void> deleteQuickReply(@Parameter(example = "3") Long quickReplyId, @Parameter(hidden = true) UserPrincipal principal);
}
