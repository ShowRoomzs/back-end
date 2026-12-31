package showroomz.domain.member.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.member.common.type.MemberType;

/**
 * 탈퇴 회원 분리 보관(AF-1 · 처리방침 4장 · 국세기본법 제85조의3) — 탈퇴 승인 때 회원 행에서 지우는 사업자 · 정산 정보를 5년 동안 따로 둔다.
 * 값은 암호문 한 덩어리(JSON)이고 <b>읽는 API 가 없다</b> — 화면에는 「분리 보관」과 보관 기한만 내린다.
 *
 * <p>이 기능이 생기기 전에 탈퇴한 브랜드는 값이 이미 지워져 {@code payloadEnc} 가 null 이다 — 지급 기록의 계좌를 5년 뒤 지우려고 행만 있다.
 */
@Entity
@Table(name = "withdrawn_member_archive")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WithdrawnMemberArchive {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "archive_id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "member_type", nullable = false, length = 16)
    private MemberType memberType;

    /** 브랜드 = market_id · 인플루언서 = creator_id */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "payload_enc", columnDefinition = "TEXT")
    private String payloadEnc;

    /** 원본 파일(사업자등록증 · 신고증 · 통장 사본) 주소 — 줄바꿈으로 잇는다. 파기 때 S3 원본까지 지운다. */
    @Column(name = "file_urls", columnDefinition = "TEXT")
    private String fileUrls;

    @Column(name = "withdrawn_at", nullable = false)
    private LocalDateTime withdrawnAt;

    @Column(name = "purge_due_date", nullable = false)
    private LocalDate purgeDueDate;

    @Column(name = "purged_at")
    private LocalDateTime purgedAt;

    public static WithdrawnMemberArchive keep(MemberType memberType, Long memberId, String payloadEnc, List<String> fileUrls,
                                              LocalDateTime withdrawnAt, LocalDate purgeDueDate) {
        WithdrawnMemberArchive archive = new WithdrawnMemberArchive();
        archive.memberType = memberType;
        archive.memberId = memberId;
        archive.payloadEnc = payloadEnc;
        archive.fileUrls = fileUrls.isEmpty() ? null : String.join("\n", fileUrls);
        archive.withdrawnAt = withdrawnAt;
        archive.purgeDueDate = purgeDueDate;
        return archive;
    }

    public List<String> fileUrlList() {
        return fileUrls == null || fileUrls.isBlank() ? List.of() : List.of(fileUrls.split("\n"));
    }

    /** 보관 중 — 값이 있고 아직 파기하지 않았다. */
    public boolean isKept() {
        return payloadEnc != null && purgedAt == null;
    }

    public void purge(LocalDateTime now) {
        this.payloadEnc = null;
        this.fileUrls = null;
        this.purgedAt = now;
    }
}
