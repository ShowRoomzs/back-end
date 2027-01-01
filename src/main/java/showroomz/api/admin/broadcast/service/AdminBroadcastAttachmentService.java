package showroomz.api.admin.broadcast.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.Attachment;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.api.common.attachment.service.MessageAttachmentService;
import showroomz.domain.message.entity.OperatorBroadcastAttachment;
import showroomz.domain.message.repository.OperatorBroadcastAttachmentRepository;
import showroomz.domain.message.type.AttachmentStatus;
import showroomz.domain.message.type.AttachmentType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.AllowedAttachmentExtensions;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 전체 메시지의 첨부(68 계획 · AJ-52 ②) — 20개까지 · 한 개 500MB. 파일 형식은 채널 첨부와 같다. */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminBroadcastAttachmentService {

    /** 올리고 보내지 않은 첨부를 지우는 때 — 쓰던 글은 브라우저에 남아 있을 수 있어 일주일 둔다. */
    public static final int UNSENT_DAYS = 7;

    private final OperatorBroadcastAttachmentRepository attachments;
    private final MessageAttachmentService storage;
    private final AdminOperatorResolver operators;

    public PresignResponse presign(PresignRequest request, Long operatorId) {
        operators.operatorName(operatorId);
        AttachmentType type = AllowedAttachmentExtensions.resolve(request.getFileName());
        if (type == null) {
            throw new BusinessException(ErrorCode.ATTACHMENT_EXTENSION_NOT_ALLOWED);
        }
        if (request.getSizeBytes() > AllowedAttachmentExtensions.MAX_TOTAL_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.ATTACHMENT_SIZE_EXCEEDED, "파일 하나는 500MB까지 올릴 수 있어요.");
        }
        String extension = AllowedAttachmentExtensions.extensionOf(request.getFileName());
        OperatorBroadcastAttachment saved = attachments.save(OperatorBroadcastAttachment.pending(operatorId, type,
                UUID.randomUUID() + "." + extension, request.getFileName(), extension, request.getContentType(),
                request.getSizeBytes(), LocalDateTime.now()));
        return storage.presignUpload(saved.getId(), saved.getS3Key(), request.getContentType());
    }

    /** 크기 · 형식이 어긋나면 예외 없이 REJECTED 로 답한다(채널 첨부와 같다). */
    public Attachment complete(Long attachmentId, Long operatorId) {
        OperatorBroadcastAttachment attachment = owned(attachmentId, operatorId);
        if (attachment.getStatus() == AttachmentStatus.PENDING) {
            MessageAttachmentService.UploadedObject object = storage.verifyUploaded(attachment.getS3Key(), attachment.getAttachmentType());
            if (object.valid()) {
                attachment.uploaded(object.sizeBytes(), object.contentType());
            } else {
                attachment.rejected();
            }
        }
        return toDto(attachment);
    }

    /** 보낼 첨부 — 내가 올린 · 올리기를 마친 · 아직 보내지 않은 것만, 보낸 순서대로. */
    List<OperatorBroadcastAttachment> loadForSend(List<Long> ids, Long operatorId) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > AllowedAttachmentExtensions.MAX_ATTACHMENT_COUNT) {
            throw new BusinessException(ErrorCode.ATTACHMENT_COUNT_EXCEEDED);
        }
        List<OperatorBroadcastAttachment> loaded = new ArrayList<>();
        for (Long id : ids.stream().distinct().toList()) {
            OperatorBroadcastAttachment attachment = owned(id, operatorId);
            if (attachment.getBroadcastId() != null) {
                throw new BusinessException(ErrorCode.ATTACHMENT_ALREADY_ATTACHED);
            }
            if (attachment.getStatus() != AttachmentStatus.UPLOADED) {
                throw new BusinessException(ErrorCode.ATTACHMENT_NOT_UPLOADED);
            }
            loaded.add(attachment);
        }
        return loaded;
    }

    /** 보낸 메시지의 첨부는 운영자 누구나, 보내기 전에는 올린 운영자만 내려받는다. */
    @Transactional(readOnly = true)
    public List<AttachmentDownloadResponse> download(List<Long> ids, Long operatorId) {
        List<OperatorBroadcastAttachment> targets = ids.stream().distinct().map(id -> attachments.findById(id)
                .filter(a -> a.getBroadcastId() != null || a.getUploadedBy().equals(operatorId))
                .filter(a -> a.getStatus() == AttachmentStatus.UPLOADED)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED))).toList();
        return targets.stream().map(a -> storage.downloadUrl(a.getId(), a.getS3Key(), a.getOriginalName(), a.getSizeBytes())).toList();
    }

    /** 정리 배치 — S3 삭제가 실패한 행은 남겨 다음 회차가 다시 본다. */
    public int purgeUnsent(LocalDateTime now, int limit) {
        int deleted = 0;
        for (OperatorBroadcastAttachment attachment : attachments.findByBroadcastIdIsNullAndCreatedAtBeforeOrderByIdAsc(
                now.minusDays(UNSENT_DAYS), PageRequest.of(0, limit))) {
            if (storage.deleteObject(attachment.getS3Key())) {
                attachments.delete(attachment);
                deleted++;
            }
        }
        return deleted;
    }

    static Attachment toDto(OperatorBroadcastAttachment a) {
        return new Attachment(a.getId(), a.getStatus(), a.getAttachmentType(), a.getOriginalName(), a.getExtension(), a.getSizeBytes());
    }

    private OperatorBroadcastAttachment owned(Long id, Long operatorId) {
        return attachments.findById(id).filter(a -> a.getUploadedBy().equals(operatorId))
                .orElseThrow(() -> new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED));
    }
}
