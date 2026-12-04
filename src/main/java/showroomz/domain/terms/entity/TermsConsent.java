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
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.terms.type.TermsConsentContext;
import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.terms.type.TermsType;

import java.time.LocalDateTime;

/**
 * 약관 동의 기록(2026-11-26 통합 요청 C2) — 동의 시점에 <b>시행 중이던</b> 문서 id · 버전을 서버가 고정해 남긴다.
 *
 * <p>이전에는 가입 · 신청 DTO 가 불리언만 받아 어드민이 가입일로 버전을 추정했다. 행은 고치지 않는다(동의를 바꾸면 새 행).
 * 동의 시점에 시행 중인 문서가 등록돼 있지 않으면 문서 · 버전 칸은 비어 있다.
 *
 * <p>{@code memberId}: 대상 USER · INFLUENCER = {@code users.user_id}, BRAND = {@code seller.seller_id}.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "terms_consent", indexes = {
        @Index(name = "idx_terms_consent_member", columnList = "target, member_id, terms_type"),
        @Index(name = "idx_terms_consent_context", columnList = "context, context_ref_id")
})
public class TermsConsent extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "terms_consent_id")
    private Long id;

    /** 동의한 사람의 대상 집단 — 문서 대상(TermsTarget)과 같은 축. ALL 은 쓰지 않는다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "target", nullable = false, length = 32)
    private TermsTarget target;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(name = "context", nullable = false, length = 32)
    private TermsConsentContext context;

    /** 지점의 참조 — 크리에이터 신청 = creator_application_id. 그 밖에는 비어 있다. */
    @Column(name = "context_ref_id")
    private Long contextRefId;

    @Enumerated(EnumType.STRING)
    @Column(name = "terms_type", nullable = false, length = 32)
    private TermsType termsType;

    @Column(name = "terms_document_id")
    private Long termsDocumentId;

    @Column(name = "terms_version_id")
    private Long termsVersionId;

    /** 접두 v 를 뺀 버전 번호(예: 1.2) — 버전 행을 다시 읽지 않고 보이도록 함께 적는다. */
    @Column(name = "version_number", length = 20)
    private String versionNumber;

    /** 문서 이름 — 동의 시점 값. */
    @Column(name = "terms_name", length = 100)
    private String termsName;

    /** true = 동의 · false = 미동의(선택 항목) 또는 철회 */
    @Column(name = "agreed", nullable = false)
    private boolean agreed;

    @Column(name = "agreed_at", nullable = false)
    private LocalDateTime agreedAt;

    @Builder
    public TermsConsent(TermsTarget target, Long memberId, TermsConsentContext context, Long contextRefId,
                        TermsType termsType, TermsVersion version, boolean agreed, LocalDateTime agreedAt) {
        this.target = target;
        this.memberId = memberId;
        this.context = context;
        this.contextRefId = contextRefId;
        this.termsType = termsType;
        if (version != null) {
            this.termsDocumentId = version.getDocument().getId();
            this.termsVersionId = version.getId();
            this.versionNumber = version.getVersionNumber();
            this.termsName = version.getDocument().getName();
        }
        this.agreed = agreed;
        this.agreedAt = agreedAt;
    }

    /** 화면 표기 — 버전이 없으면 null. */
    public String getDisplayVersion() {
        return versionNumber == null ? null : "v" + versionNumber;
    }
}
