package showroomz.domain.settlement.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 인플루언서 세금계산서 제출 파일 이력(V240 · 개편정리 2026-12-09 2-1) — 재제출하면 문서 행의 파일은 새 파일로 바뀌고, 이전 파일은 이 표에 남는다.
 * 쓰기는 생성뿐이다.
 */
@Entity
@Table(name = "settlement_tax_document_file")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementTaxDocumentFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "file_id")
    private Long id;

    @Column(name = "document_id", nullable = false)
    private Long documentId;

    @Column(name = "file_key", nullable = false, length = 512)
    private String fileKey;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 64)
    private String contentType;

    @Column(name = "file_size", nullable = false)
    private long fileSize;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    @Column(name = "uploaded_by", nullable = false)
    private Long uploadedBy;

    public static SettlementTaxDocumentFile create(Long documentId, String fileKey, String fileName, String contentType,
                                                   long fileSize, LocalDateTime uploadedAt, Long uploadedBy) {
        SettlementTaxDocumentFile file = new SettlementTaxDocumentFile();
        file.documentId = documentId;
        file.fileKey = fileKey;
        file.fileName = fileName;
        file.contentType = contentType;
        file.fileSize = fileSize;
        file.uploadedAt = uploadedAt;
        file.uploadedBy = uploadedBy;
        return file;
    }
}
