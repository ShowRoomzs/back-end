package showroomz.domain.settlement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.settlement.type.TaxDocumentDownloadKind;

import java.time.LocalDateTime;

/**
 * 주민등록번호가 든 파일을 브랜드가 받은 기록(68 계획 3-3 · 요청서 AI-32 ② · AI-35) — 받은 사람 · 시각 · IP. 2년 이상 둔다(지우는 배치 없음).
 */
@Entity
@Table(name = "tax_document_download_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TaxDocumentDownloadLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long id;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "seller_id", nullable = false)
    private Long sellerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private TaxDocumentDownloadKind kind;

    /** 정산 id(영수증) · YYYY-MM(신고 자료). */
    @Column(name = "target_ref", nullable = false, length = 40)
    private String targetRef;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "downloaded_at", nullable = false)
    private LocalDateTime downloadedAt;

    public static TaxDocumentDownloadLog of(Long marketId, Long sellerId, TaxDocumentDownloadKind kind, String targetRef,
                                            String ipAddress, LocalDateTime downloadedAt) {
        TaxDocumentDownloadLog log = new TaxDocumentDownloadLog();
        log.marketId = marketId;
        log.sellerId = sellerId;
        log.kind = kind;
        log.targetRef = targetRef;
        log.ipAddress = ipAddress == null || ipAddress.length() <= 64 ? ipAddress : ipAddress.substring(0, 64);
        log.downloadedAt = downloadedAt;
        return log;
    }
}
