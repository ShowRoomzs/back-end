package showroomz.domain.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.entity.SettlementTaxDocumentFile;
import showroomz.domain.settlement.port.SettlementTaxDocumentStorage;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentFileRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.CashReceiptConfirmedBy;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementActorType;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.regex.Pattern;

/**
 * 증빙 — MVP 수동(44 어드민 설계서 5절). 확정이 세금계산서 행을 만들고(5-1), 사업자 인플루언서가 브랜드 앞 세금계산서 파일을 올리고
 * (5-2 · 2026-12-09 승인번호 입력 폐기), 운영자가 승인 / 반려하고(M4 · 7-6) 브랜드 발행본을 등록한다(M5 · 7-7). 인플루언서 몫 지급 완료는 원천징수영수증 행을 만든다(5-3).
 *
 * <p>외부 발행 서비스가 붙으면 상태 전이만 자동화되고 행 구조는 같다. 모든 전이는 조건부 UPDATE + 이력이다.
 */
@Service
@RequiredArgsConstructor
public class SettlementTaxDocumentService implements SettlementTaxDocumentHook {

    /** 국세청 승인번호 — 숫자 24자리 + 하이픈 2. */
    /**
     * 국세청 승인번호(AI-36 · 결정 7-42) — 24자리 · 앞 8자리는 작성일자 숫자, 뒤 16자리는 숫자나 영어 소문자. 하이픈은 있어도 없어도 받고,
     * 대문자는 소문자로 바꿔 {@code XXXXXXXX-XXXXXXXX-XXXXXXXX} 로 저장한다.
     */
    private static final Pattern APPROVAL_NUMBER = Pattern.compile("^\\d{8}[0-9a-z]{16}$");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM.dd");

    private final SettlementTaxDocumentRepository documentRepository;
    private final SettlementTaxDocumentFileRepository fileRepository;
    private final SettlementRepository settlementRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final SettlementHistoryRecorder historyRecorder;
    private final SettlementTaxDocumentStorage storage;
    private final WithholdingReceiptGenerator receiptGenerator;
    private final SettlementNotifier notifier;
    private final SettlementProperties properties;
    private final BusinessCalendar calendar;
    private final PayoutBlockPolicy blockPolicy;
    private final showroomz.domain.order.service.BusinessDayCalculator businessDayCalculator;

    /** 올린 파일 — 타입은 파일 머리로 판정한 값(PDF · JPEG · PNG). */
    public record Attachment(String fileName, byte[] bytes, String contentType) {
        public Attachment(String fileName, byte[] bytes) {
            this(fileName, bytes, SettlementTaxDocumentStorage.PDF);
        }
    }

    /** 반려 사유 텍스트 상한(V240 reject_note). */
    public static final int REJECT_NOTE_MAX_LENGTH = 500;

    // ------------------------------------------------------------------ 훅(확정 · 지급 완료)

