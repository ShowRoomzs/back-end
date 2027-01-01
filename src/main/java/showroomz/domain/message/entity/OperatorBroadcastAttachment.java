package showroomz.domain.message.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.message.type.AttachmentStatus;
import showroomz.domain.message.type.AttachmentType;

import java.time.LocalDateTime;

/** 전체 메시지의 첨부 — 받는 채널을 고르기 전에 올린다. 채널마다 생기는 첨부 행이 이 S3 객체 하나를 함께 가리킨다. */
@Entity
@Table(name = "operator_broadcast_attachment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperatorBroadcastAttachment {

    private static final String KEY_PREFIX = "uploads/broadcast/";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "attachment_id")
    private Long id;

    @Column(name = "broadcast_id")
    private Long broadcastId;

    @Column(name = "uploaded_by", nullable = false)
    private Long uploadedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AttachmentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "attachment_type", nullable = false, length = 20)
    private AttachmentType attachmentType;

    @Column(name = "s3_key", nullable = false, length = 512)
    private String s3Key;

    @Column(name = "original_name", nullable = false)
    private String originalName;

    @Column(name = "extension", nullable = false, length = 16)
    private String extension;

    @Column(name = "content_type", length = 128)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static OperatorBroadcastAttachment pending(Long operatorId, AttachmentType type, String objectName, String originalName,
                                                      String extension, String contentType, long sizeBytes, LocalDateTime now) {
        OperatorBroadcastAttachment attachment = new OperatorBroadcastAttachment();
        attachment.uploadedBy = operatorId;
        attachment.status = AttachmentStatus.PENDING;
        attachment.attachmentType = type;
        attachment.s3Key = KEY_PREFIX + objectName;
        attachment.originalName = originalName;
        attachment.extension = extension;
        attachment.contentType = contentType;
        attachment.sizeBytes = sizeBytes;
        attachment.createdAt = now;
        return attachment;
    }

    /** 여러 채널이 함께 쓰는 객체인가 — 한 채널을 파기할 때 S3 객체까지 지우면 다른 채널의 첨부가 사라진다. */
    public static boolean isShared(String s3Key) {
        return s3Key != null && s3Key.startsWith(KEY_PREFIX);
    }

    public void uploaded(long actualSize, String actualContentType) {
        this.status = AttachmentStatus.UPLOADED;
        this.sizeBytes = actualSize;
        this.contentType = actualContentType;
    }

    public void rejected() {
        this.status = AttachmentStatus.REJECTED;
    }

    public void attachTo(Long broadcastId, int order) {
        this.broadcastId = broadcastId;
        this.sortOrder = order;
    }
}
