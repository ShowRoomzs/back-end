package showroomz.api.seller.connection.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.api.seller.connection.docs.SellerConnectionRequestControllerDocs;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateRequest;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateResponse;
import showroomz.api.seller.connection.dto.SentConnectionRequestDetail;
import showroomz.api.seller.connection.dto.SentConnectionRequestItem;
import showroomz.api.seller.connection.service.SellerConnectionRequestService;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.connection.type.ConnectionRequestBox;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@RestController
@RequestMapping("/v1/seller/connection-requests")
@RequiredArgsConstructor
public class SellerConnectionRequestController implements SellerConnectionRequestControllerDocs {

    private final SellerConnectionRequestService service;

    @Override
    @PostMapping
    public ResponseEntity<ConnectionRequestCreateResponse> create(@Valid @RequestBody ConnectionRequestCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(currentEmail(), request));
    }

    @Override
    @GetMapping
    public ResponseEntity<PageResponse<SentConnectionRequestItem>> list(
            @RequestParam(value = "box", defaultValue = "PENDING") ConnectionRequestBox box,
            @RequestParam(value = "keyword", required = false) String keyword,
            @ModelAttribute PagingRequest pagingRequest) {
        return ResponseEntity.ok(service.list(currentEmail(), box, keyword, pagingRequest));
    }

    @Override
    @GetMapping("/{requestId}")
    public ResponseEntity<SentConnectionRequestDetail> detail(@PathVariable("requestId") Long requestId) {
        return ResponseEntity.ok(service.detail(currentEmail(), requestId));
    }

    @Override
    @PostMapping("/{requestId}/cancel")
    public ResponseEntity<SentConnectionRequestDetail> cancel(@PathVariable("requestId") Long requestId) {
        return ResponseEntity.ok(service.cancel(currentEmail(), requestId));
    }

    @Override
    @PostMapping("/attachments/presign")
    public ResponseEntity<PresignResponse> presign(@Valid @RequestBody PresignRequest request) {
        ConnectionRequestAttachmentService.PresignResult r = service.presign(currentEmail(), request.getFileName(),
                request.getContentType(), request.getSizeBytes());
        return ResponseEntity.ok(new PresignResponse(r.attachmentId(), r.uploadUrl(), r.requiredContentType(), r.expiresInSeconds()));
    }

    @Override
    @PatchMapping("/attachments/{attachmentId}/complete")
    public ResponseEntity<ConnectionRequestAttachmentItem> complete(@PathVariable("attachmentId") Long attachmentId) {
        return ResponseEntity.ok(service.complete(currentEmail(), attachmentId));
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
