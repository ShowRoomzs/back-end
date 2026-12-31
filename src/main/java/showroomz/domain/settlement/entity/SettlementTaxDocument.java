package showroomz.domain.settlement.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.settlement.type.CashReceiptConfirmedBy;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.domain.settlement.type.TaxInvoiceRejectReason;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 증빙 문서 1행(44 어드민 설계서 1-6 · 5절) — 원천징수영수증 · 인플루언서 세금계산서 · 수수료 세금계산서 · 수정세금계산서.
 *
 * <p><b>상태 전이는 리포지토리 조건부 UPDATE 로만 바꾼다</b>({@code SettlementTaxDocumentRepository}) — 이 클래스에는 생성 외의
 * 쓰기 메서드가 없다. 금액 · 상대방은 생성 시점의 스냅샷이다. 반려 → 재제출은 같은 행이다(이전 반려 사유는 이력에 남는다).
 */
@Entity
@Table(name = "settlement_tax_document")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementTaxDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "document_id")
    private Long id;

    @Column(name = "settlement_id", nullable = false)
    private Long settlementId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 32)
    private TaxDocumentType type;

    /** 수정세금계산서의 차감 행(V182) — 그 외 null. */
    @Column(name = "clawback_id")
    private Long clawbackId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private TaxDocumentStatus status;

    @Column(name = "supply_amount", nullable = false)
    private long supplyAmount;

    @Column(name = "vat_amount", nullable = false)
    private long vatAmount;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "counterparty_name", length = 100)
    private String counterpartyName;

    @Column(name = "counterparty_reg_number", length = 20)
    private String counterpartyRegNumber;

    @Column(name = "counterparty_email", length = 255)
    private String counterpartyEmail;

    @Column(name = "approval_number", length = 26)
    private String approvalNumber;

    @Column(name = "issued_date")
    private LocalDate issuedDate;

    /** 기한 — 수수료 세금계산서 = 발행 기한 · 인플루언서 현금영수증 = 제출 기한(입금일 + 5일 · 1222 S-4). 그 밖 null. */
    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "file_key", length = 512)
    private String fileKey;

    @Column(name = "file_name", length = 255)
    private String fileName;

    /** 파일 타입(V240) — null 이면 PDF(이전 행은 PDF 만 받았다). */
    @Column(name = "file_content_type", length = 64)
    private String fileContentType;

    /** 운영자가 마지막으로 현금영수증을 요청한 시각(V275 · AI-27) — 14일이 지나면 다시 할 일이다. */
    @Column(name = "receipt_requested_at")
    private LocalDateTime receiptRequestedAt;

    @Column(name = "receipt_requested_by")
    private Long receiptRequestedBy;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "submitted_by")
    private Long submittedBy;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "verified_by")
    private Long verifiedBy;

    /** 현금영수증 확인 주체(2026-12-10) — 브랜드 확인이면 {@link #verifiedBy} = 판매자 id · 자동 확인이면 null. */
    @Enumerated(EnumType.STRING)
    @Column(name = "confirmed_by", length = 8)
    private CashReceiptConfirmedBy confirmedBy;

    /** 현금영수증 자동 확인 시각 = 제출일 + 2영업일 끝 — 반려되면 비운다. */
    @Column(name = "auto_confirm_at")
    private LocalDateTime autoConfirmAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "reject_reason", length = 32)
    private TaxInvoiceRejectReason rejectReason;

    /** 반려 사유 텍스트(V240 · 2026-12-09) — 이전 행은 {@link #rejectReason} 3종. */
    @Column(name = "reject_note", length = 500)
    private String rejectNote;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "issued_by")
    private Long issuedBy;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static SettlementTaxDocument create(Long settlementId, TaxDocumentType type, TaxDocumentStatus status,
                                               long supplyAmount, long vatAmount, String counterpartyName,
                                               String counterpartyRegNumber, String counterpartyEmail,
                                               LocalDate dueDate, LocalDateTime createdAt) {
        SettlementTaxDocument document = new SettlementTaxDocument();
        document.settlementId = settlementId;
        document.type = type;
        document.status = status;
        document.supplyAmount = supplyAmount;
        document.vatAmount = vatAmount;
        document.totalAmount = supplyAmount + vatAmount;
        document.counterpartyName = counterpartyName;
        document.counterpartyRegNumber = counterpartyRegNumber;
        document.counterpartyEmail = counterpartyEmail;
        document.dueDate = dueDate;
        document.createdAt = createdAt;
        return document;
    }

    /** 수정세금계산서 — 차감 행에 묶는다(차감 건마다 1행). */
    public SettlementTaxDocument withClawback(Long clawbackId) {
        this.clawbackId = clawbackId;
        return this;
    }

    /** 「미제출」 — 화면 공통 라벨. 상태값은 {@code PENDING_INPUT} 그대로다. */
    public static final String SUBMIT_OVERDUE_LABEL = "미제출";

    /**
     * 현금영수증 미제출(1222 S-4 ③) — 기한이 지나도록 <b>한 번도 올리지 않은</b> 건. 반려된 건은 기한이 지나도 반려 그대로다. 저장하지 않고
     * 읽을 때 판정한다.
     *
     * @param today 한국 날짜
     */
    public boolean isSubmitOverdue(LocalDate today) {
        return type == TaxDocumentType.CREATOR_CASH_RECEIPT && status == TaxDocumentStatus.PENDING_INPUT
                && dueDate != null && today.isAfter(dueDate);
    }

    /** 상태 라벨 — 미제출이면 「미제출」. */
    public String statusLabel(LocalDate today) {
        return isSubmitOverdue(today) ? SUBMIT_OVERDUE_LABEL : status.getLabel();
    }

    public boolean hasFile() {
        return fileKey != null;
    }

    /** 내려줄 파일 타입 — 타입이 없는 이전 행은 PDF. */
    public String fileContentTypeOrPdf() {
        return fileContentType == null ? "application/pdf" : fileContentType;
    }

    /** 화면에 보일 반려 사유 — 텍스트(V240) 우선, 이전 행은 3종 라벨. 반려가 아니면 null. */
    public String rejectReasonText() {
        if (rejectNote != null) {
            return rejectNote;
        }
        return rejectReason == null ? null : rejectReason.getLabel();
    }
}