    /**
     * 확정(3-2 #3) — 수수료 세금계산서 발행 대기(플랫폼 수수료 + 결제 수수료 · 부가세 포함 금액에서 공급가를 나눈다 · AI-6 · 기한 = 확정일이 속한 달의 다음 달 N일) ·
     * 사업자면 인플루언서 세금계산서 입력 대기(공급가 = 차감 후 리워드 · 부가세 · 「발행할 내용」). 0원이면 행을 만들지 않는다.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onConfirmed(Settlement confirmed, LocalDateTime confirmedAt) {
        Long settlementId = confirmed.getId();
        // 확정은 수취자 행 UPDATE 로 영속성 컨텍스트를 비운 뒤 부른다 — 마켓 · 판매자 · 인플루언서를 다시 읽는다.
        Settlement settlement = settlementRepository.findDetailById(settlementId).orElse(confirmed);
        StringBuilder detail = new StringBuilder();
        // SHOWROOMZ 가 브랜드에게 받는 돈은 수수료뿐이다 — 리워드의 세금계산서는 인플루언서가 브랜드에 끊는다(AI-6).
        long feeTotal = settlement.getPlatformFeeAmount() + settlement.getPgFeeAmount();
        if (feeTotal > 0
                && documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlementId,
                TaxDocumentType.BRAND_TAX_INVOICE).isEmpty()) {
            Seller seller = settlement.getMarket().getSeller();
            LocalDate dueDate = brandInvoiceDueDate(KstDates.toKstDate(confirmedAt));
            long feeSupply = SettlementCalculator.supplyOfVatInclusive(feeTotal);
            documentRepository.save(SettlementTaxDocument.create(settlementId, TaxDocumentType.BRAND_TAX_INVOICE,
                    TaxDocumentStatus.PENDING_ISSUE, feeSupply, feeTotal - feeSupply,
                    seller == null || seller.getCompanyName() == null ? settlement.getMarket().getMarketName()
                            : seller.getCompanyName(),
                    seller == null ? null : seller.getBusinessRegistrationNumber(),
                    seller == null ? null : seller.getTaxEmail(), dueDate, confirmedAt));
            detail.append("수수료 세금계산서 발행 대기 · 기한 ").append(DAY.format(dueDate));
        }
        if (settlement.requiresTaxInvoice() && settlement.getRewardAfterClawback() > 0
                && documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlementId,
                TaxDocumentType.CREATOR_TAX_INVOICE).isEmpty()) {
            Creator creator = settlement.getCreator();
            // 부가세 포함 정산은 공급가 = 리워드(차감 후) − 부가세(리워드 안의 부가세분).
            long creatorSupply = settlement.isRewardVatInclusive()
                    ? settlement.getRewardAfterClawback() - settlement.getCreatorVatAmount()
                    : settlement.getRewardAfterClawback();
            documentRepository.save(SettlementTaxDocument.create(settlementId, TaxDocumentType.CREATOR_TAX_INVOICE,
                    TaxDocumentStatus.PENDING_INPUT, creatorSupply,
                    settlement.getCreatorVatAmount(), creator.getRealName() == null ? creator.getShowroomName()
                            : creator.getRealName(), creator.getBusinessRegistrationNumber(),
                    creator.getBusinessEmail(), null, confirmedAt));
            detail.append(detail.isEmpty() ? "" : " · ").append("인플루언서 세금계산서 입력 대기");
        }
        // 간이과세자(발급 불가) 현금영수증은 확정이 아니라 인플루언서 몫 지급 완료가 요청한다(1220 S-2) — onCreatorPaid.
        if (!detail.isEmpty()) {
            historyRecorder.recordBySystem(settlementId, SettlementEventType.TAX_INVOICE_REQUESTED, detail.toString(),
                    confirmedAt);
        }
    }

    /**
     * 수정세금계산서(68 계획 · AI-25) — 정산 뒤 환불한 주문(차감 번호)마다 「발행 전」 한 장. 금액 = 돌려준 수수료의 음수, 공급가액 = 수수료
     * ÷ 1.1(원 미만 버림), 발행 기한 = 환불한 다음 달 N일. 탈퇴한 브랜드도 만든다 — 판매자 행은 파기돼 있어(상호 없음 · 사업자등록번호 해시)
     * 공급받는자는 당초 세금계산서의 스냅샷을 쓴다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createCreditInvoice(Long originSettlementId, Long clawbackId, long returnedFee, LocalDateTime refundedAt) {
        if (returnedFee <= 0) {
            return;
        }
        SettlementTaxDocument original = documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(originSettlementId,
                TaxDocumentType.BRAND_TAX_INVOICE).stream().findFirst().orElse(null);
        Settlement origin = settlementRepository.findDetailById(originSettlementId).orElseThrow();
        Seller seller = origin.getMarket().getSeller();
        boolean fromSeller = original == null && seller != null && seller.getCompanyName() != null;
        LocalDate dueDate = brandInvoiceDueDate(KstDates.toKstDate(refundedAt));
        long supply = SettlementCalculator.supplyOfVatInclusive(returnedFee);
        documentRepository.save(SettlementTaxDocument.create(originSettlementId, TaxDocumentType.BRAND_TAX_INVOICE_CREDIT,
                TaxDocumentStatus.PENDING_ISSUE, -supply, -(returnedFee - supply),
                original != null ? original.getCounterpartyName()
                        : fromSeller ? seller.getCompanyName() : origin.getMarket().getMarketName(),
                original != null ? original.getCounterpartyRegNumber() : fromSeller ? seller.getBusinessRegistrationNumber() : null,
                original != null ? original.getCounterpartyEmail() : fromSeller ? seller.getTaxEmail() : null,
                dueDate, refundedAt).withClawback(clawbackId));
        historyRecorder.recordBySystem(originSettlementId, SettlementEventType.TAX_INVOICE_REQUESTED,
                "수정세금계산서 발행 대기 · −%,d원 · 기한 %s".formatted(returnedFee, DAY.format(dueDate)), refundedAt);
    }

    /**
     * 인플루언서 몫 지급 완료(5-3) — 비사업자면 원천징수영수증 생성 대기 행 + 커밋 뒤 생성(비동기 · 실패해도 지급은 끝났다). 간이과세자(세금계산서
     * 발급 불가)면 브랜드 사업자번호 앞 지출증빙용 현금영수증 입력 대기 행을 만든다(1220 S-2 — 현금영수증은 돈을 받은 때 발급하는 문서다).
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCreatorPaid(Long settlementId, LocalDateTime paidAt, LocalDateTime now) {
        Settlement settlement = settlementRepository.findById(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        if (settlement.requiresCashReceipt()) {
            requestCashReceipt(settlement, paidAt, now);
            return;
        }
        if (settlement.isBusinessCreator() || documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(
                settlementId, TaxDocumentType.WITHHOLDING_RECEIPT).isPresent()) {
            return;
        }
        SettlementTaxDocument receipt = documentRepository.save(SettlementTaxDocument.create(settlementId,
                TaxDocumentType.WITHHOLDING_RECEIPT, TaxDocumentStatus.PENDING_ISSUE,
                settlement.getRewardAfterClawback(), 0, null, null, null, null, now));
        Long documentId = receipt.getId();
        AfterCommit.run(() -> receiptGenerator.generateAsync(documentId));
    }

    /**
     * 부가세 구분 없이 리워드 전액 한 값 · 제출 기한 = 입금일 + 5일(1222 S-4). 규칙이 바뀌기 전에 확정된 정산은 행이 이미 있다 — 아직 올리지
     * 않았으면 기한만 채워 요청하고, 이미 올렸거나 확인 · 반려된 건이면 요청하지 않는다.
     */
    private void requestCashReceipt(Settlement settlement, LocalDateTime paidAt, LocalDateTime now) {
        if (settlement.getRewardAfterClawback() <= 0) {
            return;
        }
        Long settlementId = settlement.getId();
        LocalDate dueDate = cashReceiptSubmitDueDate(paidAt);
        SettlementTaxDocument existing = documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlementId,
                TaxDocumentType.CREATOR_CASH_RECEIPT).orElse(null);
        Long documentId;
        if (existing == null) {
            Creator creator = settlement.getCreator();
            documentId = documentRepository.save(SettlementTaxDocument.create(settlementId,
                    TaxDocumentType.CREATOR_CASH_RECEIPT, TaxDocumentStatus.PENDING_INPUT,
                    settlement.getRewardAfterClawback(), 0,
                    creator.getRealName() == null ? creator.getShowroomName() : creator.getRealName(),
                    creator.getBusinessRegistrationNumber(), creator.getBusinessEmail(), dueDate, now)).getId();
        } else if (documentRepository.fillCashReceiptDueDate(existing.getId(), dueDate) == 1) {
            documentId = existing.getId();
        } else {
            return;
        }
        historyRecorder.recordBySystem(settlementId, SettlementEventType.TAX_INVOICE_REQUESTED,
                "인플루언서 현금영수증 입력 대기 · 기한 " + DAY.format(dueDate), now);
        notifier.cashReceiptRequested(settlementId, documentId, dueDate);
    }

    /** 현금영수증 제출 기한 — 입금일(한국 날짜) 다음 날부터 달력 N일째. 주말 · 공휴일도 센다. */
    public LocalDate cashReceiptSubmitDueDate(LocalDateTime paidAt) {
        return KstDates.toKstDate(paidAt).plusDays(properties.getCashReceiptSubmitDays());
    }

    // ------------------------------------------------------------------ 5-2 인플루언서 파일 제출

    /**
     * 사업자 인플루언서 세금계산서 제출(개편정리 2026-12-09 2-1) — 승인번호 입력은 폐기됐다. 브랜드 앞으로 발행한 세금계산서 파일 1개가
     * 필수이고, 재제출하면 새 파일로 바뀐다(이전 파일은 제출 이력에 남는다). 운영팀이 파일을 보고 승인 / 반려한다.
     */
    @Transactional
    public SettlementTaxDocument submitCreatorInvoice(Long settlementId, Long creatorId, Attachment attachment,
                                                      LocalDateTime now) {
        Settlement settlement = settlementRepository.findForUpdate(settlementId)
                .filter(s -> creatorId.equals(s.getCreatorId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        if (!settlement.requiresTaxInvoice()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NOT_REQUIRED);
        }
        if (settlement.getStatus() != SettlementStatus.PAYOUT_SCHEDULED
                && settlement.getStatus() != SettlementStatus.PAYOUT_FAILED) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NOT_OPEN);
        }
        SettlementTaxDocument document = documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlementId,
                        TaxDocumentType.CREATOR_TAX_INVOICE)
                .filter(d -> TaxDocumentStatus.OPEN_FOR_INPUT.contains(d.getStatus()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NOT_OPEN));
        if (attachment == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "세금계산서 파일을 올려 주세요.");
        }
        boolean resubmit = document.getStatus() == TaxDocumentStatus.REJECTED;
        Long documentId = document.getId();
        String fileKey = storage.put(settlementId, documentId, attachment.bytes(), attachment.contentType());
        fileRepository.save(SettlementTaxDocumentFile.create(documentId, fileKey, attachment.fileName(),
                attachment.contentType(), attachment.bytes().length, now, creatorId));
        if (documentRepository.submit(documentId, fileKey, attachment.fileName(), attachment.contentType(), now,
                creatorId) != 1) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        historyRecorder.record(settlementId, SettlementEventType.TAX_INVOICE_SUBMITTED, SettlementActorType.CREATOR,
                creatorId, (resubmit ? "세금계산서 파일 재제출" : "세금계산서 파일 제출") + " · 확인 대기", now);
        AfterCommit.run(() -> notifier.taxInvoiceSubmitted(settlementId));
        return documentRepository.findById(documentId).orElseThrow();
    }

    // ------------------------------------------------------------------ 7-6 M4 확인

    /**
     * M4 — 운영자가 파일을 보고 홈택스 「제3자 전자(세금)계산서 조회」로 발급 사실을 확인한 뒤 승인 / 반려한다(2026-12-09). 승인이면
     * 인플루언서 행 {@code BLOCKED → SCHEDULED(승인일 + N영업일)}, 반려면 사유 텍스트와 함께 스튜디오 재제출로 돌아간다(같은 행).
     *
     * @param rejectNote     null 이면 승인 · 아니면 반려 사유(필수 · 500자)
     * @param approvalNumber 승인 시 운영자가 파일에서 읽은 승인번호(선택)
     */
    @Transactional
    public void verify(Long settlementId, Long documentId, String rejectNote, String approvalNumber, Long operatorId,
                       LocalDateTime now) {
        settlementRepository.findForUpdate(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        SettlementTaxDocument document = documentOf(settlementId, documentId);
        if (document.getType() != TaxDocumentType.CREATOR_TAX_INVOICE
                || document.getStatus() != TaxDocumentStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        if (rejectNote != null) {
            String note = rejectNote.trim();
            if (note.isEmpty() || note.length() > REJECT_NOTE_MAX_LENGTH) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        "반려 사유를 1 ~ %d자로 입력해 주세요.".formatted(REJECT_NOTE_MAX_LENGTH));
            }
            if (documentRepository.reject(documentId, note, now, operatorId) != 1) {
                throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
            }
            historyRecorder.record(settlementId, SettlementEventType.TAX_INVOICE_REJECTED, SettlementActorType.ADMIN,
                    operatorId, "반려 · " + note, now);
            AfterCommit.run(() -> notifier.taxInvoiceRejected(settlementId));
            return;
        }
        String number = optionalApprovalNumber(approvalNumber);
        if (number != null && documentRepository.existsVerifiedApprovalNumberElsewhere(number, settlementId)) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NUMBER_INVALID,
                    "이미 다른 정산에서 확인된 승인번호입니다.");
        }
        if (documentRepository.verify(documentId, now, operatorId, number) != 1) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        releaseAfterEvidence(settlementId, SettlementEventType.TAX_INVOICE_VERIFIED, SettlementActorType.ADMIN,
                operatorId, "세금계산서 승인", now, () -> notifier.taxInvoiceVerified(settlementId));
    }

    /**
     * 세금계산서 승인 뒤 인플루언서 몫 보류를 푼다. 지급 예정일 = 확인일 + N영업일.
     * 정지 · 계좌 확인 같은 다른 사유가 남아 있으면 확인만 남기고 보류는 유지한다 — 그 사유를 푸는 경로가 같은 판정으로 다시 올린다.
     */
    private void releaseAfterEvidence(Long settlementId, SettlementEventType event, SettlementActorType actorType,
                                      Long actorId, String what, LocalDateTime now, Runnable notify) {
        LocalDate dueDate = calendar.addBusinessDays(KstDates.today(now), properties.getPayoutBusinessDays());
        // 인플루언서 정지 · 정산 정보 불일치(53 설계서 4-3) — 확인은 남기되 보류는 유지한다. 정지 해제가 다시 판정해 올린다.
        Settlement settlement = settlementRepository.findById(settlementId).orElse(null);
        Long creatorId = settlement == null ? null : settlement.getCreatorId();
        if (blockPolicy.isCreatorSuspended(creatorId)) {
            historyRecorder.record(settlementId, event, actorType, actorId,
                    what + " · 계정 이용 정지 중 — 정지 해제 후 지급", now);
            AfterCommit.run(notify);
            return;
        }
        // 증빙 말고도 보류 사유가 남아 있으면(정산 계좌 확인 중 · 확인 실패 — 1021 8-0 ②) 확인만 남기고 보류는 유지한다. 그 사유를 푸는
        // 경로(계좌 확인 완료 · 요청 취소 · 반려)가 같은 판정으로 다시 올린다(55 계획서 S1-05).
        java.util.List<showroomz.domain.settlement.type.PayoutBlockReason> remaining =
                settlement == null ? java.util.List.of() : blockPolicy.blockReasons(settlement);
        if (!remaining.isEmpty()) {
            historyRecorder.record(settlementId, event, actorType, actorId,
                    what + " · " + remaining.get(0).getLabel() + " — 해소 후 지급", now);
            AfterCommit.run(notify);
            return;
        }
        payoutRepository.findBySettlementIdAndPayee(settlementId, SettlementPayee.CREATOR)
                .map(SettlementPayout::getId)
                .ifPresent(payoutId -> payoutRepository.updateStatusWhere(payoutId, EnumSet.of(PayoutStatus.BLOCKED),
                        PayoutStatus.SCHEDULED, dueDate));
        historyRecorder.record(settlementId, event, actorType, actorId,
                what + " · 인플루언서 몫 지급 예정 " + DAY.format(dueDate), now);
        AfterCommit.run(notify);
    }

    // ------------------------------------------------------------------ 현금영수증(2026-12-10 2-2)

    /**
     * 간이과세자(세금계산서 발급 불가) 현금영수증 제출 — 브랜드 사업자번호 앞 지출증빙용 현금영수증 파일 1개(세금계산서와 같은 방식 · 재제출은 새
     * 파일로 교체 · 이전 파일은 이력). 확인 주체는 브랜드이고, 제출일 + N영업일 끝까지 반려가 없으면 자동 확인된다.
     */
    @Transactional
    public SettlementTaxDocument submitCreatorCashReceipt(Long settlementId, Long creatorId, Attachment attachment,
                                                          LocalDateTime now) {
        Settlement settlement = settlementRepository.findForUpdate(settlementId)
                .filter(s -> creatorId.equals(s.getCreatorId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        if (!settlement.requiresCashReceipt()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED);
        }
        // 낼 수 있는지는 문서 행이 정한다 — 내 몫 지급 완료가 행을 만든다(정산 전체 상태는 다른 몫 때문에 지급 예정 · 실패일 수 있다).
        SettlementTaxDocument document = documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(settlementId,
                        TaxDocumentType.CREATOR_CASH_RECEIPT)
                .filter(d -> TaxDocumentStatus.OPEN_FOR_INPUT.contains(d.getStatus()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NOT_OPEN,
                        "지금은 현금영수증을 제출할 수 없습니다."));
        if (attachment == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "현금영수증 파일을 올려 주세요.");
        }
        boolean resubmit = document.getStatus() == TaxDocumentStatus.REJECTED;
        Long documentId = document.getId();
        String fileKey = storage.put(settlementId, documentId, attachment.bytes(), attachment.contentType());
        fileRepository.save(SettlementTaxDocumentFile.create(documentId, fileKey, attachment.fileName(),
                attachment.contentType(), attachment.bytes().length, now, creatorId));
        LocalDateTime autoConfirmAt = cashReceiptAutoConfirmAt(now);
        if (documentRepository.submitCashReceipt(documentId, fileKey, attachment.fileName(), attachment.contentType(),
                now, creatorId, autoConfirmAt) != 1) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        historyRecorder.record(settlementId, SettlementEventType.CASH_RECEIPT_SUBMITTED, SettlementActorType.CREATOR,
                creatorId, (resubmit ? "현금영수증 파일 재제출" : "현금영수증 파일 제출") + " · 브랜드 확인 대기 · "
                        + DAY.format(KstDates.toKstDate(autoConfirmAt)) + " 자동 확인", now);
        AfterCommit.run(() -> notifier.cashReceiptSubmitted(settlementId, autoConfirmAt));
        return documentRepository.findById(documentId).orElseThrow();
    }

    /** 자동 확인 시각 — 제출일(비영업일이면 다음 영업일) + N영업일의 끝. */
    public LocalDateTime cashReceiptAutoConfirmAt(LocalDateTime submittedAt) {
        return businessDayCalculator.dueAt(submittedAt, properties.getCashReceiptAutoConfirmBusinessDays());
    }

    /**
     * 브랜드 확인 / 반려(파트너센터) — 세금계산서(운영팀 M4)와 확인 주체가 다르다. 지급은 이미 끝났으므로 확인은 기록만 남기고(1220 S-3), 반려면
     * 사유와 함께 스튜디오 재제출로 돌아간다(자동 확인은 멈추고 재제출 때 다시 시작).
     *
     * @param rejectNote null 이면 확인 · 아니면 반려 사유(필수 · 500자)
     */
    @Transactional
    public void confirmCashReceiptByBrand(Long settlementId, Long marketId, Long sellerId, String rejectNote,
                                          LocalDateTime now) {
        Settlement settlement = settlementRepository.findForUpdate(settlementId)
                .filter(s -> marketId.equals(s.getMarketId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        SettlementTaxDocument document = documentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(
                        settlement.getId(), TaxDocumentType.CREATOR_CASH_RECEIPT)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED));
        if (document.getStatus() != TaxDocumentStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        Long documentId = document.getId();
        if (rejectNote != null) {
            String note = rejectNote.trim();
            if (note.isEmpty() || note.length() > REJECT_NOTE_MAX_LENGTH) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        "반려 사유를 1 ~ %d자로 입력해 주세요.".formatted(REJECT_NOTE_MAX_LENGTH));
            }
            if (documentRepository.rejectCashReceipt(documentId, note, now, sellerId) != 1) {
                throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
            }
            historyRecorder.record(settlementId, SettlementEventType.CASH_RECEIPT_REJECTED, SettlementActorType.SELLER,
                    sellerId, "브랜드 반려 · " + note, now);
            AfterCommit.run(() -> notifier.cashReceiptRejected(settlementId));
            return;
        }
        if (documentRepository.confirmCashReceipt(documentId, now, sellerId, CashReceiptConfirmedBy.BRAND) != 1) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        historyRecorder.record(settlementId, SettlementEventType.CASH_RECEIPT_CONFIRMED, SettlementActorType.SELLER,
                sellerId, "현금영수증 브랜드 확인", now);
        AfterCommit.run(() -> notifier.cashReceiptConfirmed(settlementId, false));
    }

    /** 자동 확인 대상 — 제출 + N영업일이 지난 확인 대기 현금영수증. */
    @Transactional(readOnly = true)
    public java.util.List<Long> findCashReceiptIdsToAutoConfirm(LocalDateTime now, int limit) {
        return documentRepository.findCashReceiptIdsToAutoConfirm(now,
                org.springframework.data.domain.PageRequest.of(0, limit));
    }

    /**
     * 자동 확인 — 행마다 새 트랜잭션. 브랜드 확인 · 반려와 겹치면 조건부 UPDATE 가 승자를 고른다.
     *
     * @return 확인했으면 true
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean autoConfirmCashReceipt(Long documentId, LocalDateTime now) {
        SettlementTaxDocument document = documentRepository.findById(documentId).orElse(null);
        if (document == null || document.getType() != TaxDocumentType.CREATOR_CASH_RECEIPT
                || document.getStatus() != TaxDocumentStatus.SUBMITTED || document.getAutoConfirmAt() == null
                || !document.getAutoConfirmAt().isBefore(now)) {
            return false;
        }
        Long settlementId = document.getSettlementId();
        settlementRepository.findForUpdate(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        if (documentRepository.confirmCashReceipt(documentId, now, null, CashReceiptConfirmedBy.AUTO) != 1) {
            return false;
        }
        historyRecorder.recordBySystem(settlementId, SettlementEventType.CASH_RECEIPT_CONFIRMED,
                "현금영수증 자동 확인(제출 + %d영업일)".formatted(properties.getCashReceiptAutoConfirmBusinessDays()), now);
        AfterCommit.run(() -> notifier.cashReceiptConfirmed(settlementId, true));
        return true;
    }

    // ------------------------------------------------------------------ AI-27 현금영수증 요청(운영자)

    /**
     * 제출 기한이 지난 현금영수증을 운영자가 요청했다 — 할 일에서 빠지고 14일이 지나도 없으면 다시 나온다. 글을 보내는 일은 호출자가 한다.
     *
     * @return 요청한 정산 — 인플루언서 채널로 글을 보낼 때 쓴다
     */
    @Transactional
    public Settlement markCashReceiptRequested(Long settlementId, Long documentId, String message, Long operatorId,
                                               LocalDateTime now) {
        settlementRepository.findForUpdate(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        if (!documentOf(settlementId, documentId).isSubmitOverdue(KstDates.today(now))
                || documentRepository.markReceiptRequested(documentId, operatorId, now) != 1) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        historyRecorder.record(settlementId, SettlementEventType.CASH_RECEIPT_REQUESTED, SettlementActorType.ADMIN,
                operatorId, message, now);
        AfterCommit.run(() -> notifier.cashReceiptRequestedByOperator(settlementId, documentId, now));
        return settlementRepository.findDetailById(settlementId).orElseThrow();
    }

    // ------------------------------------------------------------------ 7-7 M5 발행본 등록

    @Transactional
    public void issueBrandInvoice(Long settlementId, Long documentId, Attachment file, String approvalNumber,
                                  LocalDate issuedDate, Long operatorId, LocalDateTime now) {
        settlementRepository.findForUpdate(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        SettlementTaxDocument document = documentOf(settlementId, documentId);
        if (!document.getType().isBrandInvoice() || document.getStatus() != TaxDocumentStatus.PENDING_ISSUE) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        String number = requireApprovalNumber(approvalNumber);
        if (issuedDate == null || file == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "발행본 파일과 발행일이 필요합니다.");
        }
        String fileKey = storage.put(settlementId, documentId, file.bytes());
        if (documentRepository.issue(documentId, number, issuedDate, fileKey, file.fileName(), operatorId) != 1) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED);
        }
        historyRecorder.record(settlementId, SettlementEventType.BRAND_INVOICE_ISSUED, SettlementActorType.ADMIN,
                operatorId, "%s 발행본 등록 · 발행일 %s".formatted(document.getType().getLabel(), issuedDate), now);
    }

    // ------------------------------------------------------------------ 읽기

    /** 파일 스트림 — 행에 파일이 없으면 null. */
    @Transactional(readOnly = true)
    public byte[] readFile(SettlementTaxDocument document) {
        return document.hasFile() ? storage.read(document.getFileKey()) : null;
    }

    /** 수수료 세금계산서 기한 — 공급일(확정일)이 속한 달의 다음 달 N일. */
    public LocalDate brandInvoiceDueDate(LocalDate suppliedOn) {
        LocalDate nextMonth = suppliedOn.withDayOfMonth(1).plusMonths(1);
        return nextMonth.withDayOfMonth(Math.min(properties.getBrandInvoiceDueDay(), nextMonth.lengthOfMonth()));
    }

    private SettlementTaxDocument documentOf(Long settlementId, Long documentId) {
        return documentRepository.findById(documentId)
                .filter(d -> d.getSettlementId().equals(settlementId))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
    }

    /** 승인 시 선택 입력 — 비어 있으면 null, 있으면 형식 검사. */
    private static String optionalApprovalNumber(String approvalNumber) {
        if (approvalNumber == null || approvalNumber.isBlank()) {
            return null;
        }
        return requireApprovalNumber(approvalNumber);
    }

    static String requireApprovalNumber(String approvalNumber) {
        String compact = approvalNumber == null ? ""
                : approvalNumber.trim().replace("-", "").replace(" ", "").toLowerCase(java.util.Locale.ROOT);
        if (!APPROVAL_NUMBER.matcher(compact).matches()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NUMBER_INVALID);
        }
        return compact.substring(0, 8) + "-" + compact.substring(8, 16) + "-" + compact.substring(16);
    }
}
