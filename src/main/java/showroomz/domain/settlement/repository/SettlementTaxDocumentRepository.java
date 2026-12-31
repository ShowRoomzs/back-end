package showroomz.domain.settlement.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 증빙 문서 행(44 어드민 설계서 1-6 · 5절). 상태 전이는 <b>전부 조건부 UPDATE</b>다 — 0행이면 다른 요청이 먼저 바꿨다
 * (409 SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED).
 */
public interface SettlementTaxDocumentRepository extends JpaRepository<SettlementTaxDocument, Long> {

    List<SettlementTaxDocument> findBySettlementIdOrderByIdAsc(Long settlementId);

    List<SettlementTaxDocument> findBySettlementIdIn(Collection<Long> settlementIds);

    List<SettlementTaxDocument> findBySettlementIdInAndType(Collection<Long> settlementIds, TaxDocumentType type);

    /** 정산의 유형별 1행 — 수정세금계산서(차감 건마다 1행) 밖의 유형. */
    Optional<SettlementTaxDocument> findBySettlementIdAndTypeAndClawbackIdIsNull(Long settlementId,
                                                                               TaxDocumentType type);

    /** 같은 승인번호가 다른 정산에서 이미 확인됐는가 — 중복 제출(5-2 · 400 SETTLEMENT_TAX_INVOICE_NUMBER_INVALID). */
    @Query("SELECT COUNT(d) > 0 FROM SettlementTaxDocument d WHERE d.approvalNumber = :approvalNumber "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.VERIFIED AND d.settlementId <> :settlementId")
    boolean existsVerifiedApprovalNumberElsewhere(@Param("approvalNumber") String approvalNumber,
                                                  @Param("settlementId") Long settlementId);

    // ------------------------------------------------------------------ 전이(5-2 · 7-6 · 7-7 · 5-3)

    /**
     * 인플루언서 파일 제출(5-2 · 개편정리 2026-12-09 2-1) — 첫 제출 · 반려 뒤 재제출은 같은 행이고 파일은 새 파일로 바뀐다(이전 파일은
     * {@code settlement_tax_document_file} 이력). 승인번호는 받지 않는다 — 운영자가 승인할 때 선택으로 남긴다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED, "
            + "d.fileKey = :fileKey, d.fileName = :fileName, d.fileContentType = :contentType, "
            + "d.submittedAt = :submittedAt, d.submittedBy = :submittedBy, d.rejectReason = NULL, d.rejectNote = NULL, "
            + "d.rejectedAt = NULL "
            + "WHERE d.id = :documentId AND d.status IN (showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT, "
            + "    showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED)")
    int submit(@Param("documentId") Long documentId, @Param("fileKey") String fileKey,
               @Param("fileName") String fileName, @Param("contentType") String contentType,
               @Param("submittedAt") LocalDateTime submittedAt, @Param("submittedBy") Long submittedBy);

    /** M4 승인(7-6) — 승인번호는 운영자가 파일에서 읽었으면 남긴다(선택 · null 이면 비운다). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.VERIFIED, "
            + "d.verifiedAt = :verifiedAt, d.verifiedBy = :verifiedBy, d.approvalNumber = :approvalNumber "
            + "WHERE d.id = :documentId AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED")
    int verify(@Param("documentId") Long documentId, @Param("verifiedAt") LocalDateTime verifiedAt,
               @Param("verifiedBy") Long verifiedBy, @Param("approvalNumber") String approvalNumber);

    /** M4 반려(7-6) — 사유 텍스트(V240). 확인자 · 시각은 반려도 남긴다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED, "
            + "d.rejectNote = :note, d.rejectReason = NULL, d.rejectedAt = :rejectedAt, d.verifiedBy = :operatorId "
            + "WHERE d.id = :documentId AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED")
    int reject(@Param("documentId") Long documentId, @Param("note") String note,
               @Param("rejectedAt") LocalDateTime rejectedAt, @Param("operatorId") Long operatorId);

    // ------------------------------------------------------------------ 현금영수증(2026-12-10 2-2)

    /** 제출 기한 채우기(1222 S-4) — 옛 규칙(확정 때 생성)으로 만들어져 기한이 없는 입력 대기 문서만. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.dueDate = :dueDate "
            + "WHERE d.id = :documentId AND d.dueDate IS NULL "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT")
    int fillCashReceiptDueDate(@Param("documentId") Long documentId, @Param("dueDate") LocalDate dueDate);

    /** 운영자가 현금영수증을 요청했다(68 계획 · AI-27 ①) — 아직 올리지 않은 건만. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.receiptRequestedAt = :now, d.receiptRequestedBy = :operatorId "
            + "WHERE d.id = :documentId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT")
    int markReceiptRequested(@Param("documentId") Long documentId, @Param("operatorId") Long operatorId,
                             @Param("now") LocalDateTime now);

    /** 현금영수증 미제출 건수(어드민 탭 숫자) — {@link SettlementTaxDocument#isSubmitOverdue}와 같은 조건. */
    @Query("SELECT COUNT(d) FROM SettlementTaxDocument d "
            + "WHERE d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT AND d.dueDate < :today")
    long countCashReceiptsOverdue(@Param("today") LocalDate today);

    /** 인플루언서 현금영수증 제출 — 세금계산서 제출과 같고 자동 확인 시각(제출일 + 2영업일 끝)을 함께 적는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED, "
            + "d.fileKey = :fileKey, d.fileName = :fileName, d.fileContentType = :contentType, "
            + "d.submittedAt = :submittedAt, d.submittedBy = :submittedBy, d.rejectReason = NULL, d.rejectNote = NULL, "
            + "d.rejectedAt = NULL, d.autoConfirmAt = :autoConfirmAt, d.confirmedBy = NULL "
            + "WHERE d.id = :documentId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status IN (showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT, "
            + "    showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED)")
    int submitCashReceipt(@Param("documentId") Long documentId, @Param("fileKey") String fileKey,
                          @Param("fileName") String fileName, @Param("contentType") String contentType,
                          @Param("submittedAt") LocalDateTime submittedAt, @Param("submittedBy") Long submittedBy,
                          @Param("autoConfirmAt") LocalDateTime autoConfirmAt);

    /** 현금영수증 확인 — 브랜드({@code verifiedBy} = 판매자 id) 또는 자동({@code verifiedBy} = null). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.VERIFIED, "
            + "d.verifiedAt = :verifiedAt, d.verifiedBy = :verifiedBy, d.confirmedBy = :confirmedBy "
            + "WHERE d.id = :documentId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED")
    int confirmCashReceipt(@Param("documentId") Long documentId, @Param("verifiedAt") LocalDateTime verifiedAt,
                           @Param("verifiedBy") Long verifiedBy,
                           @Param("confirmedBy") showroomz.domain.settlement.type.CashReceiptConfirmedBy confirmedBy);

    /** 현금영수증 브랜드 반려 — 사유 텍스트 · 자동 확인을 멈춘다. 재제출하면 다시 2영업일이 시작된다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED, "
            + "d.rejectNote = :note, d.rejectReason = NULL, d.rejectedAt = :rejectedAt, d.verifiedBy = :sellerId, "
            + "d.autoConfirmAt = NULL "
            + "WHERE d.id = :documentId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED")
    int rejectCashReceipt(@Param("documentId") Long documentId, @Param("note") String note,
                          @Param("rejectedAt") LocalDateTime rejectedAt, @Param("sellerId") Long sellerId);

    /** 자동 확인 대상 — 제출 + 2영업일이 지난 확인 대기 현금영수증. */
    @Query("SELECT d.id FROM SettlementTaxDocument d "
            + "WHERE d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED "
            + "AND d.autoConfirmAt IS NOT NULL AND d.autoConfirmAt < :now ORDER BY d.autoConfirmAt ASC, d.id ASC")
    List<Long> findCashReceiptIdsToAutoConfirm(@Param("now") LocalDateTime now, Pageable pageable);

    /** 파트너 홈 달력 「현금영수증 확인」(1226 AK-28) — [정산 id, 공구명, 쇼룸명, 자동 확인 시각]. 확인 대기만. */
    @Query("SELECT s.id, c.title, cr.showroomName, d.autoConfirmAt FROM SettlementTaxDocument d "
            + "JOIN Settlement s ON s.id = d.settlementId LEFT JOIN s.groupBuy gb LEFT JOIN gb.contract c LEFT JOIN s.creator cr "
            + "WHERE s.market.id = :marketId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED "
            + "AND d.autoConfirmAt >= :from AND d.autoConfirmAt < :to ORDER BY d.autoConfirmAt ASC, d.id ASC")
    List<Object[]> findCashReceiptConfirmDueForMarket(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                                      @Param("to") LocalDateTime to);

    /** 파트너센터 할 일 — 브랜드가 확인할 현금영수증(확인 대기) 건수. */
    @Query("SELECT COUNT(d) FROM SettlementTaxDocument d, Settlement s WHERE s.id = d.settlementId "
            + "AND s.market.id = :marketId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.SUBMITTED")
    long countCashReceiptsToConfirm(@Param("marketId") Long marketId);

    /** M5 수수료 세금계산서 발행본 등록(7-7) — 정상 등록 뒤에는 다시 호출되지 않는다(정정은 수정세금계산서 새 행). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.ISSUED, "
            + "d.approvalNumber = :approvalNumber, d.issuedDate = :issuedDate, d.fileKey = :fileKey, "
            + "d.fileName = :fileName, d.issuedBy = :issuedBy "
            + "WHERE d.id = :documentId AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_ISSUE")
    int issue(@Param("documentId") Long documentId, @Param("approvalNumber") String approvalNumber,
              @Param("issuedDate") LocalDate issuedDate, @Param("fileKey") String fileKey,
              @Param("fileName") String fileName, @Param("issuedBy") Long issuedBy);

    /** 원천징수영수증 생성 완료(5-3). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE SettlementTaxDocument d SET d.status = showroomz.domain.settlement.type.TaxDocumentStatus.GENERATED, "
            + "d.fileKey = :fileKey, d.fileName = :fileName, d.generatedAt = :generatedAt "
            + "WHERE d.id = :documentId AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_ISSUE")
    int markGenerated(@Param("documentId") Long documentId, @Param("fileKey") String fileKey,
                      @Param("fileName") String fileName, @Param("generatedAt") LocalDateTime generatedAt);

    // ------------------------------------------------------------------ 조회(07a 증빙 탭 · 배지 · 재시도)

    /** 재생성 대상(3-5) — 생성 대기 원천징수영수증. */
    @Query("SELECT d.id FROM SettlementTaxDocument d WHERE d.type = :type AND d.status = :status ORDER BY d.id ASC")
    List<Long> findIdsByTypeAndStatus(@Param("type") TaxDocumentType type, @Param("status") TaxDocumentStatus status,
                                      Pageable pageable);

    /** 07a 증빙 탭 — 처리 끝(확인 · 발행 · 생성 완료)을 뺀 문서. */
    @Query("SELECT d FROM SettlementTaxDocument d WHERE d.status NOT IN :done ORDER BY d.id ASC")
    List<SettlementTaxDocument> findOpen(@Param("done") Collection<TaxDocumentStatus> done);

    /** [유형, 상태, 건수] — 07a 툴바 · GNB 배지. */
    @Query("SELECT d.type, d.status, COUNT(d) FROM SettlementTaxDocument d GROUP BY d.type, d.status")
    List<Object[]> countByTypeAndStatus();

    /** 스튜디오 GNB 가산 — 인플루언서 세금계산서 · 현금영수증 입력 대기 · 반려. */
    @Query("SELECT COUNT(d) FROM SettlementTaxDocument d, Settlement s WHERE s.id = d.settlementId "
            + "AND s.creator.id = :creatorId "
            + "AND d.type IN (showroomz.domain.settlement.type.TaxDocumentType.CREATOR_TAX_INVOICE, "
            + "    showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT) "
            + "AND d.status IN (showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT, "
            + "    showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED)")
    long countCreatorInvoicesToInput(@Param("creatorId") Long creatorId);

    /** 수수료 세금계산서 발행 대기(차감 수정분 제외) — 어드민 브랜드 상세 「진행 중」 칩(52 설계서 2-5). */
    @Query("SELECT COUNT(d) FROM SettlementTaxDocument d, Settlement s WHERE d.settlementId = s.id "
            + "AND s.market.id = :marketId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.BRAND_TAX_INVOICE "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_ISSUE")
    long countBrandInvoicesPendingIssue(@Param("marketId") Long marketId);

    /**
     * 스튜디오 홈 할 일 「세금계산서 발행」(1017 설계서 5-1) — {@link #countCreatorInvoicesToInput}의 행.
     * [문서, 정산, 공구명(계약 제목)] · 자동 확정이 이른 정산부터.
     */
    @Query("SELECT d, s, c.title FROM SettlementTaxDocument d, Settlement s JOIN s.contract c WHERE s.id = d.settlementId "
            + "AND s.creator.id = :creatorId "
            + "AND d.type IN (showroomz.domain.settlement.type.TaxDocumentType.CREATOR_TAX_INVOICE, "
            + "    showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT) "
            + "AND d.status IN (showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT, "
            + "    showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED) "
            + "ORDER BY s.confirmedAt ASC, d.id ASC")
    List<Object[]> findCreatorInvoicesToInput(@Param("creatorId") Long creatorId);

    /**
     * 부가세 신고 자료의 받은 세금계산서(68 계획 3-4 · AI-38) — 작성일자가 기간인 SHOWROOMZ 세금계산서 · 수정세금계산서 · 인플루언서 세금계산서.
     * 발행 완료 · 확인 완료만. 현금영수증은 넣지 않는다. [문서, 정산번호].
     */
    @Query("SELECT d, s.settlementNumber FROM SettlementTaxDocument d, Settlement s WHERE d.settlementId = s.id "
            + "AND s.market.id = :marketId AND d.issuedDate >= :from AND d.issuedDate <= :to "
            + "AND ((d.type IN (showroomz.domain.settlement.type.TaxDocumentType.BRAND_TAX_INVOICE, "
            + "showroomz.domain.settlement.type.TaxDocumentType.BRAND_TAX_INVOICE_CREDIT) "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.ISSUED) "
            + "OR (d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_TAX_INVOICE "
            + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.VERIFIED)) "
            + "ORDER BY d.issuedDate ASC, d.id ASC")
    List<Object[]> findReceivedInvoicesForVat(@Param("marketId") Long marketId, @Param("from") java.time.LocalDate from,
                                              @Param("to") java.time.LocalDate to);

    /**
     * 인플루언서가 아직 내지 않은 현금영수증(AF-58) — 입력 대기 · 반려 · [제출 기한, 정산 id] 기한이 이른 순. 탈퇴 심사에 건수와 가장 이른 기한을
     * 보여 준다(승인은 막지 않는다).
     */
    @Query("SELECT d.dueDate, d.settlementId FROM SettlementTaxDocument d, Settlement s WHERE d.settlementId = s.id "
            + "AND s.creator.id = :creatorId "
            + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT "
            + "AND d.status IN (showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT, "
            + "showroomz.domain.settlement.type.TaxDocumentStatus.REJECTED) "
            + "ORDER BY d.dueDate ASC, d.id ASC")
    List<Object[]> findUnsubmittedCashReceipts(@Param("creatorId") Long creatorId);
}
