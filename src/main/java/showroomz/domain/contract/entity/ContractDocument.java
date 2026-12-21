package showroomz.domain.contract.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.contract.type.ContractDocumentType;

import java.time.LocalDateTime;

/**
 * 체결 문서 2종(§25-3 #3) — 어드민이 모두싸인에서 받아 업로드한다.
 *
 * <p>체결 전 교체·삭제를 허용하고 체결 후에는 서비스에서 영구 잠근다.
 * (contract_id, document_type) 유니크 제약이 실수로 인한 중복 업로드까지 함께 막는다.
 */
@Entity
@Table(name = "contract_document")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ContractDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "contract_document_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contract_id", nullable = false)
    private Contract contract;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 32)
    private ContractDocumentType documentType;

    @Column(name = "s3_key", length = 512)
    private String s3Key;

    @Column(name = "file_url", length = 2048)
    private String fileUrl;

    @Column(name = "original_name", length = 255)
    private String originalName;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "uploaded_by")
    private Long uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    /** 생성본이 참조한 제출 시각. 업로드 시각과 구분하여 재요청 캐시를 무효화한다. */
    @Column(name = "source_review_requested_at")
    private LocalDateTime sourceReviewRequestedAt;

    /** 생성본을 만든 계약서 양식 버전(예: v1.5) — 업로드 문서 · 배포 전 생성본은 null(61 수정계획 2-1). */
    @Column(name = "template_version", length = 16)
    private String templateVersion;

    public void replace(String key, String name, long size, Long operator, LocalDateTime now,
                        LocalDateTime sourceRequestedAt) {
        s3Key = key;
        fileUrl = null;
        originalName = name;
        sizeBytes = size;
        contentType = "application/pdf";
        uploadedBy = operator;
        uploadedAt = now;
        sourceReviewRequestedAt = sourceRequestedAt;
        templateVersion = null;
    }

    /** 서버가 만든 생성본이면 양식 버전을 남긴다 — {@link #replace} 뒤에 부른다. */
    public void markTemplateVersion(String version) {
        templateVersion = version;
    }
}
