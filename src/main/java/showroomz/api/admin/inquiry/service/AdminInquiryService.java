package showroomz.api.admin.inquiry.service;

import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationImageKind;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.service.NotificationCommand;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.inquiry.InquiryElapsedFormatter;
import showroomz.api.admin.inquiry.dto.AdminInquiryDto;
import showroomz.api.admin.inquiry.repository.AdminInquiryQueryRepository;
import showroomz.api.admin.inquiry.type.AdminInquiryStatusFilter;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.domain.inquiry.entity.InquiryBrandCheck;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.inquiry.repository.InquiryBrandCheckRepository;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.inquiry.support.OneToOneInquiryNumber;
import showroomz.domain.inquiry.service.InquiryBrandCheckService;
import showroomz.domain.inquiry.type.InquiryBrandCheckState;
import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.cs.type.CsCategory;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.user.entity.Users;
import showroomz.global.dto.PaginationInfo;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminInquiryService {

    private static final String UNKNOWN_OPERATOR = "운영자";

    private final showroomz.domain.inquiry.service.InquiryHandlingDeadlineService deadlineService;
    private final OneToOneInquiryRepository inquiryRepository;
    private final InquiryBrandCheckRepository brandCheckRepository;
    private final InquiryBrandCheckService brandCheckService;
    private final showroomz.domain.market.repository.MarketRepository marketRepository;
    /** 답변 기한 — 홈 「기한 초과」 · 운영 지표와 같은 규칙(1226 AJ-1). */
    private final AdminDuePolicy duePolicy;
    private final NotificationPublisher notificationPublisher;
    private final AdminInquiryQueryRepository inquiryQueryRepository;
    private final SellerRepository sellerRepository;
    private final showroomz.domain.order.repository.OrderRepository orderRepository;
    private final showroomz.domain.order.repository.OrderProductRepository orderProductRepository;
    private final showroomz.domain.order.repository.OrderShipmentRepository orderShipmentRepository;
    private final showroomz.domain.order.repository.OrderClaimRepository claimRepository;
    private final showroomz.domain.member.user.repository.UserSanctionRepository sanctionRepository;
    private final showroomz.domain.order.repository.OrderRefundTaskRepository refundTaskRepository;

    /** @param userId 작성한 소비자로 좁힌다 — 소비자 상세에서 넘어온 진입(56 C1). 탭 건수도 같은 소비자 기준이다 */
    public AdminInquiryDto.ListResponse getList(AdminInquiryStatusFilter statusFilter, CsCategory type,
                                                String keyword, Long userId, Pageable pageable) {
        String normalizedKeyword = normalize(keyword);
        Page<OneToOneInquiry> page = inquiryQueryRepository.search(statusFilter, type, normalizedKeyword, userId,
                pageable);

        LocalDateTime now = LocalDateTime.now();
        // 주문번호는 페이지 단위로 한 번에 읽는다(68 계획 · AJ-3)
        List<Long> orderIds = page.getContent().stream().map(OneToOneInquiry::getOrderId).filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> orderNumbers = new java.util.HashMap<>();
        if (!orderIds.isEmpty()) {
            orderRepository.findAllById(orderIds).forEach(o -> orderNumbers.put(o.getId(), o.getOrderNumber()));
        }
        List<Long> checkedIds = page.getContent().stream().filter(i -> i.getBrandCheckRequestedAt() != null).map(OneToOneInquiry::getId).toList();
        Map<Long, InquiryBrandCheckState> brandChecks = new java.util.HashMap<>();
        if (!checkedIds.isEmpty()) {
            brandCheckRepository.findByInquiryIdIn(checkedIds).forEach(c -> brandChecks.put(c.getInquiryId(), c.getState()));
        }
        List<AdminInquiryDto.ListItem> content = page.getContent().stream()
                .map(inquiry -> toListItem(inquiry, now, orderNumbers, brandChecks.get(inquiry.getId())))
                .toList();

        return AdminInquiryDto.ListResponse.builder()
                .content(content)
                .pageInfo(new PaginationInfo(page))
                .statusCounts(buildStatusCounts(type, normalizedKeyword, userId))
                .build();
    }

    public AdminInquiryDto.SummaryResponse getSummary() {
        return AdminInquiryDto.SummaryResponse.builder()
                .unansweredCount(inquiryRepository.countToAnswer())
                .build();
    }

    public List<AdminInquiryDto.TypeOption> getTypeOptions() {
        return Arrays.stream(CsCategory.values())
                .map(type -> AdminInquiryDto.TypeOption.builder()
                        .code(type)
                        .label(type.getDescription())
                        .build())
                .toList();
    }

    public AdminInquiryDto.DetailResponse getDetail(Long inquiryId, AdminInquiryStatusFilter statusFilter,
                                                    CsCategory type, String keyword, Long userId) {
        OneToOneInquiry inquiry = getInquiry(inquiryId);
        Users user = inquiry.getUser();
        LocalDateTime now = LocalDateTime.now();

        List<Long> orderedIds = inquiryQueryRepository.findOrderedIds(statusFilter, type, normalize(keyword), userId);
        int index = orderedIds.indexOf(inquiryId);
        Long prevId = index > 0 ? orderedIds.get(index - 1) : null;
        Long nextId = (index >= 0 && index < orderedIds.size() - 1) ? orderedIds.get(index + 1) : null;

        String operatorName = inquiry.isAnswered() ? resolveOperatorName(inquiry.getAnsweredBy()) : null;
        AdminInquiryDto.BrandCheck brandCheck = inquiry.getBrandCheckRequestedAt() == null ? null
                : brandCheckRepository.findByInquiryId(inquiryId).map(this::toBrandCheck).orElse(null);

        return AdminInquiryDto.DetailResponse.builder()
                .inquiryId(inquiry.getId())
                .inquiryNumber(inquiryNumber(inquiry))
                .type(inquiry.getType())
                .typeName(inquiry.typeName())
                .status(inquiry.getStatus())
                .slaExceeded(isSlaExceeded(inquiry, now))
                .dueAt(duePolicy.inquiryDueAt(inquiry))
                .overdue(isSlaExceeded(inquiry, now))
                .resultDueAt(inquiry.isSanctionAppeal() ? null : deadlineService.resultDueAt(inquiry))
                .progressNoticedAt(inquiry.getProgressNoticedAt())
                .userId(user.getId())
                .userName(writerName(user))
                .orderId(inquiry.getOrderId())
                .claimId(inquiry.getClaimId())
                .sanctionAppeal(inquiry.isSanctionAppeal())
                .sanctionId(inquiry.getSanctionId())
                .refundTaskId(inquiry.getRefundTaskId())
                .linked(linked(inquiry))
                .brandCheck(brandCheck)
                .canRequestBrandCheck(brandCheck == null && InquiryBrandCheckService.requestable(inquiry))
                .createdAt(inquiry.getCreatedAt())
                .contentModifiedAt(inquiry.getContentModifiedAt())
                .versionAt(inquiry.versionAt())
                .answeredAt(inquiry.getAnsweredAt())
                .elapsedText(elapsedText(inquiry, now))
                .elapsedLabel(inquiry.isAnswered() ? "응답 소요" : "답변 대기")
                .operatorName(operatorName)
                .thread(buildThread(inquiry, operatorName))
                .history(buildHistory(inquiry, operatorName))
                .prevInquiryId(prevId)
                .nextInquiryId(nextId)
                .build();
    }

    /** 답변 등록 (§17-4) — 1회만 가능하며 등록 즉시 답변완료로 전환된다. */
    @Transactional
    public AdminInquiryDto.AnswerResponse registerAnswer(Long inquiryId, Long operatorId,
                                                         AdminInquiryDto.AnswerRequest request) {
        OneToOneInquiry inquiry = inquiryRepository.findByIdForUpdate(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_DELETED_BY_USER));

        requireNotAnswered(inquiry);
        // 반려 이의 문의는 판정(받아들이기 · 반려 유지)으로만 답한다(68 계획 · AJ-24 · AH-25).
        if (inquiry.getClaimId() != null) {
            throw new BusinessException(ErrorCode.INQUIRY_ANSWER_VIA_DISPUTE);
        }
        // 운영자가 읽은 뒤 소비자가 고쳤으면 등록하지 않고 고친 문의를 돌려준다(AJ-29 ①).
        if (request.getReadVersionAt() != null
                && !request.getReadVersionAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).equals(inquiry.versionAt())) {
            throw new DetailedBusinessException(ErrorCode.INQUIRY_CONTENT_CHANGED,
                    Map.of("inquiry", getDetail(inquiryId, AdminInquiryStatusFilter.ALL, null, null, null)));
        }

        saveAnswer(inquiry, operatorId, request.getContent().trim());

        return AdminInquiryDto.AnswerResponse.builder()
                .inquiryId(inquiry.getId())
                .inquiryNumber(inquiryNumber(inquiry))
                .status(inquiry.getStatus())
                .answeredAt(inquiry.getAnsweredAt())
                .operatorName(resolveOperatorName(operatorId))
                .unansweredCount(inquiryRepository.countToAnswer())
                .build();
    }

    /** 브랜드 확인 요청(68 계획 · AJ-28) — 주문이 연결된 답변 대기 문의에서 한 번. 브랜드의 답이 없어도 답변할 수 있다. */
    @Transactional
    public AdminInquiryDto.BrandCheckResponse requestBrandCheck(Long inquiryId, Long operatorId, AdminInquiryDto.BrandCheckRequest request) {
        OneToOneInquiry inquiry = inquiryRepository.findByIdForUpdate(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_DELETED_BY_USER));
        requireNotAnswered(inquiry);
        InquiryBrandCheck check = brandCheckService.request(inquiry, request.marketId(), request.content().trim(), operatorId,
                LocalDateTime.now());
        return new AdminInquiryDto.BrandCheckResponse(duePolicy.inquiryDueAt(inquiry), toBrandCheck(check));
    }

    private AdminInquiryDto.BrandCheck toBrandCheck(InquiryBrandCheck check) {
        var market = marketRepository.findById(check.getMarketId());
        return new AdminInquiryDto.BrandCheck(check.getMarketId(), market.map(m -> m.getMarketName()).orElse(null),
                market.map(m -> m.getSeller()).map(Seller::getName).orElse(null), check.getContent(),
                resolveOperatorName(check.getRequestedBy()), check.getRequestedAt(), check.getState(), check.getAnswerContent(),
                check.getAnsweredAt(), check.getThreadId(), check.getMessageId());
    }

    /** 이미 답변한 문의면 먼저 등록된 답변을 함께 돌려준다(68 계획 · AJ-29 ③). */
    private void requireNotAnswered(OneToOneInquiry inquiry) {
        if (inquiry.isAnswered()) {
            throw new DetailedBusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED, Map.of(
                    "answerContent", inquiry.getAnswerContent(), "answeredAt", inquiry.getAnsweredAt(),
                    "operatorName", resolveOperatorName(inquiry.getAnsweredBy())));
        }
    }

    /**
     * 처리 결과로 답변(1226 AJ-2) — 반려 이의를 인용하거나 정지를 풀면 연결된 문의에 결과를 남기고 답변완료로 바꾼다. 운영자가 이미
     * 답변했으면 그대로 둔다.
     */
    @Transactional
    public void answerWithResult(OneToOneInquiry inquiry, Long operatorId, String content) {
        if (!inquiry.isAnswered()) {
            saveAnswer(inquiry, operatorId, content);
        }
    }

    private void saveAnswer(OneToOneInquiry inquiry, Long operatorId, String content) {
        inquiry.registerAnswer(content, operatorId);
        brandCheckService.closeByConsumerAnswer(inquiry.getId(), inquiry.getAnsweredAt());
        // 소비자 알림 「문의하신 내용에 답변이 등록됐어요」(C11) — 1:1 문의 상세로 간다.
        notificationPublisher.publish(NotificationCommand.toUser(inquiry.getUser().getId(), NotificationType.INQUIRY_ANSWERED)
                .actorType(NotificationActorType.OPERATOR).title("문의하신 내용에 답변이 등록됐어요").emphasis("답변")
                .imageKind(NotificationImageKind.ICON)
                .targetType(NotificationTargetType.INQUIRY).targetId(inquiry.getId()).targetSub("ONE_TO_ONE").build());
    }

    private AdminInquiryDto.ListItem toListItem(OneToOneInquiry inquiry, LocalDateTime now, Map<Long, String> orderNumbers,
                                                InquiryBrandCheckState brandCheck) {
        return AdminInquiryDto.ListItem.builder()
                .inquiryId(inquiry.getId())
                .type(inquiry.getType())
                .typeName(inquiry.typeName())
                .content(inquiry.getContent())
                .writerName(writerName(inquiry.getUser()))
                .createdAt(inquiry.getCreatedAt())
                .answeredAt(inquiry.getAnsweredAt())
                .elapsedText(elapsedText(inquiry, now))
                .slaExceeded(isSlaExceeded(inquiry, now))
                .dueAt(duePolicy.inquiryDueAt(inquiry))
                .overdue(isSlaExceeded(inquiry, now))
                .resultDueAt(inquiry.isSanctionAppeal() ? null : deadlineService.resultDueAt(inquiry))
                .status(inquiry.getStatus())
                .sanctionAppeal(inquiry.isSanctionAppeal())
                .claimId(inquiry.getClaimId())
                .orderNumber(inquiry.getOrderId() == null ? null : orderNumbers.get(inquiry.getOrderId()))
                .brandCheckState(brandCheck)
                .kind(inquiry.getClaimId() != null ? "CLAIM_DISPUTE" : inquiry.isSanctionAppeal() ? "SANCTION_APPEAL" : "GENERAL")
                .build();
    }

    private AdminInquiryDto.StatusCounts buildStatusCounts(CsCategory type, String keyword, Long userId) {
        Map<InquiryStatus, Long> counts = inquiryQueryRepository.countByStatus(type, keyword, userId);
        long waiting = counts.getOrDefault(InquiryStatus.WAITING, 0L);
        long answered = counts.getOrDefault(InquiryStatus.ANSWERED, 0L);

        return AdminInquiryDto.StatusCounts.builder()
                .waiting(waiting)
                .answered(answered)
                .all(waiting + answered)
                .build();
    }

    private List<AdminInquiryDto.ThreadMessage> buildThread(OneToOneInquiry inquiry, String operatorName) {
        List<AdminInquiryDto.ThreadMessage> thread = new ArrayList<>();
        thread.add(AdminInquiryDto.ThreadMessage.builder()
                .role("USER")
                .authorName(writerName(inquiry.getUser()))
                .sentAt(inquiry.getCreatedAt())
                .content(inquiry.getContent())
                .imageUrls(List.copyOf(inquiry.getImageUrls()))
                .build());

        if (inquiry.isAnswered()) {
            thread.add(AdminInquiryDto.ThreadMessage.builder()
                    .role("OPERATOR")
                    .authorName(operatorName)
                    .sentAt(inquiry.getAnsweredAt())
                    .content(inquiry.getAnswerContent())
                    .imageUrls(List.of())
                    .build());
        }
        return thread;
    }

    /** 처리 이력 — 시간 역순 (§17-3) */
    private List<AdminInquiryDto.HistoryEvent> buildHistory(OneToOneInquiry inquiry, String operatorName) {
        List<AdminInquiryDto.HistoryEvent> history = new ArrayList<>();

        if (inquiry.isAnswered()) {
            history.add(AdminInquiryDto.HistoryEvent.builder()
                    .event("ANSWERED")
                    .occurredAt(inquiry.getAnsweredAt())
                    .actorLabel("운영자(" + operatorName + ")")
                    .build());
        }

        history.add(AdminInquiryDto.HistoryEvent.builder()
                .event("RECEIVED")
                .occurredAt(inquiry.getCreatedAt())
                .actorLabel("소비자(" + writerName(inquiry.getUser()) + ")")
                .build());

        return history;
    }

    /** 경과는 모든 건에 값이 있다 — 미답변이면 현재까지, 답변 건이면 접수→답변 소요 (§17-6) */
    private String elapsedText(OneToOneInquiry inquiry, LocalDateTime now) {
        LocalDateTime end = inquiry.isAnswered() ? inquiry.getAnsweredAt() : now;
        return InquiryElapsedFormatter.format(inquiry.getCreatedAt(), end);
    }

    private boolean isSlaExceeded(OneToOneInquiry inquiry, LocalDateTime now) {
        return !inquiry.isAnswered() && AdminDuePolicy.isOverdue(duePolicy.inquiryDueAt(inquiry), now);
    }

    /** INQ-YYYYMMDD-NNN — 규칙은 {@link OneToOneInquiryNumber} 한 곳(소비자 상세 「최근 문의」와 같은 번호 · 55 계획서 M3-2) */
    private String inquiryNumber(OneToOneInquiry inquiry) {
        return OneToOneInquiryNumber.of(inquiry, inquiryRepository);
    }

    private String resolveOperatorName(Long operatorId) {
        if (operatorId == null) {
            return UNKNOWN_OPERATOR;
        }
        return sellerRepository.findById(operatorId).map(Seller::getName).orElse(UNKNOWN_OPERATOR);
    }

    private String writerName(Users user) {
        return showroomz.api.admin.common.AdminMemberMasker.writerName(user.getName(), user.getNickname());
    }

    /** 걸린 건의 요약(68 계획 · AJ-27) — 번호마다 기존 리포지토리를 읽어 조립한다. 목록에는 넣지 않는다. */
    private AdminInquiryDto.Linked linked(OneToOneInquiry inquiry) {
        AdminInquiryDto.LinkedOrder order = inquiry.getOrderId() == null ? null
                : orderRepository.findById(inquiry.getOrderId()).map(o -> new AdminInquiryDto.LinkedOrder(o.getId(),
                        o.getOrderNumber(), o.getTotalAmount(),
                        orderProductRepository.findByOrderIdsWithGroup(List.of(o.getId())).stream()
                                .map(this::linkedOrderLine)
                                .toList())).orElse(null);
        showroomz.domain.order.entity.OrderClaim claim = inquiry.getClaimId() != null
                ? claimRepository.findById(inquiry.getClaimId()).orElse(null)
                : inquiry.getOrderId() == null ? null
                : claimRepository.findByOrderIdsWithCollection(List.of(inquiry.getOrderId())).stream()
                        .filter(c -> c.getStatus() != showroomz.domain.order.type.ClaimStatus.COMPLETED).findFirst().orElse(null);
        AdminInquiryDto.LinkedClaim linkedClaim = claim == null ? null
                : new AdminInquiryDto.LinkedClaim(claim.getId(), claim.claimNumber(), claim.getStatus().name(),
                        claim.getStatus().getLabel(),
                        claim.getRejectReasonCode() == null ? null : claim.getRejectReasonCode().getLabel(), claim.getRejectDetail());
        AdminInquiryDto.LinkedSanction sanction = inquiry.getSanctionId() == null ? null
                : sanctionRepository.findById(inquiry.getSanctionId()).map(s -> new AdminInquiryDto.LinkedSanction(s.getId(),
                        s.getReason() == null ? null : s.getReason().getLabel(), s.getSuspendedAt(), s.getEndsOn(),
                        s.getAppealDeadlineAt(), s.getReleasedAt())).orElse(null);
        AdminInquiryDto.LinkedRefund refund = inquiry.getRefundTaskId() == null ? null
                : refundTaskRepository.findById(inquiry.getRefundTaskId()).map(t -> new AdminInquiryDto.LinkedRefund(t.getId(),
                        showroomz.api.admin.transaction.AdminRefundNumber.format(t.getId()), t.getRefundAmount(),
                        t.getStatus().name())).orElse(null);
        if (order == null && linkedClaim == null && sanction == null && refund == null) {
            return null;
        }
        return new AdminInquiryDto.Linked(order, linkedClaim, sanction, refund);
    }

    private AdminInquiryDto.LinkedOrderLine linkedOrderLine(showroomz.domain.order.entity.OrderProduct p) {
        var group = p.getDeliveryGroup();
        // 나눠 보낸 주문은 그 상품이 든 송장, 아니면 묶음의 송장
        var shipment = p.getShipmentId() == null ? null : orderShipmentRepository.findById(p.getShipmentId()).orElse(null);
        var carrier = shipment != null ? shipment.getCarrier() : group == null ? null : group.getCarrier();
        return new AdminInquiryDto.LinkedOrderLine(p.getId(),
                group == null ? null : group.getMarket().getId(), group == null ? null : group.getMarketName(),
                p.getProductName(), p.getOptionName(), p.getQuantity(), p.getStatus().name(),
                group == null ? null : group.getShipDueAt(),
                carrier == null ? null : carrier.getLabel(),
                shipment != null ? shipment.getTrackingNumber() : group == null ? null : group.getTrackingNumber(),
                shipment != null ? shipment.getDeliveredAt() : group == null ? null : group.getDeliveredAt(),
                group == null ? null : group.getConfirmedAt());
    }

    private String normalize(String keyword) {
        return (keyword == null || keyword.isBlank()) ? null : keyword.trim();
    }

    private OneToOneInquiry getInquiry(Long inquiryId) {
        return inquiryRepository.findById(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA));
    }
}
