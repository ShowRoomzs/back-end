package showroomz.domain.terms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.terms.type.TermsDocumentKey;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;

/**
 * 약관·정책 문서 (기획 §21-2) — 문서 : 버전 = 1 : N.
 *
 * <p>문서에는 <b>수정 메서드를 두지 않는다.</b> 문서명·유형·대상은 등록 후 고정이고, 원문 개정은
 * 오직 새 버전 등록으로만 이뤄진다 — 동의 기록이 "동의한 버전"을 참조하므로 원문이 바뀌면
 * 누가 무엇에 동의했는지가 무너진다 (기획 §21 성격).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
        name = "TERMS_DOCUMENT",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_terms_document_key", columnNames = "document_key")
        },
        indexes = {
                // 목록은 유형 탭 + 문서명 검색이다 (기획 §21-3)
                @Index(name = "idx_terms_document_type", columnList = "TYPE")
        }
)
public class TermsDocument extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "TERMS_DOCUMENT_ID")
    private Long id;

    /** 고정 문서 8개의 구분값(68 계획 · AJ-41) — 8개 밖의 옛 문서는 null 이고 어드민 목록 끝에 남는다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "document_key", length = 40, updatable = false)
    private TermsDocumentKey documentKey;

    @Column(name = "NAME", nullable = false, length = 100)
    private String name;

    /** 등록 후 고정 (기획 §21-2) */
    @Enumerated(EnumType.STRING)
    @Column(name = "TYPE", nullable = false, length = 32, updatable = false)
    private TermsType type;

    /** 등록 후 고정 — 대상이 바뀌면 동의 대상 집단이 달라진다 (기획 §21-2) */
    @Enumerated(EnumType.STRING)
    @Column(name = "TARGET", nullable = false, length = 32, updatable = false)
    private TermsTarget target;

    /**
     * 후속 <b>문서</b>로 대체돼 더는 시행되지 않는 문서 — 목록의 "구버전" (기획 §21-1).
     *
     * <p>어드민에는 문서를 내리는 액션이 없다(내리기 불가 · 새 버전으로 대체만). 문서 자체의 대체는
     * 운영정책 편입 여부와 함께 미결이라(기획 §21-6 미결 3번) 지금은 데이터로만 표시하고,
     * 결정되면 그때 전이 API를 붙인다.
     */
    @Column(name = "IS_SUPERSEDED", nullable = false)
    private boolean superseded;

    /** 이 문서를 대체한 문서 ID — 대체되지 않았으면 비어 있다 */
    @Column(name = "SUPERSEDED_BY_DOCUMENT_ID")
    private Long supersededByDocumentId;

    @Column(name = "REGISTERED_BY")
    private Long registeredBy;

    /** 고정 문서 — 운영에서는 V278 이 만든다. */
    public static TermsDocument of(TermsDocumentKey key) {
        TermsDocument document = new TermsDocument(key.getDocumentName(), key.getType(), key.getTarget(), null);
        document.documentKey = key;
        return document;
    }

    @Builder
    public TermsDocument(String name, TermsType type, TermsTarget target, Long registeredBy) {
        this.name = name;
        this.type = type;
        this.target = target;
        this.registeredBy = registeredBy;
        this.superseded = false;
    }
}
