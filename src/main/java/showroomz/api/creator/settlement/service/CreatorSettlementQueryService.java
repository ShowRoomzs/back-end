package showroomz.api.creator.settlement.service;

import showroomz.api.common.settlement.dto.PayoutHoldView;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.api.common.settlement.service.PayoutHoldViews;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.api.creator.settlement.dto.CreatorSettlementDto;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementItem;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.repository.SettlementItemRepository;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.service.SettlementSchedule;
import showroomz.domain.settlement.service.SettlementStatementExcel;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPartySort;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatementColumn;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.SettlementAccountMasker;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 쇼룸 스튜디오 정산 관리 조회(44 스튜디오 설계서 2절) — 같은 정산 행을 인플루언서 창으로 읽는다. 날짜는 <b>내 행</b>(인플루언서 몫) 기준이다 —
 * 사업자는 브랜드와 지급 예정일이 다르다(정산의 {@code payout_due_date}를 직접 내리지 않는다 · 8-4 리스크).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CreatorSettlementQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int PREVIEW_SIZE = 5;
    /** 지급 조건 「세금계산서 확인 후」 — 스튜디오 홈 H4 리워드 카드. */
    static final String PAYOUT_CONDITION_TAX_INVOICE = "TAX_INVOICE_UNVERIFIED";

    private final UserRepository userRepository;
    private final CreatorRepository creatorRepository;
    private final SettlementRepository settlementRepository;
    private final SettlementItemRepository itemRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final SettlementPartyViews views;
    private final SettlementStatementExcel statementExcel;
    private final SettlementProperties properties;
    private final CreatorSettlementBlocks blocks;
    private final PayoutHoldViews holdViews;
    private final showroomz.global.config.properties.CompanyProperties company;

    /** 플랫폼 표기 — 운영사 상호(company.name · 기-35 「쇼룸즈」 · 58 계획 5-19). */
    private String platformName() {
        return company.getName() == null || company.getName().isBlank() ? "쇼룸즈" : company.getName().trim();
    }

    // ------------------------------------------------------------------ 진입

    public Creator resolveCreator(String creatorEmail) {
        Users user = userRepository.findByUsername(creatorEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return creatorRepository.findByUser(user)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }

    /** 내 정산 — 남의 정산 · 없음은 404(31 설계 0-4 와 같은 이유로 403 을 쓰지 않는다). */
    public Settlement loadOwned(Long settlementId, Creator creator) {
        return settlementRepository.findDetailById(settlementId)
                .filter(settlement -> settlement.getCreatorId().equals(creator.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
    }

    // ------------------------------------------------------------------ 목록(2-2)

    public PageResponse<CreatorSettlementDto.ListItem> getSettlements(String creatorEmail,
                                                                       Set<SettlementStatus> statuses, String keyword,
                                                                       SettlementPartySort sort, PagingRequest paging) {
        Creator creator = resolveCreator(creatorEmail);
        Page<Settlement> page = settlementRepository.searchForCreator(creator.getId(),
                SettlementStatus.expandPartyFilter(statuses), keyword,
                sort == null ? SettlementPartySort.CREATED_DESC : sort, pageable(paging));
        List<Long> ids = page.getContent().stream().map(Settlement::getId).toList();
        Map<Long, Map<SettlementPayee, SettlementPayout>> payouts = views.payoutsOf(ids);
        Map<Long, SettlementPartyDto.CashReceiptSummary> receipts = views.cashReceiptsOf(ids);
        return new PageResponse<>(page.getContent().stream().map(s -> {
            SettlementPayout mine = payouts.getOrDefault(s.getId(), Map.of()).get(SettlementPayee.CREATOR);
            SettlementStatus status = SettlementPartyViews.viewerStatus(s, mine);
            LocalDate payoutDate = null;
            String payoutDateKind = null;
            if (mine != null && mine.getStatus() == PayoutStatus.PAID && mine.getPaidAt() != null) {
                payoutDate = KstDates.toKstDate(mine.getPaidAt());
                payoutDateKind = "PAID";
            } else if (mine != null && mine.getDueDate() != null && (mine.getStatus() == PayoutStatus.SCHEDULED
                    || mine.getStatus() == PayoutStatus.REQUESTED)) {
                payoutDate = mine.getDueDate();
                payoutDateKind = "SCHEDULED";
            } else if (mine != null && mine.getStatus() == PayoutStatus.FAILED) {
                payoutDateKind = "RETRY"; // 「재지급 예정」(Z-8 ①)
            }
            return new CreatorSettlementDto.ListItem(s.getId(), s.getSettlementNumber(), s.getGroupBuyId(),
                    s.getContract().getTitle(), s.getMarket().getMarketName(), s.getConfirmedSalesAmount(),
                    s.getRewardAmount(), s.getCreatorVatAmount(), s.getCreatorPayoutAmount(), status, status.partyLabel(), status.getTone(), payoutDate,
                    payoutDateKind, holdViews.of(s, mine), receipts.get(s.getId()));
        }).toList(), page);
    }

    // ------------------------------------------------------------------ 요약(2-3)

    public CreatorSettlementDto.Summary getSummary(String creatorEmail) {
        return summarize(resolveCreator(creatorEmail));
    }

    /** 요약 — 스튜디오 홈 리워드 카드(1017 설계서 5-1 {@code reward})도 같은 값을 쓴다. */
    public CreatorSettlementDto.Summary summarize(Creator creator) {
        LocalDateTime now = LocalDateTime.now();
        Map<SettlementStatus, Long> counts = SettlementPartyViews.partyStatusCounts(
                settlementRepository.countPartyStatusForCreator(creator.getId()));
        long paidCount = 0, paidAmount = 0, scheduledCount = 0, scheduledAmount = 0, retryCount = 0;
        LocalDate nearest = null;
        for (Object[] row : payoutRepository.aggregateForCreator(creator.getId(), SettlementPayee.CREATOR)) {
            PayoutStatus status = (PayoutStatus) row[0];
            long count = ((Number) row[1]).longValue();
            long amount = ((Number) row[2]).longValue();
            switch (status) {
                case PAID -> {
                    paidCount += count;
                    paidAmount += amount;
                }
                case FAILED -> {
                    // 지급 실패 = 다시 보낼 돈 — 지급 예정에 넣는다(Z-8 ①). 날짜는 운영팀 재지급 때 정해진다.
                    scheduledCount += count;
                    scheduledAmount += amount;
                    retryCount += count;
                }
                case SCHEDULED, REQUESTED, BLOCKED -> {
                    scheduledCount += count;
                    scheduledAmount += amount;
                    LocalDate due = (LocalDate) row[3];
                    if (status != PayoutStatus.BLOCKED && due != null && (nearest == null || due.isBefore(nearest))) {
                        nearest = due;
                    }
                }
                default -> {
                }
            }
        }
        List<Object[]> reviewRows = settlementRepository.reviewWindowForCreator(creator.getId(), now);
        Object[] review = reviewRows.isEmpty() ? null : reviewRows.get(0);
        long openReview = review == null ? 0 : ((Number) review[0]).longValue();
        LocalDateTime nearestDueAt = review == null ? null : (LocalDateTime) review[1];
        return new CreatorSettlementDto.Summary(SettlementPartyDto.Kpi.of(paidAmount, paidCount),
                new CreatorSettlementDto.ScheduledKpi(scheduledCount == 0 ? null : scheduledAmount, scheduledCount,
                        nearest, retryCount),
                new CreatorSettlementDto.ReviewingKpi(counts.get(SettlementStatus.REVIEWING), nearestDueAt),
                new CreatorSettlementDto.CountKpi(counts.get(SettlementStatus.ADJUSTING)),
                new SettlementPartyDto.StatusCounts(counts.get(SettlementStatus.REVIEWING),
                        counts.get(SettlementStatus.ADJUSTING), counts.get(SettlementStatus.PAYOUT_SCHEDULED),
                        counts.get(SettlementStatus.PAID), counts.get(SettlementStatus.PAYOUT_FAILED)),
                openReview + blocks.taxInvoiceAttentionCount(creator.getId()),
                payoutRepository.existsBlockedByUnverifiedTaxInvoice(creator.getId()) ? PAYOUT_CONDITION_TAX_INVOICE : null);
    }

    // ------------------------------------------------------------------ 상세(2-4)

    public CreatorSettlementDto.Detail getDetail(String creatorEmail, Long settlementId) {
        Creator me = resolveCreator(creatorEmail);
        Settlement s = loadOwned(settlementId, me);
        LocalDateTime now = LocalDateTime.now();
        boolean confirmed = s.getStatus().isConfirmed();
        Map<SettlementPayee, SettlementPayout> payouts = views.payoutsOf(s.getId());
        SettlementPayout mine = payouts.get(SettlementPayee.CREATOR);
        SettlementStatus status = SettlementPartyViews.viewerStatus(s, mine);
        PayoutHoldView hold = holdViews.of(s, mine);
        SettlementPartyDto.AdjustmentBlock adjustment = blocks.adjustmentOf(s);
        List<SettlementPartyViews.RewardRate> rates = views.rewardRatesOf(List.of(s.getId())).get(s.getId());

        LocalDate payoutDueDate = null;
        String payoutDueNote = null;
        if (confirmed && mine != null) {
            if (mine.getStatus() == PayoutStatus.BLOCKED) {
                // 보류 사유를 따른다 — 사업자라도 정지 · 계좌 확인 보류면 세금계산서 문구가 아니다(56 A2).
                payoutDueNote = blocks.blockedNote(s, hold, properties.getPayoutBusinessDays());
            } else {
                payoutDueDate = mine.getDueDate();
                payoutDueNote = views.payoutBasis(s.getId());
            }
        }
        LocalDateTime paidAt = mine != null && mine.getStatus() == PayoutStatus.PAID ? mine.getPaidAt() : null;

        CreatorSettlementDto.Review review = s.getStatus() != SettlementStatus.REVIEWING ? null
                : new CreatorSettlementDto.Review(s.isInReviewWindow(now) && adjustment == null, s.getReviewDueAt());
        CreatorSettlementDto.Withholding withholding = s.isBusinessCreator() ? null
                : new CreatorSettlementDto.Withholding(platformName(),
                s.getWithholdingAgent() == null ? null : s.getWithholdingAgent().name(),
                s.getWithholdingAgent() == null ? null : s.getWithholdingAgent().getLabel(), s.getWithholdingAmount(),
                s.getWithholdingIncomeAmount(), s.getWithholdingLocalAmount(),
                status == SettlementStatus.PAID && blocks.receiptAvailable(s),
                paidAt != null ? "징수액" : "징수 예정액");

        Page<SettlementItem> preview = itemRepository.findPageBySettlementId(s.getId(), PageRequest.of(0, PREVIEW_SIZE));
        return new CreatorSettlementDto.Detail(
                new CreatorSettlementDto.SettlementHeader(s.getId(), s.getSettlementNumber(), s.getGroupBuyId(),
                        s.getContract().getTitle(), s.getMarket().getMarketName(), s.getMarketId(),
                        s.getPeriodStartAt(), s.getPeriodEndAt(), status, status.partyLabel(), status.getTone(),
                        s.getCreatorBusinessType(), s.getCreatorTaxType(), s.getEvidenceTypeOrDefault(),
                        s.getEvidenceTypeOrDefault().getLabel(), s.requiresTaxInvoice(), s.requiresCashReceipt(), hold),
                new CreatorSettlementDto.Timeline(s.getCreatedAt(), s.getOrdersClosedAt(), s.getReviewDueAt(),
                        s.getConfirmedAt(), s.getConfirmReason(),
                        s.getConfirmReason() == null ? null : s.getConfirmReason().getLabel(), payoutDueDate,
                        payoutDueNote, paidAt),
                review, breakdown(s, rates, views.unitRewardsOf(s.getId())),
                new CreatorSettlementDto.Payouts(!confirmed, payoutRows(s, payouts, hold)),
                payment(s, mine, payoutDueDate, payoutDueNote), adjustment, withholding,
                s.requiresTaxInvoice() && confirmed ? blocks.taxInvoiceOf(s) : null,
                s.requiresCashReceipt() && confirmed ? blocks.cashReceiptOf(s) : null,
                new CreatorSettlementDto.Items(preview.getContent().stream().map(CreatorSettlementQueryService::item)
                        .toList(), preview.getTotalElements(), confirmed),
                SettlementPartyViews.payoutFailure(mine), views.payoutForecast(s, mine));
    }

    private static CreatorSettlementDto.Breakdown breakdown(Settlement s, List<SettlementPartyViews.RewardRate> rates,
                                                            List<SettlementPartyDto.UnitReward> unitRewards) {
        return new CreatorSettlementDto.Breakdown(s.getGrossOrderAmount(),
                new SettlementPartyDto.AmountCount(s.getCancelDeduction(), s.getCancelCount()),
                new SettlementPartyDto.AmountCount(s.getReturnDeduction(), s.getReturnCount()),
                new SettlementPartyDto.AmountCount(s.getDeliveryExceptionDeduction(), s.getDeliveryExceptionCount()),
                s.getConfirmedSalesAmount(), SettlementPartyViews.rewardRateLabel(rates),
                SettlementPartyViews.distinctByProduct(rates).stream()
                        .map(rate -> new CreatorSettlementDto.ProductRate(rate.productName(), rate.rate())).toList(), unitRewards,
                s.getOriginalRewardAmount(), s.getRewardAmount(), s.getWithholdingIncomeRate(),
                s.getWithholdingLocalRate(),
                s.getWithholdingAmount(), s.getWithholdingIncomeAmount(), s.getWithholdingLocalAmount(),
                s.getRewardVatRate(), s.getCreatorVatAmount(), s.getCreatorPayoutAmount());
    }

    /**
     * 지급 경로 — 내 행 첫 줄. 브랜드 몫 · 결제 수수료(브랜드 · 플랫폼 행 금액)는 내리지 않는다(개편정리 2026-12-09 2-2). 지급 실패는 행마다
     * 「지급 실패 · 재지급 예정」으로 보인다(2026-11-10).
     */
    private List<CreatorSettlementDto.PayoutRow> payoutRows(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                                            PayoutHoldView myHold) {
        String withholdingRate = SettlementPartyViews.percent(
                s.getWithholdingIncomeRate().add(s.getWithholdingLocalRate()).movePointRight(2));
        return List.of(SettlementPayee.CREATOR, SettlementPayee.BRAND, SettlementPayee.PLATFORM).stream()
                .filter(payouts::containsKey)
                .map(payee -> {
                    SettlementPayout payout = payouts.get(payee);
                    boolean mine = payee == SettlementPayee.CREATOR;
                    // 지급 실패는 누구 행이든 그대로 보인다(2026-11-10 — 이전에는 남의 행을 「지급 예정」으로 접었다).
                    PayoutStatus shown = payout.getStatus();
                    String name = switch (payee) {
                        case CREATOR -> s.getCreator().getShowroomName();
                        case BRAND -> s.getMarket().getMarketName();
                        case PLATFORM -> platformName();
                    };
                    String note = switch (payee) {
                        case CREATOR -> s.requiresCashReceipt()
                                ? "리워드 %,d 전액 · 현금영수증".formatted(s.getRewardAfterClawback())
                                : s.isBusinessCreator() && s.isRewardVatInclusive()
                                ? "리워드 %,d(부가세 %,d 포함)".formatted(s.getRewardAfterClawback(), s.getCreatorVatAmount())
                                : s.isBusinessCreator()
                                ? "리워드 %,d + 부가세 %,d".formatted(s.getRewardAfterClawback(), s.getCreatorVatAmount())
                                : "리워드 %,d − 소득세 %,d − 지방소득세 %,d".formatted(s.getRewardAfterClawback(),
                                        s.getWithholdingIncomeAmount(), s.getWithholdingLocalAmount());
                        case BRAND -> null;
                        case PLATFORM -> s.isRewardVatInclusive() ? "플랫폼 수수료"
                                : s.isBusinessCreator() ? "부가세는 인플루언서에게 지급" : "플랫폼 신고 · 납부";
                    };
                    LocalDate date = shown == PayoutStatus.PAID && payout.getPaidAt() != null
                            ? KstDates.toKstDate(payout.getPaidAt()) : payout.getDueDate();
                    return new CreatorSettlementDto.PayoutRow(payee, payee.getLabel(), name,
                            mine ? Long.valueOf(payout.getAmount()) : null, note,
                            shown, statusLabel(s, payee, shown, date, myHold), date,
                            mine ? myHold : null);
                }).toList();
    }

    private String statusLabel(Settlement s, SettlementPayee payee, PayoutStatus status, LocalDate date,
                               PayoutHoldView myHold) {
        String day = date == null ? "" : date.format(SettlementSchedule.DAY) + " ";
        return switch (status) {
            case WAITING -> "확인 기간 후 지급";
            case HELD -> "보류 중";
            case BLOCKED -> payee == SettlementPayee.CREATOR ? blocks.blockedLabel(s, myHold) : "지급 보류";
            case SCHEDULED, REQUESTED -> day + "지급 예정";
            case PAID -> day + "지급 완료";
            case FAILED -> showroomz.api.seller.settlement.service.SellerSettlementQueryService.FAILED_LABEL;
            case NOT_APPLICABLE -> "—";
        };
    }

    /** 입금 계좌 — 지시 후엔 내 행 스냅샷, 지시 전엔 현재 계좌 · 예금주는 실명. 계좌가 비어 있으면(온보딩 미완료) null. */
    private CreatorSettlementDto.Payment payment(Settlement s, SettlementPayout mine, LocalDate dueDate, String dueNote) {
        boolean paid = mine != null && mine.getStatus() == PayoutStatus.PAID;
        if (mine != null && mine.hasAccountSnapshot()) {
            return new CreatorSettlementDto.Payment(mine.getBankName(), views.maskedSnapshotAccount(mine),
                    mine.getAccountHolder(), dueDate, dueNote, paid ? mine.getPaidAt() : null,
                    paid ? mine.getPgReference() : null);
        }
        Creator creator = s.getCreator();
        if (creator.getAccountNumber() == null || creator.getAccountNumber().isBlank()) {
            return null;
        }
        return new CreatorSettlementDto.Payment(creator.getBankName(),
                SettlementAccountMasker.mask(creator.getAccountNumber()), creator.getRealName(), dueDate, dueNote,
                null, null);
    }

    // ------------------------------------------------------------------ 명세(2-5 · 4-1)

    public PageResponse<CreatorSettlementDto.Item> getItems(String creatorEmail, Long settlementId,
                                                            PagingRequest paging) {
        Settlement s = loadOwned(settlementId, resolveCreator(creatorEmail));
        Page<SettlementItem> page = itemRepository.findPageBySettlementId(s.getId(), pageable(paging));
        return new PageResponse<>(page.getContent().stream().map(CreatorSettlementQueryService::item).toList(), page);
    }

    public SettlementStatementExcel.File downloadItems(String creatorEmail, Long settlementId) {
        Settlement s = loadOwned(settlementId, resolveCreator(creatorEmail));
        SettlementStatementExcel.requireDownloadable(s);
        return statementExcel.write(s, itemRepository.findAllBySettlementId(s.getId()),
                SettlementStatementColumn.Surface.STUDIO);
    }

    private static CreatorSettlementDto.Item item(SettlementItem i) {
        return new CreatorSettlementDto.Item(i.getOrderNumber(), i.getProductName(), i.getOptionName(),
                i.getQuantity(), i.getSettledQuantity(), i.getPaidAmount(), i.getStatus(), i.getStatus().getLabel(),
                i.getSettledAmount(), i.getRewardRate(), i.getUnitReward(), i.getRewardAmount());
    }

    private static Pageable pageable(PagingRequest paging) {
        PagingRequest request = paging == null ? new PagingRequest() : paging;
        if (request.getSize() < 1 || request.getSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "size 는 1 ~ 100 이어야 합니다.");
        }
        return PageRequest.of(Math.max(0, request.getPage() - 1), request.getSize());
    }
}
