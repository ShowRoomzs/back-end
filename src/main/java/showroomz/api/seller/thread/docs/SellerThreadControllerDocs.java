package showroomz.api.seller.thread.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.common.attachment.dto.AttachmentDownloadRequest;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.AttachmentSummary;
import showroomz.api.common.attachment.dto.CompleteAttachmentRequest;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.api.seller.thread.dto.MessageItem;
import showroomz.api.seller.thread.dto.MessageListResponse;
import showroomz.api.seller.thread.dto.SendMessageRequest;
import showroomz.api.seller.thread.dto.ThreadListItem;
import showroomz.api.seller.thread.dto.ThreadSummaryResponse;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.util.List;

@Tag(name = "Seller - Thread", description = "파트너센터 스레드 API")
public interface SellerThreadControllerDocs {

    @Operation(
            summary = "좌측 스레드 목록",
            description = "운영자 채널이 항상 최상단 고정되고, 그 아래 연결됨(OPEN) 상태의 상대만 최근 메시지순으로 노출된다.\n\n" +
                    "휴면(DORMANT) 스레드는 REQUESTED와 동일하게 목록에서 완전히 제외된다(§13-12 #2 해소) — " +
                    "별도의 휴면 화면은 존재하지 않는다.\n\n" +
                    "`keyword`는 목록 상단 \"쇼룸명 검색\" 입력이다 — 값을 주면 상대 쇼룸명 부분 일치만 남고, " +
                    "상대가 없는 운영자 고정 채널은 검색 결과에서 빠진다(값이 없을 때만 최상단에 고정 노출).\n\n" +
                    "**권한:** SELLER"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = PageResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"content\": [\n" +
                                                    "    {\n" +
                                                    "      \"threadId\": 1,\n" +
                                                    "      \"counterpartName\": \"SHOWROOMZ 운영팀\",\n" +
                                                    "      \"counterpartImageUrl\": null,\n" +
                                                    "      \"operatorChannel\": true,\n" +
                                                    "      \"connectionStatus\": \"CONNECTED\",\n" +
                                                    "      \"creatorId\": null,\n" +
                                                    "      \"connectionId\": 3,\n" +
                                                    "      \"lastMessagePreview\": \"입점 승인되었습니다. 궁금한 점이 있으면 말씀해주세요.\",\n" +
                                                    "      \"lastMessageAt\": \"2026-08-01T10:00:00\",\n" +
                                                    "      \"unreadCount\": 0\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"threadId\": 55,\n" +
                                                    "      \"counterpartName\": \"민지의 쇼룸\",\n" +
                                                    "      \"counterpartImageUrl\": \"https://s3.ap-northeast-2.amazonaws.com/bucket/creator/12.jpg\",\n" +
                                                    "      \"operatorChannel\": false,\n" +
                                                    "      \"connectionStatus\": \"CONNECTED\",\n" +
                                                    "      \"creatorId\": 12,\n" +
                                                    "      \"connectionId\": 41,\n" +
                                                    "      \"lastMessagePreview\": \"촬영본 보내드렸습니다\",\n" +
                                                    "      \"lastMessageAt\": \"2026-08-08T14:22:10\",\n" +
                                                    "      \"unreadCount\": 3\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"pageInfo\": {\n" +
                                                    "    \"currentPage\": 1,\n" +
                                                    "    \"totalPages\": 1,\n" +
                                                    "    \"totalResults\": 2,\n" +
                                                    "    \"limit\": 20,\n" +
                                                    "    \"hasNext\": false\n" +
                                                    "  }\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<PageResponse<ThreadListItem>> getThreads(
            @Parameter(description = "쇼룸명 검색어 — 비우면 전체(운영자 채널 포함)", example = "민지의 쇼룸")
            @RequestParam(value = "keyword", required = false) String keyword,
            @ModelAttribute PagingRequest pagingRequest);

