package showroomz.domain.contract.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 계약서 생성본 PDF와 같은 글의 HTML(68 계획 3-13 · AG-25) — 계약 1건에 1행. PDF를 만들 때 함께 저장해 검토 승인 뒤에도 모두싸인에 보낸 글과
 * 같은 것을 보인다. 문서 목록을 읽을 때마다 긴 글이 딸려 오지 않게 {@link ContractDocument}와 표를 나눴다.
 */
@Entity
@Table(name = "contract_document_html")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ContractDocumentHtml {

    @Id
    @Column(name = "contract_id")
    private Long contractId;

    @Column(name = "html", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String html;

    /** 어느 제출본의 글인가 — 생성본 문서의 같은 이름 열과 함께 본다. */
    @Column(name = "source_review_requested_at", nullable = false)
    private LocalDateTime sourceReviewRequestedAt;

    @Column(name = "template_version", nullable = false, length = 16)
    private String templateVersion;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static ContractDocumentHtml of(Long contractId) {
        ContractDocumentHtml saved = new ContractDocumentHtml();
        saved.contractId = contractId;
        return saved;
    }

    public void replace(String html, LocalDateTime sourceReviewRequestedAt, String templateVersion, LocalDateTime now) {
        this.html = html;
        this.sourceReviewRequestedAt = sourceReviewRequestedAt;
        this.templateVersion = templateVersion;
        this.createdAt = now;
    }
}
