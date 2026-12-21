package showroomz.domain.connection.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.connection.type.ConnectionRequestAttachmentStatus;

import java.time.LocalDateTime;

/**
 * 연결 요청 첨부(61 설계서 2-6 · B3) — PDF · JPG · PNG · 1개 20MB · 요청당 3개.
 * presign 때 PENDING 으로 만들고, complete 에서 HeadObject 로 확인해 UPLOADED 가 된 것만 요청에 붙인다.
 * 받는 사람을 고르기 전에도 올릴 수 있어 처음에는 요청이 없다({@code request = null}).
 */
@Entity
@Table(name = "connection_request_attachment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConnectionRequestAttachment extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "attachment_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id")
    private ConnectionRequest request;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ConnectionRequestAttachmentStatus status;

    @Column(name = "s3_key", nullable = false, length = 512)
    private String s3Key;

    @Column(name = "original_name", nullable = false)
    private String originalName;

    @Column(name = "extension", nullable = false, length = 10)
    private String extension;

    @Column(name = "content_type", nullable = false, length = 64)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "uploaded_at")
    private LocalDateTime uploadedAt;

    public static ConnectionRequestAttachment pending(Long marketId, String s3Key, String originalName, String extension,
                                                      String contentType, long sizeBytes) {
        ConnectionRequestAttachment attachment = new ConnectionRequestAttachment();
        attachment.marketId = marketId;
        attachment.status = ConnectionRequestAttachmentStatus.PENDING;
        attachment.s3Key = s3Key;
        attachment.originalName = originalName;
        attachment.extension = extension;
        attachment.contentType = contentType;
        attachment.sizeBytes = sizeBytes;
        return attachment;
    }

    public boolean isPending() {
        return status == ConnectionRequestAttachmentStatus.PENDING;
    }

    public boolean isUploaded() {
        return status == ConnectionRequestAttachmentStatus.UPLOADED;
    }

    public boolean isAttached() {
        return request != null;
    }

    public void markUploaded(long actualSize, String actualContentType, LocalDateTime now) {
        this.status = ConnectionRequestAttachmentStatus.UPLOADED;
        this.sizeBytes = actualSize;
        if (actualContentType != null && !actualContentType.isBlank()) {
            this.contentType = actualContentType;
        }
        this.uploadedAt = now;
    }

    /** 대화방 첨부로 옮김(61 설계서 2-6 · 4-2) — 같은 S3 객체를 대화방 첨부 행이 가리킨다. 정리 배치 대상이 아니다. */
    public void markMoved() {
        this.status = ConnectionRequestAttachmentStatus.MOVED;
    }

    public void markRejected() {
        this.status = ConnectionRequestAttachmentStatus.REJECTED;
    }

    public void attachTo(ConnectionRequest request, int sortOrder) {
        this.request = request;
        this.sortOrder = sortOrder;
    }
}
