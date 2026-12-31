package showroomz.domain.proposal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 공구 전용 링크 제안을 수락하며 남긴 연락처(69 계획 3-9). 이름 · 번호 · 아이디는 암호문이고, 같은 번호는 해시로만 찾는다.
 * {@link #RETENTION_MONTHS}개월이 지나면 행째 지운다 — 수락 수만 {@code proposal.purged_contact_count} 로 남긴다.
 */
@Entity
@Table(name = "proposal_contact",
        uniqueConstraints = @UniqueConstraint(name = "uk_proposal_contact_phone", columnNames = {"proposal_id", "phone_hash"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalContact {

    public static final int RETENTION_MONTHS = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "contact_id")
    private Long id;

    @Column(name = "proposal_id", nullable = false)
    private Long proposalId;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    /** 수락한 때 링크의 사본. */
    @Column(name = "snapshot_id", nullable = false)
    private Long snapshotId;

    @Column(name = "name_enc", nullable = false, length = 512)
    private String nameEnc;

    @Column(name = "phone_enc", nullable = false, length = 255)
    private String phoneEnc;

    @Column(name = "instagram_id_enc", nullable = false, length = 255)
    private String instagramIdEnc;

    @Column(name = "phone_hash", nullable = false, length = 64)
    private String phoneHash;

    @Column(name = "privacy_agreed_at", nullable = false)
    private LocalDateTime privacyAgreedAt;

    @Column(name = "third_party_agreed_at", nullable = false)
    private LocalDateTime thirdPartyAgreedAt;

    @Column(name = "consent_version", nullable = false, length = 20)
    private String consentVersion;

    @Column(name = "accepted_at", nullable = false)
    private LocalDateTime acceptedAt;

    @Column(name = "purge_at", nullable = false)
    private LocalDateTime purgeAt;

    public static ProposalContact of(ProposalInviteLink link, String phoneHash) {
        ProposalContact c = new ProposalContact();
        c.proposalId = link.getProposalId();
        c.marketId = link.getMarketId();
        c.phoneHash = phoneHash;
        return c;
    }

    /** 같은 번호로 다시 남기면 새 내용으로 바꾸고 동의 · 보관 기한도 다시 센다. */
    public void write(Long snapshotId, String nameEnc, String phoneEnc, String instagramIdEnc, String consentVersion,
                      LocalDateTime now) {
        this.snapshotId = snapshotId;
        this.nameEnc = nameEnc;
        this.phoneEnc = phoneEnc;
        this.instagramIdEnc = instagramIdEnc;
        this.privacyAgreedAt = now;
        this.thirdPartyAgreedAt = now;
        this.consentVersion = consentVersion;
        this.acceptedAt = now;
        this.purgeAt = now.plusMonths(RETENTION_MONTHS);
    }
}
