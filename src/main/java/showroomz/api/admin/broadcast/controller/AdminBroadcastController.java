package showroomz.api.admin.broadcast.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import showroomz.api.admin.broadcast.docs.AdminBroadcastControllerDocs;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.*;
import showroomz.api.admin.broadcast.service.AdminBroadcastAttachmentService;
import showroomz.api.admin.broadcast.service.AdminBroadcastService;
import showroomz.api.admin.broadcast.service.AdminQuickReplyService;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.common.attachment.dto.AttachmentDownloadRequest;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.privacy.PrivacyAccess;
import showroomz.global.privacy.PrivacyTarget;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class AdminBroadcastController implements AdminBroadcastControllerDocs {

    private final AdminBroadcastService broadcasts;
    private final AdminBroadcastAttachmentService attachments;
    private final AdminQuickReplyService quickReplies;

    @Override
    @GetMapping("/v1/admin/broadcasts/recipients")
    public Candidates candidates() {
        return broadcasts.candidates();
    }

    @Override
    @PostMapping("/v1/admin/broadcasts")
    public ResponseEntity<Item> send(@Valid @RequestBody SendRequest request, @AuthenticationPrincipal UserPrincipal principal) {
        AdminBroadcastService.SendOutcome outcome = broadcasts.send(request, operator(principal));
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK).body(outcome.item());
    }

    @Override
    @GetMapping("/v1/admin/broadcasts")
    public PageResponse<Item> list(@ModelAttribute PagingRequest paging) {
        return broadcasts.list(paging);
    }

    @Override
    @GetMapping("/v1/admin/broadcasts/{broadcastId}")
    @PrivacyAccess(value = PrivacyTarget.BROADCAST, id = "broadcastId")
    public Detail detail(@PathVariable Long broadcastId) {
        return broadcasts.detail(broadcastId);
    }

    @Override
    @PostMapping("/v1/admin/broadcasts/attachments/presign")
    public ResponseEntity<PresignResponse> presign(@Valid @RequestBody PresignRequest request,
                                                   @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(attachments.presign(request, operator(principal)));
    }

    @Override
    @PatchMapping("/v1/admin/broadcasts/attachments/{attachmentId}/complete")
    public Attachment complete(@PathVariable Long attachmentId, @AuthenticationPrincipal UserPrincipal principal) {
        return attachments.complete(attachmentId, operator(principal));
    }

    @Override
    @PostMapping("/v1/admin/broadcasts/attachments/download")
    public List<AttachmentDownloadResponse> download(@Valid @RequestBody AttachmentDownloadRequest request,
                                                     @AuthenticationPrincipal UserPrincipal principal) {
        return attachments.download(request.getAttachmentIds(), operator(principal));
    }

    @Override
    @GetMapping("/v1/admin/quick-replies")
    public List<QuickReply> quickReplies() {
        return quickReplies.list();
    }

    @Override
    @PostMapping("/v1/admin/quick-replies")
    public ResponseEntity<QuickReply> createQuickReply(@Valid @RequestBody QuickReplyRequest request,
                                                       @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(quickReplies.create(request, operator(principal)));
    }

    @Override
    @PutMapping("/v1/admin/quick-replies/{quickReplyId}")
    public QuickReply updateQuickReply(@PathVariable Long quickReplyId, @Valid @RequestBody QuickReplyRequest request,
                                       @AuthenticationPrincipal UserPrincipal principal) {
        return quickReplies.update(quickReplyId, request, operator(principal));
    }

    @Override
    @DeleteMapping("/v1/admin/quick-replies/{quickReplyId}")
    public ResponseEntity<Void> deleteQuickReply(@PathVariable Long quickReplyId, @AuthenticationPrincipal UserPrincipal principal) {
        quickReplies.delete(quickReplyId, operator(principal));
        return ResponseEntity.noContent().build();
    }

    private static Long operator(UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        return principal.getUserId();
    }
}
