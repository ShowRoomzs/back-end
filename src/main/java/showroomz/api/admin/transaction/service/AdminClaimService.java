package showroomz.api.admin.transaction.service;

import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.common.AdminKeywordQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.api.admin.recordmemo.service.AdminRecordMemoService;
import showroomz.api.admin.transaction.AdminRefundNumber;
import showroomz.api.admin.transaction.dto.AdminTransactionDto;
import showroomz.api.app.claim.service.ClaimPaymentService;
import showroomz.api.seller.claim.dto.SellerClaimDetailResponse;
import showroomz.api.seller.claim.dto.SellerClaimListItem;
import showroomz.api.seller.claim.dto.SellerClaimSummaryResponse;
import showroomz.api.seller.claim.service.SellerClaimQueryService;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.BusinessDayCalculator;
import showroomz.domain.order.service.OrderClaimService;
import showroomz.domain.order.service.port.OrderSettlementReader;
import showroomz.domain.order.type.ClaimChargeStatus;
import showroomz.domain.order.type.ClaimOpenedBy;
import showroomz.domain.order.type.ClaimFeeBearer;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimSort;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.ClaimTab;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 어드민 반품·교환(06b · 1009 기획 수정본 8-3) — 파트너 11 과 <b>같은 탭 · 같은 건수 · 같은 행</b>에 어드민 전용 열(브랜드 · 귀책)만
 * 더한다. 운영자가 실행하는 일은 반려 이의 인용(운영자 사유 환불 편입) 하나다 — 회수 · 입고 · 검수 · 재발송은 소비자와 브랜드의 일이다.
 */
@Service
@RequiredArgsConstructor
public class AdminClaimService {

    /** 법정 청약철회 기한 — 공급받은 날부터 3개월 · 그 사실을 안 날부터 30일(전자상거래법 제17조③). */
    private static final int LEGAL_SUPPLY_MONTHS = 3;
    private static final int LEGAL_NOTICE_DAYS = 30;
    private static final Set<ClaimStatus> BEFORE_INSPECTION = EnumSet.of(ClaimStatus.REQUESTED, ClaimStatus.COLLECTING,
            ClaimStatus.ARRIVED, ClaimStatus.RECEIVED);

    private final AdminDisputeAcceptor disputeAcceptor;
    private final AdminWithdrawnBrandInspector withdrawnBrandInspector;
    private final SellerClaimQueryService claimQueryService;
    private final OrderClaimRepository claimRepository;
    private final OrderClaimService claimService;
    private final OneToOneInquiryRepository inquiryRepository;
    private final ClaimPaymentService claimPaymentService;
    private final BusinessCalendar businessCalendar;
    private final AdminDuePolicy duePolicy;
    private final ActOnBehalfPolicy actOnBehalfPolicy;
    private final OrderSettlementReader settlementReader;
    private final showroomz.domain.order.repository.OrderRefundTaskRepository refundTaskRepository;
    private final AdminClaimTodoReader todoReader;
    private final AdminRecordMemoService memoService;
    private final BusinessDayCalculator businessDayCalculator;
    private final OrderProperties orderProperties;

    /** 「처리할 일」(68 계획 · AH-28 ①) — 집합은 {@link AdminClaimTodoReader}. 조건은 없고 정렬 · 개수만 고른다. */
    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionDto.ClaimTodo> getTodos(ClaimSort sort, Long operatorId, PagingRequest paging) {
        int size = paging.getSize();
        if (size < 1 || size > orderProperties.getListPageSizeMax()) {
            throw new BusinessException(ErrorCode.ORDER_PAGE_SIZE_INVALID);
        }
        LocalDateTime now = LocalDateTime.now();
        List<AdminClaimTodoReader.Row> rows = todoReader.read(now);
        Comparator<AdminClaimTodoReader.Row> byRequested = Comparator.comparing(row -> row.claim().getRequestedAt());
        if (sort == ClaimSort.REQUESTED_DESC) {
            rows = rows.stream().sorted(byRequested.reversed()).toList();
        } else if (sort == ClaimSort.REQUESTED_ASC) {
            rows = rows.stream().sorted(byRequested).toList();
        }
        int page = Math.max(paging.getPage() - 1, 0);
        int start = (int) Math.min((long) page * size, rows.size());
        List<AdminClaimTodoReader.Row> slice = rows.subList(start, Math.min(start + size, rows.size()));
        Map<Long, AdminRecordMemoDto.Memo> memos = memoService.latest(RecordMemoTarget.CLAIM,
                slice.stream().map(row -> row.claim().getId()).toList(), operatorId);
        return PageResponse.of(new PageImpl<>(slice.stream().map(row -> {
            OrderClaim claim = row.claim();
            return new AdminTransactionDto.ClaimTodo(row.kind().name(), row.kind().getLabel(), claim.getId(),
                    claim.claimNumber(), claim.getType(), claim.getDeliveryGroup().getOrder().getOrderNumber(),
                    claim.getDeliveryGroup().getOrder().getRecipientName(), claim.getMarketId(),
                    claim.getDeliveryGroup().getMarketName(), productLabel(claim), claim.getRequestedAt(), row.dueAt(),
                    AdminDuePolicy.isOverdue(row.dueAt(), now), memos.get(claim.getId()));
        }).toList(), PageRequest.of(page, size), rows.size()));
    }

