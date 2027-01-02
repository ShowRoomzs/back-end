package showroomz.api.admin.settlement.service;

import showroomz.api.common.settlement.service.BrandTaxInvoiceRecipient;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.settlement.dto.AdminSettlementDto;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.api.common.settlement.service.SettlementClawbackViews;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.settlement.adjustment.port.SettlementAdjustmentPort;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader.AdjustmentSummary;
import showroomz.domain.settlement.adjustment.type.SettlementParty;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementHistory;
import showroomz.domain.settlement.entity.SettlementItem;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementHistoryRepository;
import showroomz.domain.settlement.repository.SettlementItemRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.service.PayoutBlockPolicy;
import showroomz.domain.settlement.service.SettlementPayoutTransitions;
import showroomz.domain.settlement.type.ClawbackSide;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementActorType;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.utils.PersonalDataCipher;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 07b 상세 조립(44 어드민 설계서 7-4) — 블록마다 원천이 다르다(정산 행 · 수취자 행 · 명세 · 이력 · 조정 협의 · 계약).
 * {@link #actions} 판정은 이 한 곳이고 커맨드가 다시 검사한다(거래 관리와 같은 규칙).
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminSettlementDetailAssembler {

    private static final int ITEM_PREVIEW_SIZE = 5;
    /** 재발송비 건수 — 정산 생성과 같은 상태(결제 · 환불액 차감 · SettlementGenerationService). */
    private static final java.util.Set<showroomz.domain.order.type.ClaimChargeStatus> RESHIP_CHARGE_STATUSES =
            java.util.EnumSet.of(showroomz.domain.order.type.ClaimChargeStatus.PAID,
                    showroomz.domain.order.type.ClaimChargeStatus.DEDUCTED);

    private final showroomz.domain.settlement.repository.SettlementClawbackRepository clawbackRepository;
    private final SettlementItemRepository itemRepository;
    private final SettlementHistoryRepository historyRepository;
    private final SettlementPartyViews views;
    private final SettlementAdjustmentReader adjustmentReader;
    private final SettlementAdjustmentPort adjustmentPort;
    private final SettlementPayoutTransitions payoutTransitions;
    private final PayoutBlockPolicy blockPolicy;
    private final AdminOperatorResolver operators;
    private final PersonalDataCipher cipher;
    private final SettlementProperties properties;
    private final SettlementTaxDocumentRepository documentRepository;
    private final SettlementClawbackViews clawbackViews;
    private final showroomz.domain.order.repository.OrderClaimChargeRepository chargeRepository;
    private final showroomz.domain.order.repository.OrderClaimFreightAdjustmentRepository freightRepository;
    private final showroomz.global.config.properties.CompanyProperties company;
    private final showroomz.domain.settlement.repository.SettlementPayoutRepository payoutRepository;
    private final showroomz.domain.member.brand.repository.BrandSanctionRepository brandSanctionRepository;
    private final showroomz.domain.member.creator.repository.CreatorSanctionRepository creatorSanctionRepository;

    public AdminSettlementDto.Detail detail(Settlement s, showroomz.api.admin.common.AdminPrivacySessions.View privacy) {
        boolean confirmed = s.getStatus().isConfirmed();
        Map<SettlementPayee, SettlementPayout> payouts = views.payoutsOf(s.getId());
        AdjustmentSummary adjustment = adjustmentReader.findBySettlementId(s.getId()).orElse(null);
        Object[] totals = first(itemRepository.totalsOf(s.getId()));
        List<SettlementTaxDocument> documents = documentRepository.findBySettlementIdOrderByIdAsc(s.getId());
        long orderCount = totals == null ? 0 : ((Number) totals[3]).longValue();
        return new AdminSettlementDto.Detail(s.getId(), s.getSettlementNumber(), s.getStatus(),
                s.getStatus().getLabel(), s.getStatus().getTone(),
                new AdminSettlementDto.Overview(s.getGroupBuyId(), s.getGroupBuy().getGroupBuyNumber(),
                        s.getContract().getTitle(), s.getContractId(), s.getMarketId(), s.getMarket().getMarketName(),
                        s.getCreatorId(), s.getCreator().getShowroomName(), s.getCreatorBusinessType(),
                        s.getPeriodStartAt(), s.getPeriodEndAt(), s.getOrdersClosedAt(), s.getCreatedAt(),
                        orderCount, orderCount),
                stage(s, adjustment), breakdown(s), clawbacksApplied(s), adjustment(s, adjustment),
                confirmed ? payouts(s, payouts, privacy.unmasked()) : null, AdminSettlementDto.Unmask.of(privacy),
                taxDocuments(s, documents), fixedFee(s.getContract()),
                items(s, totals), rail(s, payouts, adjustment), actions(s, payouts, documents), history(s));
    }

    /** 20b 이슈 패널 보강(7-9) — 상세의 rail + adjustment. */
    public AdminSettlementDto.ByThread byThread(Settlement s, AdjustmentSummary adjustment) {
        return new AdminSettlementDto.ByThread(s.getId(), s.getSettlementNumber(),
                rail(s, views.payoutsOf(s.getId()), adjustment), adjustment(s, adjustment));
    }

    // ------------------------------------------------------------------ 블록

    private static AdminSettlementDto.Stage stage(Settlement s, AdjustmentSummary adjustment) {
        String current = switch (s.getStatus()) {
            case REVIEWING -> "REVIEW";
            case ADJUSTING -> "ADJUSTMENT";
            case PAYOUT_SCHEDULED, PAYOUT_FAILED -> "CONFIRMED";
            case PAID -> "PAID";
        };
        return new AdminSettlementDto.Stage(current, s.getStatus().isConfirmed() && adjustment == null);
    }

    private AdminSettlementDto.Breakdown breakdown(Settlement s) {
        AdminSettlementDto.BrandAxis brand = new AdminSettlementDto.BrandAxis(s.getGrossOrderAmount(),
                new SettlementPartyDto.AmountCount(s.getCancelDeduction(), s.getCancelCount()),
                new SettlementPartyDto.AmountCount(s.getReturnDeduction(), s.getReturnCount()),
                new SettlementPartyDto.AmountCount(s.getDeliveryExceptionDeduction(), s.getDeliveryExceptionCount()),
                s.getConfirmedSalesAmount(),
                new AdminSettlementDto.PgFee(s.getPgFeeRate(), s.getPgFeeAmount(), properties.isPgFeeRateProvisional()),
                new AdminSettlementDto.PlatformFee(s.getPlatformFeeRate(), s.getPlatformFeeAmount(),
                        properties.getPlatformFeeNormalRate()),
                s.getOriginalRewardAmount(), s.getRewardAmount(),
                new AdminSettlementDto.RateAmount(s.getRewardVatRate(), s.getRewardVatAmount()),
                reshipFee(s),
                s.getConsumerDeliveryFeeAmount(),
                new SettlementPartyDto.AmountCount(s.getReturnDeductionFeeAmount(), s.getReturnDeductionCount()),
                freightAdjustment(s),
                s.getBrandPayoutBeforeClawback(), s.getBrandClawbackAmount(), s.getBrandPayoutAmount(),
                s.getWithholdingAmount(), s.getBrandDepositAmount());
        AdminSettlementDto.CreatorAxis creator = new AdminSettlementDto.CreatorAxis(s.getCreatorBusinessType(),
                s.getRewardAmount(), s.getRewardClawbackAmount(),
                s.isBusinessCreator() ? null : new AdminSettlementDto.Withholding(s.getWithholdingAmount(),
                        s.getWithholdingIncomeRate(), s.getWithholdingLocalRate(),
                        s.getWithholdingIncomeAmount(), s.getWithholdingLocalAmount(),
                        s.getWithholdingAgent() == null ? showroomz.domain.settlement.type.WithholdingAgent.BRAND : s.getWithholdingAgent()),
                s.getCreatorVatAmount(), s.getCreatorPayoutAmount(), s.getCreatorTaxType(), s.getEvidenceTypeOrDefault());
        return new AdminSettlementDto.Breakdown(brand, creator, s.getPlatformShareAmount(), rewardRateLabel(s),
                views.unitRewardsOf(s.getId()));
    }

    /** 재발송비 — 정산 행은 합계만 들어 건수를 청구 종류별로 조회해 나눈다(58 계획 5-16 · 생성과 같은 결제 · 차감 상태). */
    private AdminSettlementDto.ReshipFee reshipFee(Settlement s) {
        java.util.Map<showroomz.domain.order.type.ClaimChargeType, Long> byType =
                new java.util.EnumMap<>(showroomz.domain.order.type.ClaimChargeType.class);
        for (Object[] row : chargeRepository.countByGroupBuyAndType(s.getGroupBuyId(), RESHIP_CHARGE_STATUSES)) {
            byType.put((showroomz.domain.order.type.ClaimChargeType) row[0], ((Number) row[1]).longValue());
        }
        return new AdminSettlementDto.ReshipFee(s.getReshipFeeAmount(), s.getReshipCount(),
                byType.getOrDefault(showroomz.domain.order.type.ClaimChargeType.EXCHANGE_RESHIP, 0L),
                byType.getOrDefault(showroomz.domain.order.type.ClaimChargeType.REJECT_RESHIP, 0L),
                byType.getOrDefault(showroomz.domain.order.type.ClaimChargeType.OVERTURN_RESHIP, 0L));
    }

    /** ± 운임 정산 — 이 정산에 반영된 운임 정산 행을 클레임별 줄로(58 계획 5-17). 추가 결제분(CHARGE)은 재발송비 줄이라 빠진다. */
    private AdminSettlementDto.FreightAdjustment freightAdjustment(Settlement s) {
        List<AdminSettlementDto.FreightItem> items = freightRepository.findByAppliedSettlementIdOrderByIdAsc(s.getId()).stream()
                .filter(row -> row.getSettledVia() != showroomz.domain.order.type.FreightSettledVia.CHARGE)
                .map(row -> new AdminSettlementDto.FreightItem(row.getClaimId() == null ? null : "CLM-" + row.getClaimId(),
                        row.getDirection().name(), row.signedAmount()))
                .toList();
        return new AdminSettlementDto.FreightAdjustment(s.getFreightAdjustmentAmount(), s.getFreightAdjustmentCount(), items);
    }

    /** 리워드율 표기(기-11 · 58 계획 5-18) — 계약 상품의 율이 하나면 「10%」, 여럿이면 「상품별」. 1개당 금액으로 적은 계약이면 null. */
    static String rewardRateLabel(Settlement s) {
        List<java.math.BigDecimal> rates = s.getContract().getItems().stream()
                .map(showroomz.domain.contract.entity.ContractItem::getRewardRate).filter(Objects::nonNull)
                .map(java.math.BigDecimal::stripTrailingZeros).distinct().toList();
        if (rates.isEmpty()) {
            return null;
        }
        return rates.size() == 1 ? rates.get(0).toPlainString() + "%" : "상품별";
    }

    /** 플랫폼 표기 — 운영사 상호(company.name · 기-35 「쇼룸즈」 · 58 계획 5-19). */
    private String platformName() {
        return company.getName() == null || company.getName().isBlank() ? "쇼룸즈" : company.getName().trim();
    }

    /** 차감 반영(D3) — 이 정산에서 회수한 차감을 번호별로 측 합. */
    private List<AdminSettlementDto.AppliedClawback> clawbacksApplied(Settlement s) {
        Map<String, List<SettlementClawbackViews.Row>> byNumber = new java.util.LinkedHashMap<>();
        clawbackViews.appliedTo(s.getId()).forEach(row ->
                byNumber.computeIfAbsent(row.clawback().getClawbackNumber(), k -> new java.util.ArrayList<>()).add(row));
        return byNumber.entrySet().stream().map(entry -> {
            SettlementClawbackViews.Row head = entry.getValue().get(0);
            long brand = entry.getValue().stream().filter(r -> r.clawback().getSide() == ClawbackSide.BRAND)
                    .mapToLong(r -> r.clawback().getAmount()).sum();
            long creator = entry.getValue().stream().filter(r -> r.clawback().getSide() == ClawbackSide.CREATOR)
                    .mapToLong(r -> r.clawback().getAmount()).sum();
            return new AdminSettlementDto.AppliedClawback(entry.getKey(),
                    head.origin() == null ? null : head.origin().getSettlementNumber(), head.orderNumber(),
                    head.productName(), head.reasonLabel(), brand, creator);
        }).toList();
    }

    private AdminSettlementDto.Adjustment adjustment(Settlement s, AdjustmentSummary a) {
        if (a == null) {
            return null;
        }
        String brandName = s.getMarket().getMarketName();
        String showroomName = s.getCreator().getShowroomName();
        return new AdminSettlementDto.Adjustment(a.adjustmentId(), a.threadId(), a.status().name(),
                a.status().getLabel(), a.requesterType().name(), a.openedAt(), a.deadlineAt(),
                a.remainingBusinessDays(), a.originalRewardAmount(), a.maxRewardAmount(), a.agreedRewardAmount(),
                a.finalRewardAmount(), a.closedAt(),
                a.proposals().stream().map(p -> {
                    SettlementAdjustmentPort.AmountPreview preview = adjustmentPort.preview(s.getId(), p.rewardAmount());
                    return new AdminSettlementDto.AdjustmentProposal(p.proposalId(), p.seq(), p.proposerType().name(),
                            p.proposerType() == SettlementParty.SELLER ? brandName : showroomName, p.proposedAt(),
                            p.rewardAmount(), p.reason(), p.status().name(), p.status().getLabel(), p.respondedAt(),
                            new AdminSettlementDto.ProposalPreview(preview.creatorNetAmount(),
                                    preview.brandPayoutAmount()));
                }).toList());
    }

    private AdminSettlementDto.Payouts payouts(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                               boolean unmasked) {
        List<AdminSettlementDto.Payout> rows = List.of(SettlementPayee.BRAND, SettlementPayee.CREATOR,
                        SettlementPayee.PLATFORM).stream()
                .filter(payouts::containsKey)
                .map(payee -> payout(s, payouts.get(payee), unmasked))
                .toList();
        long payoutTotal = payouts.values().stream().mapToLong(SettlementPayout::getAmount).sum();
        // 원천징수액은 브랜드 행에 실려 나간다(AI-31). 그 전에 지시된 행은 브랜드 몫만이라 원천징수액을 따로 더한다.
        SettlementPayout brandRow = payouts.get(SettlementPayee.BRAND);
        boolean carried = brandRow != null && s.getWithholdingAmount() > 0
                && brandRow.getAmount() == s.getBrandDepositAmount();
        long total = payoutTotal + s.getPgFeeAmount() + (carried ? 0 : s.getWithholdingAmount());
        // 생성 검산(SettlementCalculator.verify)과 같은 식 — 1021 6-1 「반품 시 차감한 최초 배송비 · ± 운임 정산」도 재원이다.
        long inflow = s.getConfirmedSalesAmount() + s.getReshipFeeAmount() + s.getConsumerDeliveryFeeAmount()
                + s.getReturnDeductionFeeAmount() + s.getFreightAdjustmentAmount();
        return new AdminSettlementDto.Payouts(rows, s.getPgFeeAmount(),
                new AdminSettlementDto.Check(total, inflow, s.getConfirmedSalesAmount(), s.getWithholdingAmount(),
                        total == inflow));
    }

    /** 계좌 — 스냅샷(브랜드는 확정 시점 · 인플루언서는 지시 시점)이 있으면 그것, 없으면 회원 정보의 현재 계좌. 해제 전에는 가린 값(AF-2). */
    private AdminSettlementDto.Payout payout(Settlement s, SettlementPayout p, boolean unmasked) {
        String bankName;
        String accountNumber;
        String holder;
        String source;
        SettlementPayoutTransitions.Account profile = p.getPayee() == SettlementPayee.PLATFORM ? null
                : payoutTransitions.currentAccount(s, p.getPayee());
        if (p.hasAccountSnapshot()) {
            bankName = p.getBankName();
            accountNumber = cipher.decryptOrNull(p.getAccountNumberEnc());
            holder = p.getAccountHolder();
            source = "SNAPSHOT";
        } else if (p.getPayee() == SettlementPayee.PLATFORM) {
            bankName = null;
            accountNumber = null;
            holder = platformName();
            source = "NONE";
        } else {
            SettlementPayoutTransitions.Account current = profile;
            bankName = current.bankName();
            accountNumber = current.accountNumber();
            holder = current.holder();
            source = current.isMissing() ? "NONE" : "CURRENT_PROFILE";
        }
        return new AdminSettlementDto.Payout(p.getId(), p.getPayee(), p.getPayee().getLabel(), payeeName(s, p.getPayee()),
                p.getAmount(), bankName, account(accountNumber, unmasked), holder, source, p.getStatus(), p.getStatus().getLabel(),
                p.getStatus().getTone(), p.getDueDate(), p.getRequestedAt(), p.getPaidAt(), p.getFailedAt(),
                p.getFailCode(), p.getFailReason(), p.getPgReference(), p.getAttempt(), p.getPgProvider(), p.getPgPayoutDate(),
                p.getPayoutGroupId() == null ? null : (int) payoutRepository.countSettlementsInGroup(p.getPayoutGroupId()),
                profile == null || profile.isMissing() ? null
                        : new AdminSettlementDto.ProfileAccount(profile.bankName(),
                                account(profile.accountNumber(), unmasked), profile.holder()));
    }

    private static String account(String accountNumber, boolean unmasked) {
        return unmasked ? accountNumber : showroomz.api.admin.common.AdminMemberMasker.maskAccountNumberTail(accountNumber);
    }

    private static AdminSettlementDto.FixedFee fixedFee(Contract contract) {
        if (contract == null) {
            return null;
        }
        return new AdminSettlementDto.FixedFee(contract.getId(), contract.getFixedFeeAmount(),
                contract.getFixedFeeTrigger() == null ? null : contract.getFixedFeeTrigger().name(),
                contract.getFixedFeeTrigger() == null ? null : contract.getFixedFeeTrigger().getLabel());
    }

    private AdminSettlementDto.Items items(Settlement s, Object[] totals) {
        List<SettlementItem> preview = itemRepository.findPageBySettlementId(s.getId(),
                PageRequest.of(0, ITEM_PREVIEW_SIZE)).getContent();
        long paid = totals == null ? 0 : ((Number) totals[0]).longValue();
        long settled = totals == null ? 0 : ((Number) totals[1]).longValue();
        long itemReward = totals == null ? 0 : ((Number) totals[2]).longValue();
        return new AdminSettlementDto.Items(itemRepository.countBySettlementId(s.getId()), s.getReturnCount(),
                s.getReshipCount(), preview.stream().map(AdminSettlementDetailAssembler::item).toList(),
                new AdminSettlementDto.ItemsFooter(paid, settled, itemReward, s.getRewardAmount()));
    }

    static AdminSettlementDto.Item item(SettlementItem i) {
        return new AdminSettlementDto.Item(i.getId(), i.getOrderId(), i.getDeliveryGroupId(), i.getOrderNumber(),
                i.getSubOrderNumber(), i.getConsumerNameMasked(), i.getProductName(), i.getOptionName(),
                i.getQuantity(), i.getReturnedQuantity(), i.getSettledQuantity(), i.getUnitPrice(), i.getPaidAmount(),
                i.getStatus(), i.getStatus().getLabel(), i.getSettledAmount(), i.getRewardRate(), i.getUnitReward(), i.getRewardAmount());
    }

    private AdminSettlementDto.Rail rail(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                         AdjustmentSummary adjustment) {
        boolean confirmed = s.getStatus().isConfirmed();
        SettlementPayout creatorPayout = payouts.get(SettlementPayee.CREATOR);
        List<AdminSettlementDto.BlockReason> blockReasons = new java.util.ArrayList<>();
        if (confirmed && creatorPayout != null && creatorPayout.getStatus() == PayoutStatus.BLOCKED) {
            blockPolicy.blockReasons(s).forEach(r -> blockReasons.add(new AdminSettlementDto.BlockReason(r.name(), r.getLabel())));
        }
        // PG 셀러 사유(토스 설계서 4-3 · 본인인증 · KYC 포함)는 수취자 행의 fail_code 로 남는다 — 브랜드 행도 보류될 수 있다.
        for (SettlementPayout p : payouts.values()) {
            if (p.getStatus() == PayoutStatus.BLOCKED && p.getFailCode() != null) {
                showroomz.domain.settlement.type.PayoutBlockReason.fromCode(p.getFailCode())
                        .filter(r -> blockReasons.stream().noneMatch(b -> b.code().equals(r.name())))
                        .ifPresent(r -> blockReasons.add(new AdminSettlementDto.BlockReason(r.name(),
                                p.getPayee().getLabel() + " · " + r.getLabel())));
            }
        }
        SettlementPayout failed = s.getStatus() != SettlementStatus.PAYOUT_FAILED ? null
                : payouts.values().stream().filter(p -> p.getStatus() == PayoutStatus.FAILED)
                .min(Comparator.comparing(SettlementPayout::getFailedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(null);
        Suspension suspension = suspension(s, payouts);
        return new AdminSettlementDto.Rail(s.getStatus(), s.getStatus().getLabel(), s.getStatus().getTone(),
                s.getConfirmedSalesAmount(), s.getBrandDepositAmount(), s.getCreatorPayoutAmount(), s.getReviewDueAt(),
                adjustment == null ? null : adjustment.deadlineAt(), s.getConfirmedAt(), s.getConfirmReason(),
                s.getConfirmReason() == null ? null : s.getConfirmReason().getLabel(), s.getPayoutDueDate(),
                confirmed ? views.payoutBasis(s.getId()) : null, s.getPaidAt(), blockReasons,
                failed == null ? null : new AdminSettlementDto.FailedPayout(failed.getId(), failed.getPayee(),
                        failed.getPayee().getLabel(), failed.getAmount(), failed.getFailedAt(), failed.getFailCode(),
                        failed.getFailReason(), failed.getAttempt(), properties.getPayoutRetryLimit()),
                suspension == null ? null : suspension.payee(), suspension == null ? null : suspension.reasonLabel(),
                suspension == null ? null : suspension.suspendedByName(), suspension == null ? null : suspension.suspendedAt());
    }

    private record Suspension(SettlementPayee payee, String reasonLabel, String suspendedByName, java.time.LocalDateTime suspendedAt) {
    }

    /**
     * 정지 보류의 출처(통합 요청 C9 · 어-18) — 수취자 행이 BRAND_SUSPENDED · CREATOR_SUSPENDED 로 보류 중이면 그 회원의 열린 정지 행.
     * 브랜드가 먼저다. 정지가 이미 풀렸으면(행은 다음 배치가 푼다) null.
     */
    private Suspension suspension(Settlement s, Map<SettlementPayee, SettlementPayout> payouts) {
        if (blockedBy(payouts.get(SettlementPayee.BRAND), showroomz.domain.settlement.type.PayoutBlockReason.BRAND_SUSPENDED)
                && s.getMarketId() != null) {
            var open = brandSanctionRepository.findByMarketIdAndReleasedAtIsNull(s.getMarketId()).orElse(null);
            if (open != null) {
                return new Suspension(SettlementPayee.BRAND, open.getReason() == null ? null : open.getReason().getLabel(),
                        open.getSuspendedByName(), open.getSuspendedAt());
            }
        }
        if (blockedBy(payouts.get(SettlementPayee.CREATOR), showroomz.domain.settlement.type.PayoutBlockReason.CREATOR_SUSPENDED)
                && s.getCreatorId() != null) {
            var open = creatorSanctionRepository.findByCreatorIdAndReleasedAtIsNull(s.getCreatorId()).orElse(null);
            if (open != null) {
                return new Suspension(SettlementPayee.CREATOR, open.getReason() == null ? null : open.getReason().getLabel(),
                        open.getSuspendedByName(), open.getSuspendedAt());
            }
        }
        return null;
    }

    private static boolean blockedBy(SettlementPayout payout, showroomz.domain.settlement.type.PayoutBlockReason reason) {
        return payout != null && payout.getStatus() == PayoutStatus.BLOCKED && reason.name().equals(payout.getFailCode());
    }

    /**
     * 버튼 판정 — 커맨드가 같은 식을 다시 검사한다. 대조 = 인플루언서 세금계산서 확인 대기 · 등록 = 수수료 세금계산서(수정 포함)
     * 발행 대기 — 정상 등록 뒤 버튼이 사라진다(M5 덮어쓰기 방지).
     */
    AdminSettlementDto.Actions actions(Settlement s, Map<SettlementPayee, SettlementPayout> payouts,
                                       List<SettlementTaxDocument> documents) {
        return new AdminSettlementDto.Actions(canRedistribute(s, payouts.values()),
                documents.stream().anyMatch(AdminSettlementDetailAssembler::canVerify),
                documents.stream().anyMatch(AdminSettlementDetailAssembler::canRegister),
                s.getStatus().isConfirmed());
    }

    private static boolean canVerify(SettlementTaxDocument d) {
        return d.getType() == TaxDocumentType.CREATOR_TAX_INVOICE && d.getStatus() == TaxDocumentStatus.SUBMITTED;
    }

    private static boolean canRegister(SettlementTaxDocument d) {
        return d.getType().isBrandInvoice() && d.getStatus() == TaxDocumentStatus.PENDING_ISSUE;
    }

    /** 증빙(D7) — 승인번호는 앞 8 · 뒤 4 만 보인다. */
    private List<AdminSettlementDto.TaxDocument> taxDocuments(Settlement s, List<SettlementTaxDocument> documents) {
        Map<Long, String> verifiers = operators.namesOf(documents.stream().map(SettlementTaxDocument::getVerifiedBy).toList());
        java.time.LocalDate today = showroomz.global.utils.KstDates.today();
        return documents.stream().map(d -> new AdminSettlementDto.TaxDocument(d.getId(), d.getType().name(),
                d.getType().getLabel(), d.getType().getDirection(), counterpartyOf(s, d), d.getSupplyAmount(),
                d.getVatAmount(), d.getTotalAmount(), d.getStatus().name(), d.statusLabel(today),
                maskApprovalNumber(d.getApprovalNumber()), d.getIssuedDate(), d.getDueDate(), d.getSubmittedAt(),
                d.getVerifiedAt(), d.getRejectReason() == null ? null : d.getRejectReason().name(),
                // 원천징수영수증은 발급일 · 금액만 — 파일 이름도 내리지 않아 [보기]가 생기지 않는다(AI-34 ①).
                d.rejectReasonText(), d.getType() == TaxDocumentType.WITHHOLDING_RECEIPT ? null : d.getFileName(),
                new AdminSettlementDto.TaxDocumentActions(canVerify(d), canRegister(d), d.isSubmitOverdue(today)),
                recipientOf(s, d),
                issueMethodOf(d.getType()), d.getVerifiedBy() == null ? null : verifiers.get(d.getVerifiedBy()),
                d.isSubmitOverdue(today), d.getReceiptRequestedAt(), creditBasis(d, documents),
                d.getConfirmedBy() == null ? null : d.getConfirmedBy().name(), d.getAutoConfirmAt(),
                d.getType() == TaxDocumentType.CREATOR_TAX_INVOICE ? d.getCounterpartyRegNumber() : null)).toList();
    }

    /** 수정세금계산서의 근거(68 계획 · AI-25) — 처음 세금계산서의 승인번호 · 작성일과 환불. 다른 서류면 null. */
    private AdminSettlementDto.CreditBasis creditBasis(SettlementTaxDocument d, List<SettlementTaxDocument> documents) {
        if (d.getType() != TaxDocumentType.BRAND_TAX_INVOICE_CREDIT || d.getClawbackId() == null) {
            return null;
        }
        SettlementTaxDocument original = documents.stream().filter(o -> o.getType() == TaxDocumentType.BRAND_TAX_INVOICE)
                .findFirst().orElse(null);
        return clawbackRepository.findById(d.getClawbackId()).map(c -> new AdminSettlementDto.CreditBasis(
                original == null ? null : original.getApprovalNumber(), original == null ? null : original.getIssuedDate(),
                c.getClawbackNumber(), showroomz.global.utils.KstDates.toKstDate(c.getCreatedAt()), c.getRefundAmount())).orElse(null);
    }

    /** 발행 방식(통합 요청 C10) — 원천징수영수증만 시스템이 만든다. 세금계산서는 사람이 발행하고 승인번호를 등록한다. */
    static String issueMethodOf(TaxDocumentType type) {
        return type == TaxDocumentType.WITHHOLDING_RECEIPT ? "SYSTEM" : "MANUAL";
    }

    /**
     * 공급받는자 — 인플루언서 세금계산서 · 현금영수증은 공구 브랜드(리워드 세무 구조 2026-12-08 · 스튜디오 「세금계산서 발행 정보」와 같은 값),
     * 수수료 세금계산서는 운영사(company.* · 설계 6-5), 원천징수영수증은 null. 빈 값은 null.
     */
    private AdminSettlementDto.Recipient recipientOf(Settlement s, SettlementTaxDocument d) {
        if (d.getType() == TaxDocumentType.WITHHOLDING_RECEIPT) {
            return null;
        }
        if (d.getType().isCreatorEvidence()) {
            BrandTaxInvoiceRecipient r = BrandTaxInvoiceRecipient.of(s.getMarket());
            return new AdminSettlementDto.Recipient(r.name(), r.representative(), r.registrationNumber(), r.address(),
                    r.taxEmail(), r.businessCondition(), BrandTaxInvoiceRecipient.itemName(s.getContract().getTitle()));
        }
        return new AdminSettlementDto.Recipient(blankToNull(company.getName()), blankToNull(company.getRepresentative()),
                blankToNull(company.getRegistrationNumber()), blankToNull(company.getAddress()),
                blankToNull(company.getTaxEmail()), null, null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String counterpartyOf(Settlement s, SettlementTaxDocument d) {
        if (d.getCounterpartyName() != null) {
            return d.getCounterpartyName();
        }
        return d.getType().isBrandInvoice() ? s.getMarket().getMarketName() : s.getCreator().getShowroomName();
    }

    static String maskApprovalNumber(String number) {
        if (number == null || number.length() < 12) {
            return number;
        }
        return number.substring(0, 8) + "-********-****" + number.substring(number.length() - 4);
    }

    boolean canRedistribute(Settlement s, java.util.Collection<SettlementPayout> payouts) {
        return s.getStatus() == SettlementStatus.PAYOUT_FAILED && payouts.stream()
                .anyMatch(p -> p.getStatus() == PayoutStatus.FAILED
                        && p.getAttempt() < properties.getPayoutRetryLimit());
    }

    private List<AdminSettlementDto.History> history(Settlement s) {
        List<SettlementHistory> rows = historyRepository.findLatestFirst(s.getId());
        Map<Long, String> operatorNames = operators.namesOf(rows.stream()
                .filter(h -> h.getActorType() == SettlementActorType.ADMIN).map(SettlementHistory::getActorId)
                .filter(Objects::nonNull).toList());
        return rows.stream().map(h -> new AdminSettlementDto.History(h.getEventType(), h.getEventType().getLabel(),
                h.getActorType(), actorLabel(s, h, operatorNames), h.getDetail(), h.getOccurredAt())).toList();
    }

    private static String actorLabel(Settlement s, SettlementHistory h, Map<Long, String> operatorNames) {
        return switch (h.getActorType()) {
            case ADMIN -> h.getActorId() == null ? h.getActorType().getLabel()
                    : operatorNames.getOrDefault(h.getActorId(), h.getActorType().getLabel());
            case SELLER -> s.getMarket().getMarketName();
            case CREATOR -> s.getCreator().getShowroomName();
            case SYSTEM, PG -> h.getActorType().getLabel();
        };
    }

    String payeeName(Settlement s, SettlementPayee payee) {
        return switch (payee) {
            case BRAND -> s.getMarket().getMarketName();
            case CREATOR -> s.getCreator().getShowroomName();
            case PLATFORM -> platformName();
        };
    }

    private static Object[] first(List<Object[]> rows) {
        return rows.isEmpty() ? null : rows.get(0);
    }
}
