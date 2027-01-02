package showroomz.api.seller.settlement.service;

import showroomz.api.common.settlement.dto.PayoutHoldView;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.settlement.dto.SettlementFile;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.api.common.settlement.service.PayoutHoldViews;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.api.seller.settlement.dto.SellerSettlementDto;
import showroomz.domain.contract.type.WithholdingType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.order.repository.OrderClaimCollectionRepository;
import showroomz.domain.order.type.ClaimFeeBearer;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementItem;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementItemRepository;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.service.SettlementStatementExcel;
import showroomz.domain.settlement.service.SettlementTaxDocumentService;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPartySort;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatementColumn;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.SettlementAccountMasker;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 파트너센터 정산 관리 조회(44 파트너 설계서 2절) — 같은 정산 행을 브랜드 창으로 읽는다. 산식 · 상태 전이는 정산 도메인의 것이고
 * 여기는 「어느 열을 어떻게 내리는가」만 한다. 상태는 브랜드 몫 지급 결과로 본다(수정요청 Y-14).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerSettlementQueryService {

    /** 지급 실패 행 문구 — 파트너 · 스튜디오 공통(2026-11-10 · 실패를 「지급 완료」로 보이지 않는다). 운영팀이 재지급한다. */
    public static final String FAILED_LABEL = "지급 실패 · 재지급 예정";

    private static final int MAX_PAGE_SIZE = 100;
    private static final int PREVIEW_SIZE = 5;

    private final SellerSettlementAccessGuard accessGuard;
    private final SettlementRepository settlementRepository;
    private final SettlementItemRepository itemRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final OrderClaimCollectionRepository claimCollectionRepository;
    private final SettlementPartyViews views;
    private final SettlementStatementExcel statementExcel;
    private final SettlementProperties properties;
    private final SellerSettlementBlocks blocks;
    private final SellerWithholdingReportService withholdingReports;
    private final SettlementTaxDocumentRepository taxDocumentRepository;
    private final SettlementTaxDocumentService taxDocumentService;
    private final SettlementAdjustmentRepository adjustmentRepository;
    private final PayoutHoldViews holdViews;
    private final showroomz.api.seller.auth.service.SellerPasswordConfirmService passwordConfirm;
    private final showroomz.domain.settlement.repository.TaxDocumentDownloadLogRepository downloadLogs;

    // ------------------------------------------------------------------ 목록(2-2)

    public PageResponse<SellerSettlementDto.ListItem> getSettlements(String sellerEmail, Set<SettlementStatus> statuses,
                                                                      String keyword, SettlementPartySort sort,
                                                                      PagingRequest paging) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Page<Settlement> page = settlementRepository.searchForMarket(market.getId(),
                SettlementStatus.expandPartyFilter(statuses), keyword,
                sort == null ? SettlementPartySort.CREATED_DESC : sort, pageable(paging));
        List<Long> ids = page.getContent().stream().map(Settlement::getId).toList();
        Map<Long, Map<SettlementPayee, SettlementPayout>> payouts = views.payoutsOf(ids);
        Map<Long, SettlementPartyDto.CashReceiptSummary> receipts = views.cashReceiptsOf(ids);
        return new PageResponse<>(page.getContent().stream()
                .map(s -> listItem(s, payouts.getOrDefault(s.getId(), Map.of()).get(SettlementPayee.BRAND),
                        receipts.get(s.getId()))).toList(), page);
    }

    private SellerSettlementDto.ListItem listItem(Settlement s, SettlementPayout brand,
                                                  SettlementPartyDto.CashReceiptSummary cashReceipt) {
        SettlementStatus status = SettlementPartyViews.viewerStatus(s, brand);
        return new SellerSettlementDto.ListItem(s.getId(), s.getSettlementNumber(), s.getGroupBuyId(),
                s.getContract().getTitle(), influencer(s), s.getPeriodStartAt(), s.getPeriodEndAt(),
                s.getConfirmedSalesAmount(), s.getPgFeeAmount() + s.getPlatformFeeAmount(), s.getRewardAmount(),
                s.getRewardVatAmount(), s.getBrandPayoutAmount(), status, status.partyLabel(), status.getTone(),
                schedule(s, brand), holdViews.of(s, brand), cashReceipt);
    }

    /** 「지급(예정)일」 — 브랜드 행 기준. 사업자 인플루언서 건은 인플루언서 행과 날짜가 다르지만 브랜드는 자기 행만 본다. */
    private static SellerSettlementDto.Schedule schedule(Settlement s, SettlementPayout brand) {
        if (s.getStatus() == SettlementStatus.REVIEWING) {
            return new SellerSettlementDto.Schedule("REVIEW_DUE", KstDates.toKstDate(s.getReviewDueAt()));
        }
        if (brand != null && brand.getStatus() == PayoutStatus.PAID && brand.getPaidAt() != null) {
            return new SellerSettlementDto.Schedule("PAID", KstDates.toKstDate(brand.getPaidAt()));
        }
        if (brand != null && brand.getStatus() == PayoutStatus.FAILED) {
            return new SellerSettlementDto.Schedule("RETRY", null); // 「재지급 예정」(Y-14)
        }
        if (brand != null && brand.getDueDate() != null && (brand.getStatus() == PayoutStatus.SCHEDULED
                || brand.getStatus() == PayoutStatus.REQUESTED)) {
            return new SellerSettlementDto.Schedule("PAYOUT_DUE", brand.getDueDate());
        }
        return new SellerSettlementDto.Schedule("NONE", null);
    }

    // ------------------------------------------------------------------ 요약(2-3)

    public SellerSettlementDto.Summary getSummary(String sellerEmail) {
        return summarize(accessGuard.resolveMarket(sellerEmail));
    }

    /** 요약 — 파트너 홈 정산 카드(1017 설계서 4-1)도 같은 값을 쓴다. */
    public SellerSettlementDto.Summary summarize(Market market) {
        LocalDateTime now = LocalDateTime.now();
        Map<SettlementStatus, Long> counts = SettlementPartyViews.partyStatusCounts(
                settlementRepository.countPartyStatusForMarket(market.getId()));
        long paidCount = 0, paidAmount = 0, scheduledCount = 0, scheduledAmount = 0, retryCount = 0;
        LocalDate nextPayoutDate = null;
        for (Object[] row : payoutRepository.aggregateForMarket(market.getId(), SettlementPayee.BRAND)) {
            PayoutStatus status = (PayoutStatus) row[0];
            long count = ((Number) row[1]).longValue();
            long amount = ((Number) row[2]).longValue();
            if (status == PayoutStatus.PAID) {
                paidCount += count;
                paidAmount += amount;
            } else if (status == PayoutStatus.FAILED) {
                // 지급 실패 = 다시 보낼 돈 — 지급 예정에 넣는다(재지급 예정 · Z-8 ①과 같은 규칙). 날짜는 운영팀 재지급 때 정해진다.
                scheduledCount += count;
                scheduledAmount += amount;
                retryCount += count;
            } else if (status == PayoutStatus.SCHEDULED || status == PayoutStatus.REQUESTED) {
                scheduledCount += count;
                scheduledAmount += amount;
                LocalDate due = (LocalDate) row[3];
                if (due != null && (nextPayoutDate == null || due.isBefore(nextPayoutDate))) {
                    nextPayoutDate = due;
                }
            }
        }
        Object[] review = first(settlementRepository.reviewWindowForMarket(market.getId(), now));
        long reviewing = review == null ? 0 : ((Number) review[0]).longValue();
        LocalDateTime reviewingDueAt = review == null ? null : (LocalDateTime) review[1];
        return new SellerSettlementDto.Summary(SettlementPartyDto.Kpi.of(paidAmount, paidCount),
                SettlementPartyDto.Kpi.of(scheduledAmount, scheduledCount), nextPayoutDate,
                settlementRepository.existsScheduledWithBrandClawback(market.getId()),
                counts.get(SettlementStatus.REVIEWING), reviewingDueAt, counts.get(SettlementStatus.ADJUSTING),
                new SettlementPartyDto.StatusCounts(counts.get(SettlementStatus.REVIEWING),
                        counts.get(SettlementStatus.ADJUSTING), counts.get(SettlementStatus.PAYOUT_SCHEDULED),
                        counts.get(SettlementStatus.PAID), counts.get(SettlementStatus.PAYOUT_FAILED)),
                reviewing, countAdjustmentMyTurn(market.getId()),
                countCashReceiptsToConfirm(market.getId()), retryCount);
    }

    /** 인플루언서 현금영수증 확인 대기 — 요약 · 홈 · 배지가 같은 수를 쓴다. */
    public long countCashReceiptsToConfirm(Long marketId) {
        return taxDocumentRepository.countCashReceiptsToConfirm(marketId);
    }

    /** 조정 협의 「내 응답 필요」 — 최신 제안이 응답 대기이고 제안자가 인플루언서인 열린 협의(1017 설계서 4-1 · 4-7). */
    public long countAdjustmentMyTurn(Long marketId) {
        return adjustmentRepository.countSellerTurn(marketId);
    }

    // ------------------------------------------------------------------ 상세(2-4)

    public SellerSettlementDto.Detail getDetail(String sellerEmail, Long settlementId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Settlement s = accessGuard.loadOwned(settlementId, market);
        LocalDateTime now = LocalDateTime.now();
        Map<SettlementPayee, SettlementPayout> payouts = views.payoutsOf(s.getId());
        SettlementPayout brand = payouts.get(SettlementPayee.BRAND);
        PayoutHoldView hold = holdViews.of(s, brand);
        boolean confirmed = s.getStatus().isConfirmed();
        SettlementStatus status = SettlementPartyViews.viewerStatus(s, brand);
        SettlementPartyDto.AdjustmentBlock adjustment = blocks.adjustmentOf(s);

        Page<SettlementItem> preview = itemRepository.findPageBySettlementId(s.getId(), PageRequest.of(0, PREVIEW_SIZE));
        List<SellerSettlementDto.TaxDocument> taxDocuments = confirmed ? blocks.taxDocumentsOf(s) : null;
        boolean canRequest = s.isInReviewWindow(now) && adjustment == null;
        return new SellerSettlementDto.Detail(s.getId(), s.getSettlementNumber(),
                new SellerSettlementDto.GroupBuyRef(s.getGroupBuyId(), s.getContract().getTitle()), influencer(s),
                s.getPeriodStartAt(), s.getPeriodEndAt(), status, status.partyLabel(), status.getTone(),
                new SellerSettlementDto.Dates(s.getCreatedAt(), s.getOrdersClosedAt(), s.getReviewDueAt(),
                        s.getConfirmedAt(), s.getConfirmReason(),
                        s.getConfirmReason() == null ? null : s.getConfirmReason().getLabel(),
                        brand == null ? null : brand.getDueDate(),
                        brand == null || brand.getStatus() != PayoutStatus.PAID ? null : brand.getPaidAt(),
                        views.payoutBasis(s.getId())),
                adjustment, blocks.breakdownOf(s), payouts(s, payouts, hold), payment(s, brand), taxDocuments, influencerTax(s),
                s.requiresCashReceipt() && confirmed ? blocks.cashReceiptOf(s) : null, claimShipping(s, market),
                preview.getContent().stream().map(SellerSettlementQueryService::item).toList(),
                preview.getTotalElements(),
                new SellerSettlementDto.Actions(canRequest, blocks.canRespond(adjustment), confirmed,
                        taxDocuments != null && taxDocuments.stream()
                                .filter(d -> d.type().startsWith("BRAND_")).anyMatch(SellerSettlementDto.TaxDocument::downloadable)),
                hold, SettlementPartyViews.payoutFailure(brand), views.payoutForecast(s, brand),
                withholdingReportDueDate(s, payouts.get(SettlementPayee.CREATOR)));
    }

    /** 원천세 신고 · 납부 기한 — 달은 인플루언서에게 실제로 지급된 날이고, 지급 전이면 지급 예정일로 미리 계산한다. */
    private LocalDate withholdingReportDueDate(Settlement s, SettlementPayout creator) {
        if (s.isBusinessCreator() || s.getWithholdingAmount() <= 0) {
            return null;
        }
        LocalDate paidOn = creator != null && creator.getStatus() == PayoutStatus.PAID && creator.getPaidAt() != null
                ? KstDates.toKstDate(creator.getPaidAt()) : creator == null ? null : creator.getDueDate();
        if (paidOn == null && s.getStatus() == SettlementStatus.REVIEWING) {
            SettlementPartyDto.PayoutForecast forecast = views.payoutForecast(s, creator);
            paidOn = forecast == null ? null : forecast.date();
        }
        return paidOn == null ? null : withholdingReports.dueDate(java.time.YearMonth.from(paidOn));
    }

    /** 3자 분배 — 브랜드 첫 행. 지급 실패는 행마다 「지급 실패 · 재지급 예정」으로 보인다(2026-11-10). */
    private List<SellerSettlementDto.Payout> payouts(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                                     PayoutHoldView myHold) {
        String withholdingRate = SettlementPartyViews.percent(
                s.getWithholdingIncomeRate().add(s.getWithholdingLocalRate()).movePointRight(2));
        return List.of(SettlementPayee.BRAND, SettlementPayee.CREATOR, SettlementPayee.PLATFORM).stream()
                .filter(payouts::containsKey)
                .map(payee -> {
                    SettlementPayout payout = payouts.get(payee);
                    boolean mine = payee == SettlementPayee.BRAND;
                    // 지급 실패는 누구 행이든 그대로 보인다(2026-11-10 — 이전에는 남의 행을 「지급 예정」으로 접었다).
                    PayoutStatus shown = payout.getStatus();
                    String label = switch (payee) {
                        case BRAND -> "우리";
                        case CREATOR -> s.getCreator().getShowroomName();
                        case PLATFORM -> "플랫폼";
                    };
                    String note = switch (payee) {
                        // 원천세를 함께 보내는 정산이면 입금 금액을 나눠 적는다(AI-31 · 파트너센터 13 D1).
                        case BRAND -> s.getWithholdingAmount() > 0
                                ? "브랜드 몫 %,d + 원천세로 낼 돈 %,d".formatted(s.getBrandPayoutAmount(), s.getWithholdingAmount())
                                : null;
                        case CREATOR -> s.isBusinessCreator() ? "리워드 전액 · 사업자라 원천징수 없음"
                                : "리워드 %,d − 원천징수 %,d(%s)".formatted(s.getRewardAfterClawback(),
                                        s.getWithholdingAmount(), withholdingRate);
                        case PLATFORM -> s.isRewardVatInclusive() ? "플랫폼 수수료"
                                : s.isBusinessCreator() ? "부가세는 인플루언서에게 지급" : "리워드 부가세";
                    };
                    return new SellerSettlementDto.Payout(payee, label, payout.getAmount(), note, shown,
                            statusLabel(s, payee, shown), payout.getDueDate(),
                            payout.getStatus() == PayoutStatus.PAID ? payout.getPaidAt() : null,
                            mine ? myHold : null);
                }).toList();
    }

    private static String statusLabel(Settlement s, SettlementPayee payee, PayoutStatus status) {
        return switch (status) {
            case FAILED -> FAILED_LABEL;
            case WAITING -> "확인 기간 후 지급"; // 확정 전 — 스튜디오와 같은 말
            case HELD -> "보류 중";
            case BLOCKED -> payee != SettlementPayee.CREATOR ? "지급 예정"
                    : s.requiresTaxInvoice() ? "발행 확인 후 지급" : "지급 예정";
            case REQUESTED -> PayoutStatus.SCHEDULED.getLabel();
            default -> status.getLabel();
        };
    }

    /**
     * 지급 정보 — 브랜드 행 스냅샷(확정 때 고정 · 「확정 회차는 기존 계좌로 지급」 · 기본정보 §16-4)이 있으면 그것, 없으면(확정 때
     * 계좌 미등록) 현재 계좌.
     */
    private SellerSettlementDto.Payment payment(Settlement s, SettlementPayout brand) {
        if (brand != null && brand.hasAccountSnapshot()) {
            return new SellerSettlementDto.Payment(brand.getBankName(), views.maskedSnapshotAccount(brand),
                    brand.getAccountHolder(), brand.getDueDate(),
                    brand.getStatus() == PayoutStatus.PAID ? brand.getPaidAt() : null,
                    brand.getStatus() == PayoutStatus.PAID ? brand.getPgReference() : null);
        }
        Seller seller = s.getMarket().getSeller();
        return new SellerSettlementDto.Payment(seller == null ? null : seller.getBankName(),
                seller == null ? null : SettlementAccountMasker.mask(seller.getAccountNumber()),
                seller == null ? null : seller.getAccountHolder(), brand == null ? null : brand.getDueDate(), null, null);
    }

    private static SellerSettlementDto.InfluencerTax influencerTax(Settlement s) {
        WithholdingType type = WithholdingType.from(s.getCreatorBusinessType());
        String label = switch (s.getEvidenceTypeOrDefault()) {
            case TAX_INVOICE -> "사업자 · 세금계산서 발행 · 플랫폼 처리";
            case CASH_RECEIPT -> "사업자(간이과세 · 세금계산서 발급 불가) · 리워드 전액 지급 · 지급 뒤 지출증빙용 현금영수증 · 브랜드 확인";
            case WITHHOLDING -> "비사업자 · 원천징수 %s(소득세 %s · 지방소득세 %s) · 신고와 납부는 브랜드".formatted(
                    SettlementPartyViews.percent(s.getWithholdingIncomeRate().add(s.getWithholdingLocalRate()).movePointRight(2)),
                    SettlementPartyViews.percent(s.getWithholdingIncomeRate().movePointRight(2)),
                    SettlementPartyViews.percent(s.getWithholdingLocalRate().movePointRight(2)));
        };
        return new SellerSettlementDto.InfluencerTax(s.getCreatorBusinessType(), type == null ? null : type.name(),
                s.getEvidenceTypeOrDefault(), s.getWithholdingAgent() == null ? null : s.getWithholdingAgent().name(), label);
    }

    /**
     * 반품 · 교환 배송비(1-1) — 조회 시 계산 · 정산 행에 저장하지 않는다. 1021 기-18 — 브랜드 반품비 · 교환비 설정은 없다. 브랜드 부담 =
     * 브랜드 귀책 요청의 착불 회수 운임 합(고정 금액 주문은 반품 배송비 + 권역 추가비, 그 전 주문은 기본 배송비). 소비자 부담 = 반품 시 차감한
     * 배송비 합.
     */
    private SellerSettlementDto.ClaimShipping claimShipping(Settlement s, Market market) {
        long consumerCount = 0, consumerAmount = 0, brandCount = 0, brandAmount = 0;
        for (Object[] row : claimCollectionRepository.sumFeesByGroupBuy(s.getGroupBuyId())) {
            ClaimFeeBearer bearer = (ClaimFeeBearer) row[0];
            ClaimType type = (ClaimType) row[1];
            long count = ((Number) row[2]).longValue();
            if (bearer == ClaimFeeBearer.CONSUMER) {
                consumerCount += count;
                consumerAmount += ((Number) row[3]).longValue();
            } else {
                brandCount += count;
                brandAmount += ((Number) row[4]).longValue();
            }
        }
        return new SellerSettlementDto.ClaimShipping(
                new SettlementPartyDto.AmountCount(consumerAmount, Math.toIntExact(consumerCount)),
                new SettlementPartyDto.AmountCount(brandAmount, Math.toIntExact(brandCount)));
    }

    // ------------------------------------------------------------------ 명세(2-5)

    public PageResponse<SellerSettlementDto.Item> getItems(String sellerEmail, Long settlementId, PagingRequest paging) {
        Settlement s = accessGuard.loadOwned(settlementId, accessGuard.resolveMarket(sellerEmail));
        Page<SettlementItem> page = itemRepository.findPageBySettlementId(s.getId(), pageable(paging));
        return new PageResponse<>(page.getContent().stream().map(SellerSettlementQueryService::item).toList(), page);
    }

    /**
     * SHOWROOMZ 발행 세금계산서 스트림(2-6) — 발행 완료 · 파일이 있을 때만(409) · 다른 정산의 문서는 404. 원천징수영수증은 주민등록번호가
     * 있어 <b>비밀번호를 다시 확인한 토큰</b>이 있어야 하고 받을 때마다 기록한다(AI-35 · 결정 7-41). 다른 문서는 토큰 없이.
     */
    @Transactional
    public SettlementFile downloadTaxDocument(String sellerEmail, Long settlementId, Long documentId,
                                              String confirmToken, String ipAddress) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Settlement s = accessGuard.loadOwned(settlementId, market);
        SettlementTaxDocument document = taxDocumentRepository.findById(documentId)
                .filter(d -> d.getSettlementId().equals(s.getId())
                        && (d.getType().isBrandInvoice() || d.getType() == TaxDocumentType.WITHHOLDING_RECEIPT))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        // 원천징수영수증(R-2) — 인플루언서가 받는 파일과 같은 것. 생성 완료 전이면 인플루언서 쪽과 같은 409.
        if (document.getType() == TaxDocumentType.WITHHOLDING_RECEIPT) {
            showroomz.domain.member.seller.entity.Seller seller = passwordConfirm.requireConfirmed(sellerEmail, confirmToken);
            if (document.getStatus() != TaxDocumentStatus.GENERATED || !document.hasFile()) {
                throw new BusinessException(ErrorCode.SETTLEMENT_RECEIPT_NOT_READY);
            }
            downloadLogs.save(showroomz.domain.settlement.entity.TaxDocumentDownloadLog.of(market.getId(), seller.getId(),
                    showroomz.domain.settlement.type.TaxDocumentDownloadKind.WITHHOLDING_RECEIPT, String.valueOf(s.getId()),
                    ipAddress, java.time.LocalDateTime.now()));
            return new SettlementFile(document.getFileName(), SettlementFile.PDF, taxDocumentService.readFile(document));
        }
        if (document.getStatus() != TaxDocumentStatus.ISSUED || !document.hasFile()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_TAX_INVOICE_NOT_ISSUED);
        }
        String filename = document.getFileName() != null ? document.getFileName()
                : "세금계산서_%s.pdf".formatted(s.getSettlementNumber());
        return new SettlementFile(filename, SettlementFile.PDF, taxDocumentService.readFile(document));
    }

    /** 인플루언서가 올린 현금영수증 파일(2026-12-10 2-2) — 브랜드가 확인하려고 본다. */
    public SettlementFile downloadCashReceipt(String sellerEmail, Long settlementId) {
        Settlement s = accessGuard.loadOwned(settlementId, accessGuard.resolveMarket(sellerEmail));
        SettlementTaxDocument document = taxDocumentRepository.findBySettlementIdAndTypeAndClawbackIdIsNull(s.getId(),
                        showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT)
                .filter(SettlementTaxDocument::hasFile)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        return new SettlementFile(document.getFileName(), document.fileContentTypeOrPdf(),
                taxDocumentService.readFile(document));
    }

    public SettlementStatementExcel.File downloadItems(String sellerEmail, Long settlementId) {
        Settlement s = accessGuard.loadOwned(settlementId, accessGuard.resolveMarket(sellerEmail));
        SettlementStatementExcel.requireDownloadable(s);
        return statementExcel.write(s, itemRepository.findAllBySettlementId(s.getId()),
                SettlementStatementColumn.Surface.PARTNER);
    }

    static SellerSettlementDto.Item item(SettlementItem i) {
        return new SellerSettlementDto.Item(i.getOrderNumber(), i.getSubOrderNumber(), i.getConsumerNameMasked(),
                i.getProductName(), i.getOptionName(), i.getQuantity(), i.getSettledQuantity(), i.getUnitPrice(),
                i.getPaidAmount(), i.getStatus(), i.getStatus().getLabel(), i.getSettledAmount(), i.getRewardRate(),
                i.getUnitReward(), i.getRewardAmount());
    }

    // ------------------------------------------------------------------ 공통

    private static SellerSettlementDto.Influencer influencer(Settlement s) {
        return new SellerSettlementDto.Influencer(s.getCreatorId(), s.getCreator().getShowroomName());
    }

    static Pageable pageable(PagingRequest paging) {
        PagingRequest request = paging == null ? new PagingRequest() : paging;
        if (request.getSize() < 1 || request.getSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "size 는 1 ~ 100 이어야 합니다.");
        }
        return PageRequest.of(Math.max(0, request.getPage() - 1), request.getSize());
    }

    private static Object[] first(Collection<Object[]> rows) {
        return rows.isEmpty() ? null : rows.iterator().next();
    }
}
