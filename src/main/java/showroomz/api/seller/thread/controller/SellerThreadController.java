package showroomz.api.seller.thread.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.attachment.dto.AttachmentDownloadRequest;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.AttachmentSummary;
import showroomz.api.common.attachment.dto.CompleteAttachmentRequest;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.api.seller.thread.docs.SellerThreadControllerDocs;
import showroomz.api.seller.thread.dto.MessageItem;
import showroomz.api.seller.thread.dto.MessageListResponse;
import showroomz.api.seller.thread.dto.SendMessageRequest;
import showroomz.api.seller.thread.dto.ThreadListItem;
import showroomz.api.seller.thread.dto.ThreadSummaryResponse;
import showroomz.api.seller.thread.service.SellerThreadService;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SellerThreadController implements SellerThreadControllerDocs {

    private static final int DEFAULT_MESSAGE_PAGE_SIZE = 30;

    private final SellerThreadService sellerThreadService;

    @Override
    @GetMapping("/v1/seller/connections/threads")
    public ResponseEntity<PageResponse<ThreadListItem>> getThreads(
            @RequestParam(value = "keyword", required = false) String keyword,
            @ModelAttribute PagingRequest pagingRequest) {
        return ResponseEntity.ok(sellerThreadService.getThreads(getCurrentSellerEmail(), keyword, pagingRequest));
    }

    @Override
    @GetMapping("/v1/seller/connections/summary")
    public ResponseEntity<ThreadSummaryResponse> getSummary() {
        return ResponseEntity.ok(sellerThreadService.getSummary(getCurrentSellerEmail()));
    }

    @Override
    @GetMapping("/v1/seller/threads/{threadId}/messages")
    public ResponseEntity<MessageListResponse> getMessages(
            @PathVariable("threadId") Long threadId,
            @RequestParam(value = "cursor", required = false) Long cursor,
            @RequestParam(value = "size", required = false) Integer size) {
        int pageSize = (size == null || size <= 0) ? DEFAULT_MESSAGE_PAGE_SIZE : size;
        return ResponseEntity.ok(sellerThreadService.getMessages(getCurrentSellerEmail(), threadId, cursor, pageSize));
    }

    @Override
    @PostMapping("/v1/seller/threads/{threadId}/messages")
    public ResponseEntity<MessageItem> sendMessage(
            @PathVariable("threadId") Long threadId,
            @Valid @RequestBody SendMessageRequest request) {
        SellerThreadService.SendMessageOutcome outcome =
                sellerThreadService.sendMessage(getCurrentSellerEmail(), threadId, request);
        HttpStatus status = outcome.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(outcome.item());
    }

    @Override
    @PostMapping("/v1/seller/threads/{threadId}/read")
    public ResponseEntity<Void> markRead(@PathVariable("threadId") Long threadId) {
        sellerThreadService.markRead(getCurrentSellerEmail(), threadId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/seller/threads/{threadId}/attachments/presign")
    public ResponseEntity<PresignResponse> createPresignedUpload(
            @PathVariable("threadId") Long threadId,
            @Valid @RequestBody PresignRequest request) {
        PresignResponse response = sellerThreadService.createPresignedUpload(getCurrentSellerEmail(), threadId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    @PatchMapping("/v1/seller/attachments/{attachmentId}/complete")
    public ResponseEntity<AttachmentSummary> completeUpload(
            @PathVariable("attachmentId") Long attachmentId,
            @Valid @RequestBody(required = false) CompleteAttachmentRequest request) {
        CompleteAttachmentRequest body = request == null ? new CompleteAttachmentRequest() : request;
        AttachmentSummary response = sellerThreadService.completeUpload(getCurrentSellerEmail(), attachmentId, body);
        return ResponseEntity.ok(response);
    }

    @Override
    @PostMapping("/v1/seller/attachments/download")
    public ResponseEntity<List<AttachmentDownloadResponse>> getDownloadUrls(
            @Valid @RequestBody AttachmentDownloadRequest request) {
        return ResponseEntity.ok(sellerThreadService.getDownloadUrls(getCurrentSellerEmail(), request.getAttachmentIds()));
    }

    @Override
    @GetMapping("/v1/seller/connections/threads/{threadId}/activity-history")
    public ResponseEntity<showroomz.api.common.thread.dto.ActivityHistoryResponse> getActivityHistory(
            @PathVariable("threadId") Long threadId) {
        return ResponseEntity.ok(sellerThreadService.getActivityHistory(getCurrentSellerEmail(), threadId));
    }

    private String getCurrentSellerEmail() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (principal == null || !(principal instanceof UserPrincipal)) {
            throw new BusinessException(ErrorCode.INVALID_AUTH_INFO);
        }
        return ((UserPrincipal) principal).getUsername();
    }
}