    /** 「글로우 크림 50ml」 · 교환은 「립 틴트 03호 → 05호」. */
    private static String productLabel(OrderClaim claim) {
        String option = claim.getOrderProduct().getOptionName();
        String label = claim.getOrderProduct().getProductName() + (option == null || option.isBlank() ? "" : " " + option);
        return claim.getType() == ClaimType.EXCHANGE && claim.getExchangeOptionName() != null
                ? label + " → " + claim.getExchangeOptionName() : label;
    }

    /** 그 단계의 기한(AH-28 ②) — 기한이 없는 단계 · 이의로 멈춘 건은 null. */
    private LocalDateTime stageDueAt(OrderClaim claim, SellerClaimListItem row) {
        return switch (row.stage()) {
            case COLLECT_WAIT -> claim.getCollection().getInvoiceDueAt();
            case INSPECTION -> claim.getInspectDueAt();
            case RESHIP -> claim.isReshipHeldByDispute() ? null : businessDayCalculator.dueAt(claim.getStageEnteredAt(),
                    orderProperties.getException().getReshipDueBusinessDays());
            case REJECT_HOLD -> SellerClaimQueryService.rejectHoldDueAt(row);
            case COLLECTING, DONE, ALL -> null;
        };
    }

    /** 낼 재발송비가 없으면 null — 소멸(VOID)한 청구도 낼 돈이 없는 것이다. */
    private static Boolean feePaid(SellerClaimListItem row) {
        if (row.reshipFee() == null || row.reshipFee().status() == ClaimChargeStatus.VOID) {
            return null;
        }
        return row.reshipFee().status() != ClaimChargeStatus.PENDING;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionDto.ClaimListItem> getClaims(Long marketId, ClaimTab tab, Set<ClaimType> types,
                                                                     ClaimReason reason, LocalDate from, LocalDate to,
                                                                     String keyword, String marketName,
                                                                     String consumerName, ClaimSort sort,
                                                                     Long userId, boolean openOnly, String q,
                                                                     Long operatorId, PagingRequest paging) {
        PageResponse<SellerClaimListItem> page = claimQueryService.searchForAdmin(marketId, tab, types, reason, from, to,
                keyword, marketName, consumerName, sort, userId, openOnly, AdminKeywordQuery.of(q), paging);
        Map<Long, OrderClaim> claims = claimRepository.findAllById(page.getContent().stream()
                        .map(SellerClaimListItem::claimId).toList()).stream()
                .collect(Collectors.toMap(OrderClaim::getId, Function.identity()));
        Map<Long, OneToOneInquiry> disputes = inquiryRepository.findAllById(claims.values().stream()
                        .map(OrderClaim::getDisputeInquiryId).filter(Objects::nonNull).toList()).stream()
                .collect(Collectors.toMap(OneToOneInquiry::getId, Function.identity()));
        Map<Long, AdminRecordMemoDto.Memo> memos = memoService.latest(RecordMemoTarget.CLAIM, claims.keySet(), operatorId);
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = KstDates.today(now);
        List<AdminTransactionDto.ClaimListItem> rows = page.getContent().stream().map(row -> {
            OrderClaim claim = claims.get(row.claimId());
            LocalDateTime dueAt = claim == null ? null : stageDueAt(claim, row);
            return new AdminTransactionDto.ClaimListItem(row, claim == null ? null : claim.getDeliveryGroup().getMarketName(),
                    claim == null ? null : claim.getFeeBearer(), claim == null ? null : feeBearerLabel(claim.getFeeBearer()),
                    claim != null && claim.isFaultChangedToSeller(),
                    claim != null && isDisputeOpen(claim, disputes.get(claim.getDisputeInquiryId())),
                    claim == null ? null : claim.getDisputedAt(),
                    // 「경과」 영업일(46 수정계획 3-1) — 파트너 elapsedDays 와 같은 기준점 · 같은 영업일 함수(검수 기한 초과와 같다).
                    row.stageEnteredAt() == null ? 0
                            : businessCalendar.businessDaysBetween(KstDates.toKstDate(row.stageEnteredAt()), today),
                    dueAt, AdminDuePolicy.isOverdue(dueAt, now), feePaid(row), memos.get(row.claimId()));
        }).toList();
        // 같은 쪽수 정보로 다시 싼다 — 행만 어드민 열을 더한 것으로 바꾼다.
        return new PageResponse<>(rows, new PageImpl<>(rows, PageRequest.of(Math.max(page.getPageInfo().getCurrentPage() - 1, 0),
                Math.max(page.getPageInfo().getLimit(), 1)), page.getPageInfo().getTotalResults()));
    }

    @Transactional(readOnly = true)
    public AdminTransactionDto.ClaimSummary getSummary(Long marketId, Set<ClaimType> types, ClaimReason reason,
                                                       LocalDate from, LocalDate to) {
        SellerClaimSummaryResponse base = claimQueryService.summarize(marketId);
        return new AdminTransactionDto.ClaimSummary(base.kpi(),
                claimQueryService.countTabsForAdmin(marketId, types, reason, from, to), base.typeCounts(),
                claimRepository.countOpenDisputes(marketId), todoReader.read(LocalDateTime.now()).size());
    }

    @Transactional(readOnly = true)
    public AdminTransactionDto.ClaimDetail getClaim(Long claimId) {
        SellerClaimDetailResponse detail = claimQueryService.getClaimForAdmin(claimId);
        OrderClaim claim = claimRepository.findById(claimId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
        AdminTransactionDto.Dispute dispute = claim.getDisputeInquiryId() == null ? null
                : inquiryRepository.findById(claim.getDisputeInquiryId()).map(this::toDispute).orElse(null);
        boolean overturnAcceptable = claimService.isOverturnDisputeAcceptable(claim);
        boolean acceptable = overturnAcceptable || OrderClaimService.isDisputeAcceptable(claim);
        LocalDateTime now = LocalDateTime.now();
        Integer inspectOverdue = claim.getStatus() == ClaimStatus.RECEIVED && claim.getInspectDueAt() != null
                && claim.getInspectDueAt().isBefore(now)
                ? businessCalendar.businessDaysBetween(KstDates.toKstDate(claim.getInspectDueAt()), KstDates.today(now)) : null;
        boolean unanswered = claimService.isInspectionUnanswered(claim, now);
        return new AdminTransactionDto.ClaimDetail(detail, claim.getOrderId(), claim.getDeliveryGroup().getId(),
                claim.getDeliveryGroup().getMarketName(), claim.getFeeBearer(),
                feeBearerLabel(claim.getFeeBearer()), acceptable,
                overturnAcceptable ? Integer.valueOf(claimService.previewOverturnRefund(claim))
                        : acceptable ? claimService.previewDisputeRefund(claimId) : null,
                unanswered, unanswered ? claimService.previewUnansweredRefund(claimId, now) : null, dispute,
                new AdminTransactionDto.InspectNotice(claim.getInspectNoticeCount(), claim.getLastInspectNoticeAt()),
                inspectOverdue, legalDeadline(claim),
                settlementReader.readByDeliveryGroup(claim.getDeliveryGroup().getId())
                        .map(s -> new AdminTransactionDto.ClaimSettlement(s.settlementNumber(), s.status(),
                                s.statusLabel(), s.confirmedAt(), isDeductedOnPass(claim)))
                        .orElse(null),
                deductionReason(claim),
                acceptable && !overturnAcceptable ? disputePreview(claimService.previewDisputeFreight(claimId)) : null,
                passedGoodsAmount(claim), refundExecutedAt(claim));
    }

    /** 통과분 상품 금액(어-14) — 반품 ∧ 검수 끝(통과 · 반려 판정이 났다). 같은 회수 묶음의 반려되지 않은 항목 합. */
    private Long passedGoodsAmount(OrderClaim claim) {
        if (claim.getType() != ClaimType.RETURN || claim.getInspectedAt() == null) {
            return null;
        }
        List<OrderClaim> siblings = claim.getCollection() == null ? List.of(claim)
                : claimRepository.findByCollectionId(claim.getCollection().getId());
        return siblings.stream().filter(c -> c.getRejectedAt() == null && c.getOrderProduct() != null)
                .mapToLong(c -> (long) c.getOrderProduct().getPrice() * c.getQuantity()).sum();
    }

    /** 요청 단위 환불 집행 시각(어-14) — 검수 통과 환불 작업(source = CLAIM_RETURN_PASSED · source_id = 회수 묶음)의 집행 시각. */
    private LocalDateTime refundExecutedAt(OrderClaim claim) {
        if (claim.getCollection() == null) {
            return null;
        }
        return refundTaskRepository.findBySourceAndSourceIdOrderByIdAsc(
                        showroomz.domain.order.type.RefundTaskSource.CLAIM_RETURN_PASSED, claim.getCollection().getId())
                .stream().map(showroomz.domain.order.entity.OrderRefundTask::getExecutedAt)
                .filter(java.util.Objects::nonNull).max(java.util.Comparator.naturalOrder()).orElse(null);
    }

    private static AdminTransactionDto.DisputePreview disputePreview(OrderClaimService.DisputeFreightPreview preview) {
        return preview == null ? null : new AdminTransactionDto.DisputePreview(preview.prepaidFreightRefund(),
                preview.initialFeeRestored(), preview.returnFeeRestored(), preview.total());
    }

    /**
     * 배송비 차감 근거 — 반품 배송비(고정 금액 · 요청 W)와 최초 배송비(58 계획 5-13 · 1021 설계서 3-3) — 무료배송으로 나간 하위주문을 소비자 귀책으로 반품해 남는 상품액이 기준 아래가 됐다.
     * 기준을 모르는 옛 주문은 무료배송 사실만으로 뺐다.
     */
    private static String deductionReason(OrderClaim claim) {
        int returnFee = claim.getCollection().getReturnFeeDeduction();
        String returnFeeReason = returnFee <= 0 ? null : String.format("반품 배송비 %,d원 차감(소비자 책임 반품 · 착불 회수)", returnFee);
        Integer deduction = claim.getCollection().getReturnDeduction();
        if (deduction == null || deduction <= 0) {
            return returnFeeReason;
        }
        String initialFeeReason = initialFeeReason(claim, deduction);
        return returnFeeReason == null ? initialFeeReason : returnFeeReason + " · " + initialFeeReason;
    }

    private static String initialFeeReason(OrderClaim claim, int deduction) {
        Integer threshold = claim.getDeliveryGroup().getFreeShippingThreshold();
        return threshold == null
                ? String.format("무료배송으로 발송된 주문이라 최초 배송비 %,d원 차감(소비자 책임 반품)", deduction)
                : String.format("무료배송 기준 %,d원 미만이 되어 최초 배송비 %,d원 차감(소비자 책임 반품)", threshold, deduction);
    }

    /**
     * B4 법정 청약철회 기한(46 수정계획 3-2 · 전자상거래법 제17조③) — 운영자가 대신 연 클레임만. 공급일 + 3개월과 하자 인지일 + 30일
     * 중 이른 날. 인지일은 B6 개설 때 운영자가 넣는 선택값이라 없으면 공급 기준만 쓴다.
     */
    static AdminTransactionDto.LegalDeadline legalDeadline(OrderClaim claim) {
        if (claim.getOpenedBy() != ClaimOpenedBy.OPERATOR || claim.getDeliveryGroup().getDeliveredAt() == null) {
            return null;
        }
        LocalDate supplied = KstDates.toKstDate(claim.getDeliveryGroup().getDeliveredAt());
        LocalDate supplyDeadline = supplied.plusMonths(LEGAL_SUPPLY_MONTHS);
        LocalDate noticed = claim.getDefectNoticedOn();
        LocalDate noticeDeadline = noticed == null ? null : noticed.plusDays(LEGAL_NOTICE_DAYS);
        LocalDate applied = noticeDeadline != null && noticeDeadline.isBefore(supplyDeadline) ? noticeDeadline
                : supplyDeadline;
        return new AdminTransactionDto.LegalDeadline(supplied, supplyDeadline, noticed, noticeDeadline, applied);
    }

    /**
     * 「통과 시 다음 정산에서 차감」 — 반품이고 아직 검수 판정 전이다. 통과하면 반품 환불이 집행되고, 이미 정산에 들어간 항목이라
     * 차감(SettlementClawbackService)이 생긴다. 교환 · 반려는 환불이 없어 차감도 없다.
     */
    private static boolean isDeductedOnPass(OrderClaim claim) {
        return claim.getType() == ClaimType.RETURN && BEFORE_INSPECTION.contains(claim.getStatus());
    }

    /** 미처리 이의 — 판정 전이고 걸린 문의가 답변 전. 요약 {@code countOpenDisputes}와 같은 식이다. */
    private static boolean isDisputeOpen(OrderClaim claim, OneToOneInquiry inquiry) {
        return claim.isDisputeOpen() && inquiry != null && !inquiry.isAnswered();
    }

    private AdminTransactionDto.Dispute toDispute(OneToOneInquiry inquiry) {
        LocalDateTime dueAt = inquiry.isAnswered() ? null : duePolicy.inquiryDueAt(inquiry);
        // 지연 로딩 컬렉션이라 트랜잭션 안에서 복사한다.
        return new AdminTransactionDto.Dispute(inquiry.getId(),
                showroomz.domain.inquiry.support.OneToOneInquiryNumber.of(inquiry, inquiryRepository), inquiry.getContent(), List.copyOf(inquiry.getImageUrls()),
                inquiry.getCreatedAt(), inquiry.isAnswered(), inquiry.getAnsweredAt(), dueAt,
                AdminDuePolicy.isOverdue(dueAt, LocalDateTime.now()));
    }

    /**
     * B2 반려 이의 인용 — 운영자 사유 환불로 편입하고 반려를 환불로 닫는다(재발송 없음). 돈은 환불 관리에서 나간다.
     * 트랜잭션 밖이다 — 결제된 재발송비의 포트원 취소는 인용이 커밋된 뒤에 한다(실패하면 정리 배치가 재시도 · 교환 철회와 같은 길).
     */
    public AdminTransactionDto.DisputeAcceptResponse acceptDispute(Long adminId, Long claimId,
                                                                   AdminTransactionDto.DisputeAcceptRequest request) {
        OrderClaimService.DisputeAcceptance accepted = disputeAcceptor.accept(claimId, adminId, request.detail());
        claimPaymentService.cancelRequested();
        return new AdminTransactionDto.DisputeAcceptResponse(accepted.refundTaskId(),
                accepted.refundTaskId() == null ? null : AdminRefundNumber.format(accepted.refundTaskId()), accepted.amount());
    }

    /** 탈퇴 브랜드 검수 통과(68 계획 · AH-8) — 파트너센터 검수와 같은 효과 · 이력은 운영자. */
    public void passForWithdrawnBrand(Long adminId, Long claimId, boolean faultToSeller) {
        withdrawnBrandInspector.pass(claimId, adminId, faultToSeller);
    }

    /** 탈퇴 브랜드 검수 반려(68 계획 · AH-8) — 입력은 파트너센터 반려와 같다. */
    public void rejectForWithdrawnBrand(Long adminId, Long claimId,
                                        showroomz.api.seller.claim.dto.SellerClaimRejectRequest request) {
        withdrawnBrandInspector.reject(claimId, adminId, request);
    }

    /** 반려 유지(68 계획 · AH-25) — 판정 사유를 1:1 답변으로 · 먼저 한 판정만 받는다. */
    public AdminTransactionDto.DisputeKeepResponse keepDispute(Long adminId, Long claimId,
                                                               AdminTransactionDto.DisputeKeepRequest request) {
        LocalDateTime decidedAt = disputeAcceptor.keep(claimId, adminId, request.reason().trim());
        return new AdminTransactionDto.DisputeKeepResponse(claimId, "REJECT_KEPT", decidedAt);
    }

    /** 검수 무응답 운영자 환불 편입(41 보고 4번) — 06a B5 와 같은 편입 경로 · 집행은 환불 관리. */
    @Transactional
    public AdminTransactionDto.DisputeAcceptResponse refundUnanswered(Long adminId, Long claimId,
                                                                      AdminTransactionDto.ClaimRefundRequest request) {
        OrderClaimService.DisputeAcceptance accepted = claimService.refundUnansweredInspection(claimId, adminId,
                request.detail(), LocalDateTime.now());
        claimPaymentService.cancelRequested(); // 낸 교환 배송비 결제 취소(AH-3) — 커밋 뒤
        return new AdminTransactionDto.DisputeAcceptResponse(accepted.refundTaskId(),
                AdminRefundNumber.format(accepted.refundTaskId()), accepted.amount());
    }

    private static String feeBearerLabel(ClaimFeeBearer bearer) {
        return bearer == ClaimFeeBearer.SELLER ? "브랜드 책임" : "소비자 책임";
    }
}