    @Operation(
            summary = "GNB 배지용 안 읽은 수 합계",
            description = "폴링 대상 경량 엔드포인트(§0). 실시간 알림 없이 이 값을 주기적으로 재조회해 배지를 갱신한다.\n\n**권한:** SELLER"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ThreadSummaryResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"unreadCount\": 5\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<ThreadSummaryResponse> getSummary();

    @Operation(
            summary = "메시지 조회(커서 페이징)",
            description = "최신순으로 내려주며, cursor 미지정 시 최신 페이지부터 시작한다. cursor는 직전 응답의 " +
                    "nextCursor를 그대로 넘긴다.\n\n**권한:** SELLER(본인 마켓 스레드만)"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = MessageListResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"content\": [\n" +
                                                    "    {\n" +
                                                    "      \"messageId\": 1001,\n" +
                                                    "      \"senderType\": \"SELLER\",\n" +
                                                    "      \"mine\": true,\n" +
                                                    "      \"content\": \"촬영본 보내드렸습니다\",\n" +
                                                    "      \"attachments\": [\n" +
                                                    "        {\n" +
                                                    "          \"attachmentId\": 501,\n" +
                                                    "          \"status\": \"UPLOADED\",\n" +
                                                    "          \"attachmentType\": \"VIDEO\",\n" +
                                                    "          \"fileUrl\": \"https://cdn.example.com/uploads/message/55/uuid.mp4\",\n" +
                                                    "          \"originalName\": \"촬영본.mp4\",\n" +
                                                    "          \"extension\": \"mp4\",\n" +
                                                    "          \"sizeBytes\": 31457280,\n" +
                                                    "          \"durationSeconds\": 58,\n" +
                                                    "          \"sortOrder\": 0\n" +
                                                    "        }\n" +
                                                    "      ],\n" +
                                                    "      \"createdAt\": \"2026-08-08T14:22:10\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"messageId\": 1000,\n" +
                                                    "      \"senderType\": \"CREATOR\",\n" +
                                                    "      \"mine\": false,\n" +
                                                    "      \"content\": \"네, 확인했습니다\",\n" +
                                                    "      \"attachments\": [],\n" +
                                                    "      \"createdAt\": \"2026-08-08T13:10:00\"\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"nextCursor\": 998,\n" +
                                                    "  \"hasNext\": true\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "본인 스레드가 아님",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_ACCESS_DENIED\",\n" +
                                                    "  \"message\": \"해당 스레드에 대한 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "존재하지 않는 스레드",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "스레드 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 스레드입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<MessageListResponse> getMessages(
            @Parameter(description = "스레드 ID", required = true, example = "55") @PathVariable("threadId") Long threadId,
            @Parameter(description = "커서(직전 응답의 nextCursor)", example = "998") @RequestParam(value = "cursor", required = false) Long cursor,
            @Parameter(description = "페이지 크기(기본 30)", example = "30") @RequestParam(value = "size", required = false) Integer size
    );

    @Operation(
            summary = "메시지 전송",
            description = "clientMessageId는 FE가 발급한 멱등키다. 같은 키로 재전송하면 신규 저장 대신 " +
                    "기존 메시지를 200으로 반환한다(§13-10) — 신규 전송은 201.\n\n" +
                    "**권한:** SELLER(본인 마켓 스레드만, 휴면 스레드는 작성 불가)" +
                    "\n\n" +
                    "**운영팀 채널의 요청(68 계획 AJ-51)** — 다른 화면에서 들어온 글이면 `requestType`과 대상(`targetType` · `targetId`)을 함께 보낸다. " +
                    "요청 이름에 맞는 종류이고 내 것이어야 한다(400 `MESSAGE_REQUEST_TARGET_INVALID`). " +
                    "카드에 답하는 글이면 `replyToMessageId`를 보낸다(400 `MESSAGE_REPLY_TARGET_INVALID`). " +
                    "「소비자 문의 확인」 카드(`CONSUMER_INQUIRY_CHECK`)의 [답변 쓰기]도 이 값으로 보낸다 — 첨부 없이 1,000자까지 한 번(409 `INQUIRY_BRAND_CHECK_ALREADY_ANSWERED` · " +
                    "운영팀이 먼저 소비자에게 답했으면 `INQUIRY_BRAND_CHECK_CLOSED`). 둘을 함께 보내거나 운영팀 채널이 아니면 400이다."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "201",
                    description = "신규 전송 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = MessageItem.class),
                            examples = {
                                    @ExampleObject(
                                            name = "신규 전송",
                                            value = "{\n" +
                                                    "  \"messageId\": 1001,\n" +
                                                    "  \"senderType\": \"SELLER\",\n" +
                                                    "  \"mine\": true,\n" +
                                                    "  \"content\": \"촬영본 보내드렸습니다\",\n" +
                                                    "  \"attachments\": [\n" +
                                                    "    {\n" +
                                                    "      \"attachmentId\": 501,\n" +
                                                    "      \"status\": \"UPLOADED\",\n" +
                                                    "      \"attachmentType\": \"VIDEO\",\n" +
                                                    "      \"fileUrl\": \"https://cdn.example.com/uploads/message/55/uuid.mp4\",\n" +
                                                    "      \"originalName\": \"촬영본.mp4\",\n" +
                                                    "      \"extension\": \"mp4\",\n" +
                                                    "      \"sizeBytes\": 31457280,\n" +
                                                    "      \"durationSeconds\": 58,\n" +
                                                    "      \"sortOrder\": 0\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"createdAt\": \"2026-08-08T14:22:10\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "200",
                    description = "멱등 재전송 — 기존 메시지 반환",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = MessageItem.class),
                            examples = {
                                    @ExampleObject(
                                            name = "멱등 재전송",
                                            value = "{\n" +
                                                    "  \"messageId\": 1001,\n" +
                                                    "  \"senderType\": \"SELLER\",\n" +
                                                    "  \"mine\": true,\n" +
                                                    "  \"content\": \"촬영본 보내드렸습니다\",\n" +
                                                    "  \"attachments\": [\n" +
                                                    "    {\n" +
                                                    "      \"attachmentId\": 501,\n" +
                                                    "      \"status\": \"UPLOADED\",\n" +
                                                    "      \"attachmentType\": \"VIDEO\",\n" +
                                                    "      \"fileUrl\": \"https://cdn.example.com/uploads/message/55/uuid.mp4\",\n" +
                                                    "      \"originalName\": \"촬영본.mp4\",\n" +
                                                    "      \"extension\": \"mp4\",\n" +
                                                    "      \"sizeBytes\": 31457280,\n" +
                                                    "      \"durationSeconds\": 58,\n" +
                                                    "      \"sortOrder\": 0\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"createdAt\": \"2026-08-08T14:22:10\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "content와 attachmentIds가 모두 비어 있음(MESSAGE_EMPTY) 등",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "빈 메시지",
                                            value = "{\n" +
                                                    "  \"code\": \"MESSAGE_EMPTY\",\n" +
                                                    "  \"message\": \"메시지 내용 또는 첨부 중 하나는 필요합니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "첨부 개수 초과",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_COUNT_EXCEEDED\",\n" +
                                                    "  \"message\": \"첨부는 메시지 1건당 최대 20개까지 가능합니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "첨부 용량 초과",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_SIZE_EXCEEDED\",\n" +
                                                    "  \"message\": \"첨부 총 용량은 메시지 1건당 500MB를 초과할 수 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "본인 스레드가 아님",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_ACCESS_DENIED\",\n" +
                                                    "  \"message\": \"해당 스레드에 대한 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "존재하지 않는 스레드",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "스레드 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 스레드입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "휴면 스레드에 전송 시도(THREAD_DORMANT) 또는 이미 다른 메시지에 연결된 첨부",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "휴면 스레드",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_DORMANT\",\n" +
                                                    "  \"message\": \"연결이 해제된 스레드입니다. 열람만 가능합니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "첨부 이미 연결됨",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_ALREADY_ATTACHED\",\n" +
                                                    "  \"message\": \"이미 다른 메시지에 연결된 첨부입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<MessageItem> sendMessage(
            @Parameter(description = "스레드 ID", required = true, example = "55") @PathVariable("threadId") Long threadId,
            @Valid @RequestBody SendMessageRequest request
    );

    @Operation(
            summary = "읽음 처리",
            description = "현재 스레드의 마지막 메시지까지 읽음으로 표시한다.\n\n**권한:** SELLER(본인 마켓 스레드만)"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "처리 성공 (본문 없음)"),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "본인 스레드가 아님",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_ACCESS_DENIED\",\n" +
                                                    "  \"message\": \"해당 스레드에 대한 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "존재하지 않는 스레드",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "스레드 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 스레드입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<Void> markRead(
            @Parameter(description = "스레드 ID", required = true, example = "55") @PathVariable("threadId") Long threadId
    );

    @Operation(
            summary = "첨부 업로드용 Presigned URL 발급",
            description = "서버가 확장자(§2-1)·개별 파일 크기를 먼저 검증하고 PENDING 첨부 행을 선(先)생성한 뒤 " +
                    "S3 presigned PUT URL을 발급한다(§4-1 ①). 실제 파일은 서버를 거치지 않고 이 URL로 S3에 " +
                    "직접 PUT한다 — 응답의 requiredContentType과 정확히 같은 Content-Type 헤더로 PUT해야 한다.\n\n" +
                    "**권한:** SELLER(본인 마켓 스레드만)"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "201",
                    description = "발급 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = PresignResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "발급 성공",
                                            value = "{\n" +
                                                    "  \"attachmentId\": 501,\n" +
                                                    "  \"uploadUrl\": \"https://bucket.s3.ap-northeast-2.amazonaws.com/uploads/message/55/uuid.mp4?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=900&...\",\n" +
                                                    "  \"requiredContentType\": \"video/mp4\",\n" +
                                                    "  \"expiresInSeconds\": 900\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "허용되지 않는 확장자 또는 500MB 초과 단일 파일",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "확장자 미허용",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_EXTENSION_NOT_ALLOWED\",\n" +
                                                    "  \"message\": \"허용되지 않는 파일 형식입니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "용량 초과",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_SIZE_EXCEEDED\",\n" +
                                                    "  \"message\": \"첨부 총 용량은 메시지 1건당 500MB를 초과할 수 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "본인 스레드가 아님",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_ACCESS_DENIED\",\n" +
                                                    "  \"message\": \"해당 스레드에 대한 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "존재하지 않는 스레드",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "스레드 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"THREAD_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 스레드입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<PresignResponse> createPresignedUpload(
            @Parameter(description = "스레드 ID", required = true, example = "55") @PathVariable("threadId") Long threadId,
            @Valid @RequestBody PresignRequest request
    );

    @Operation(
            summary = "첨부 업로드 완료 통지",
            description = "S3 직접 PUT이 끝난 뒤 호출한다. 서버가 HeadObject로 실제 업로드 크기·Content-Type을 " +
                    "재확인해 UPLOADED로 전환한다(§4-1 ③). 선언 값과 실측이 어긋나면 400이 아니라 200 + " +
                    "status=REJECTED로 응답한다 — 검증 자체는 정상 수행됐고 결과가 거절일 뿐이므로, FE는 " +
                    "응답의 status 필드로 성공/거절을 판정해야 한다.\n\n**권한:** SELLER(본인이 올린 첨부만)"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "검증 완료 — status로 UPLOADED/REJECTED 판정",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = AttachmentSummary.class),
                            examples = {
                                    @ExampleObject(
                                            name = "업로드 완료",
                                            value = "{\n" +
                                                    "  \"attachmentId\": 501,\n" +
                                                    "  \"status\": \"UPLOADED\",\n" +
                                                    "  \"attachmentType\": \"VIDEO\",\n" +
                                                    "  \"fileUrl\": \"https://cdn.example.com/uploads/message/55/uuid.mp4\",\n" +
                                                    "  \"originalName\": \"촬영본.mp4\",\n" +
                                                    "  \"extension\": \"mp4\",\n" +
                                                    "  \"sizeBytes\": 31457280,\n" +
                                                    "  \"durationSeconds\": 58,\n" +
                                                    "  \"sortOrder\": null\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "검증 거절",
                                            value = "{\n" +
                                                    "  \"attachmentId\": 501,\n" +
                                                    "  \"status\": \"REJECTED\",\n" +
                                                    "  \"attachmentType\": \"VIDEO\",\n" +
                                                    "  \"fileUrl\": null,\n" +
                                                    "  \"originalName\": \"촬영본.mp4\",\n" +
                                                    "  \"extension\": \"mp4\",\n" +
                                                    "  \"sizeBytes\": 31457280,\n" +
                                                    "  \"durationSeconds\": null,\n" +
                                                    "  \"sortOrder\": null\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "S3에 아직 업로드되지 않음(ATTACHMENT_NOT_UPLOADED)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "업로드 미완료",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_NOT_UPLOADED\",\n" +
                                                    "  \"message\": \"업로드가 완료되지 않은 첨부입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "본인이 올린 첨부가 아님",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음",
                                            value = "{\n" +
                                                    "  \"code\": \"ATTACHMENT_ACCESS_DENIED\",\n" +
                                                    "  \"message\": \"해당 첨부에 대한 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<AttachmentSummary> completeUpload(
            @Parameter(description = "첨부 ID", required = true, example = "501") @PathVariable("attachmentId") Long attachmentId,
            @Valid @RequestBody(required = false) CompleteAttachmentRequest request
    );

    @Operation(
            summary = "첨부 다운로드 URL 일괄 발급",
            description = """
                    대화 첨부를 다운로드할 presigned GET URL을 **한 번에** 발급한다(§13-8 · §13-9).
                    파일 하나를 누를 때도, 메시지의 **전체 다운로드**도 이 API 하나다 — 파일 하나면 ID 하나를 보낸다.

                    **FE 처리** — 응답 순서대로 URL마다 숨긴 `<a download>`를 클릭하거나 약간의 간격을 두고 차례로 연다.
                    파일은 서버를 거치지 않고 S3에서 바로 내려오며, 원본 파일명으로 저장되도록 Content-Disposition이
                    서명에 들어 있다. 브라우저가 처음 한 번 「여러 파일 다운로드 허용」을 물을 수 있다(ZIP으로 묶지 않는다).

                    - 응답은 요청한 `attachmentIds` 순서를 따른다. 같은 ID는 한 번만 발급한다.
                    - **전부 되거나 전부 안 된다** — 하나라도 권한이 없거나 업로드가 끝나지 않았으면 아무 URL도 발급하지 않는다.
                    - URL은 300초 뒤 만료된다. 만료는 다운로드가 **시작되는** 시점에만 검사하므로 큰 파일을 차례로 받아도
                      문제없다. 다만 캐시하지 말고 클릭할 때마다 새로 받는다.
                    - 메시지 목록의 `fileUrl`은 미리보기 · 재생용이다 — 저장은 반드시 이 API로 받아야 파일명이 UUID가 되지 않는다.
                    - 아직 메시지에 붙지 않은(전송 전) 첨부는 올린 본인만 받을 수 있다.

                    최대 20개(메시지 1건의 첨부 상한). 이전의 `GET /v1/seller/attachments/{attachmentId}/download`(단건)는 이 API로 대체됐다.

                    **권한:** SELLER (본인 스레드의 첨부만 — 상대가 보낸 첨부도 포함)
                    """
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "요청 순서대로 발급된 URL 목록",
                    content = @Content(mediaType = "application/json",
                            array = @io.swagger.v3.oas.annotations.media.ArraySchema(
                                    schema = @Schema(implementation = AttachmentDownloadResponse.class)),
                            examples = @ExampleObject(name = "전체 다운로드(2건)", value = """
                                    [
                                      {"attachmentId": 501, "downloadUrl": "https://bucket.s3.ap-northeast-2.amazonaws.com/uploads/message/55/uuid-1.mp4?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=300&...", "originalName": "촬영본.mp4", "sizeBytes": 31457280, "expiresInSeconds": 300},
                                      {"attachmentId": 502, "downloadUrl": "https://bucket.s3.ap-northeast-2.amazonaws.com/uploads/message/55/uuid-2.pdf?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=300&...", "originalName": "촬영가이드.pdf", "sizeBytes": 204800, "expiresInSeconds": 300}
                                    ]
                                    """))),
            @ApiResponse(responseCode = "400", description = "attachmentIds가 비었거나 20개 초과 · null 포함 (`INVALID_INPUT`) / "
                    + "업로드가 끝나지 않은 첨부 포함 (`ATTACHMENT_NOT_UPLOADED`)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "없는 첨부 · 전송 전인 남의 첨부 포함 (`ATTACHMENT_ACCESS_DENIED`) / "
                    + "본인 스레드가 아닌 첨부 포함 (`THREAD_ACCESS_DENIED`)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<List<AttachmentDownloadResponse>> getDownloadUrls(
            @Valid @RequestBody AttachmentDownloadRequest request
    );

    @Operation(
            summary = "상대 활동 이력",
            description = """
                    대화 헤더 「인플루언서명 ▾」의 활동 이력 3줄 — 정산 조정 협의 · 운영팀 중재 이슈 · 공구 중단 이력입니다(1220 Y-5).

                    **권한:** SELLER — 내 스레드 · **연결된 상대만**

                    - 세는 범위는 상대 계정 전체입니다(나와의 거래만이 아닙니다). 0건이면 「없음」으로 그립니다.
                    - 금액 · 매출 · 누구와 있었던 일인지는 내리지 않습니다.
                    - `settlementAdjustment.latestResultLabel` — 「1건 · 합의 완료」의 뒷부분
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "활동 이력",
                    content = @Content(schema = @Schema(implementation = showroomz.api.common.thread.dto.ActivityHistoryResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "joinedAt": null,
                                      "settlementAdjustment": {"count": 1, "latestAt": "2026-09-03T05:10:00Z", "latestResultLabel": "합의 완료"},
                                      "operatorMediation": {"count": 0, "latestAt": null, "latestResultLabel": null},
                                      "groupBuySuspension": {"count": 0, "latestAt": null, "latestResultLabel": null}
                                    }
                                    """))),
            @ApiResponse(responseCode = "403", description = "본인 스레드가 아님 · 연결이 끊긴 상대 (`THREAD_ACCESS_DENIED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 스레드 · 운영팀 채널 (`THREAD_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<showroomz.api.common.thread.dto.ActivityHistoryResponse> getActivityHistory(
            @Parameter(description = "스레드 ID", example = "55", required = true) Long threadId);
}
