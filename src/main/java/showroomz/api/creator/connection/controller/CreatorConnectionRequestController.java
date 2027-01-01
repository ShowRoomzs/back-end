package showroomz.api.creator.connection.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.creator.connection.docs.CreatorConnectionRequestControllerDocs;
import showroomz.api.creator.connection.dto.ConnectionRequestAcceptRequest;
import showroomz.api.creator.connection.dto.ConnectionRequestAcceptResponse;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestDetail;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestItem;
import showroomz.api.creator.connection.service.CreatorConnectionRequestService;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.connection.type.ConnectionRequestBox;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@RestController
@RequestMapping("/v1/creator/connection-requests")
@RequiredArgsConstructor
public class CreatorConnectionRequestController implements CreatorConnectionRequestControllerDocs {

    private final CreatorConnectionRequestService service;

    @Override
    @GetMapping
    public ResponseEntity<PageResponse<ReceivedConnectionRequestItem>> list(
            @RequestParam(value = "box", defaultValue = "PENDING") ConnectionRequestBox box,
            @RequestParam(value = "keyword", required = false) String keyword,
            @ModelAttribute PagingRequest pagingRequest) {
        return ResponseEntity.ok(service.list(currentEmail(), box, keyword, pagingRequest));
    }

    @Override
    @GetMapping("/{requestId}")
    public ResponseEntity<ReceivedConnectionRequestDetail> detail(@PathVariable("requestId") Long requestId) {
        return ResponseEntity.ok(service.detail(currentEmail(), requestId));
    }

    @Override
    @PostMapping("/{requestId}/accept")
    public ResponseEntity<ConnectionRequestAcceptResponse> accept(@PathVariable("requestId") Long requestId,
                                                                  @RequestBody(required = false) ConnectionRequestAcceptRequest request) {
        boolean withProposal = request != null && request.withProposal();
        return ResponseEntity.ok(service.accept(currentEmail(), requestId, withProposal, withProposal ? request.snapshotId() : null));
    }

    @Override
    @PostMapping("/{requestId}/reject")
    public ResponseEntity<Void> reject(@PathVariable("requestId") Long requestId) {
        service.reject(currentEmail(), requestId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/attachments/{attachmentId}/download")
    public ResponseEntity<AttachmentDownloadResponse> download(@PathVariable("attachmentId") Long attachmentId) {
        ConnectionRequestAttachmentService.DownloadResult r = service.download(currentEmail(), attachmentId);
        return ResponseEntity.ok(new AttachmentDownloadResponse(r.attachmentId(), r.downloadUrl(), r.originalName(),
                r.sizeBytes(), r.expiresInSeconds()));
    }

    private String currentEmail() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (!(principal instanceof UserPrincipal userPrincipal)) {
            throw new BusinessException(ErrorCode.INVALID_AUTH_INFO);
        }
        return userPrincipal.getUsername();
    }
}
