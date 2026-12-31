package showroomz.domain.terms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.terms.type.TermsContentFormat;
import showroomz.domain.terms.type.TermsVersionStatus;

import java.time.LocalDate;

/**
 * 약관 문서의 한 버전 (기획 §21-4).
 *
 * <p><b>원문 수정 메서드를 두지 않는다.</b> 등록된 버전의 본문·시행일·버전 번호는 어떤 경로로도
 * 바뀌지 않으며, 상태 전이(시행 예정 → 시행중 → 과거 버전)만 일어난다. 과거 버전은 동의 기록이
 * 참조하므로 삭제하지 않고 영구 보관한다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
        name = "TERMS_VERSION",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_terms_version_document_number", columnNames = {"TERMS_DOCUMENT_ID", "VERSION_NUMBER"})
        },
        indexes = {
                // 문서 상세의 버전 이력 · 시행 전환 배치가 함께 쓰는 인덱스다
                @Index(name = "idx_terms_version_document_effective", columnList = "TERMS_DOCUMENT_ID, EFFECTIVE_DATE"),
                @Index(name = "idx_terms_version_status_effective", columnList = "STATUS, EFFECTIVE_DATE")
        }
)
public class TermsVersion extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "TERMS_VERSION_ID")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "TERMS_DOCUMENT_ID", nullable = false, updatable = false)
    private TermsDocument document;

    /** 접두 v를 뺀 숫자·점 표기 (예: 3.1) — 표시할 때만 v를 붙인다 (기획 §21-5) */
    @Column(name = "VERSION_NUMBER", nullable = false, length = 20, updatable = false)
    private String versionNumber;

    /** 시행일 — 이 날 00:00부터 시행중으로 전환된다 (기획 §21-6) */
    @Column(name = "EFFECTIVE_DATE", nullable = false, updatable = false)
    private LocalDate effectiveDate;

    @Column(name = "CONTENT", nullable = false, columnDefinition = "LONGTEXT", updatable = false)
    private String content;

    /** 본문 형식(12-03 수정요청 D-2) — V238 이전 버전은 TEXT, 이후 어드민 등록은 HTML(허용 태그만). */
    @Enumerated(EnumType.STRING)
    @Column(name = "content_format", nullable = false, length = 10, updatable = false)
    private TermsContentFormat contentFormat;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 20)
    private TermsVersionStatus status;

    /** 등록자(운영자) ID */
    @Column(name = "REGISTERED_BY", updatable = false)
    private Long registeredBy;

    /** 이용자에게 불리한 변경 — 시행 30일 전 고지(아니면 7일 · 2026-11-10). 첫 버전 · 기존 행은 false. */
    @Column(name = "unfavorable_change", nullable = false, updatable = false)
    private boolean unfavorableChange;

    /** 고지일(KST) — 등록일. 시행일과의 간격이 고지 기간이다. 기존 행은 null. */
    @Column(name = "noticed_on", updatable = false)
    private LocalDate noticedOn;

    /** 개정 사유(68 계획 · AJ-8) — 소비자 이용약관 · 서비스 운영정책의 두 번째 버전부터 필수(100자). 나머지 문서 · 첫 버전은 null. */
    @Column(name = "revision_reason", length = 100, updatable = false)
    private String revisionReason;

    /** 등록을 취소한 운영자(68 계획 · AJ-9) — 사유는 받지 않는다 */
    @Column(name = "canceled_by")
    private Long canceledBy;

    @Column(name = "canceled_at")
    private java.time.LocalDateTime canceledAt;

    @Builder
    public TermsVersion(TermsDocument document, String versionNumber, LocalDate effectiveDate,
                        String content, TermsContentFormat contentFormat, Long registeredBy, boolean unfavorableChange,
                        LocalDate noticedOn, String revisionReason) {
        this.revisionReason = revisionReason;
        this.document = document;
        this.versionNumber = versionNumber;
        this.effectiveDate = effectiveDate;
        this.content = content;
        this.contentFormat = contentFormat == null ? TermsContentFormat.TEXT : contentFormat;
        this.registeredBy = registeredBy;
        this.unfavorableChange = unfavorableChange;
        this.noticedOn = noticedOn;
        // 등록 시점은 언제나 시행 예정이다 — 시행일 00:00에 배치가 교체한다 (기획 §21-6)
        this.status = TermsVersionStatus.SCHEDULED;
    }

    /** 시행일이 도래해 시행중으로 전환한다 (기획 §21-6) */
    public void takeEffect() {
        this.status = TermsVersionStatus.EFFECTIVE;
    }

    /** 후속 버전에 자리를 넘기고 과거 버전이 된다 — 삭제하지 않는다 (기획 §21-6) */
    public void expire() {
        this.status = TermsVersionStatus.PAST;
    }

    public boolean isEffective() {
        return this.status == TermsVersionStatus.EFFECTIVE;
    }

    public boolean isScheduled() {
        return this.status == TermsVersionStatus.SCHEDULED;
    }

    public boolean isCanceled() {
        return this.status == TermsVersionStatus.CANCELED;
    }

    /** 화면 표기 — 접두 v는 필드 밖에 두므로 값과 붙이는 자리는 여기 하나뿐이다 (기획 §21-5) */
    public String getDisplayVersion() {
        return "v" + this.versionNumber;
    }
}
