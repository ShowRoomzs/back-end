package showroomz.api.app.inquiry.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.inquiry.dto.InquiryCategoryResponse;
import showroomz.api.app.inquiry.dto.InquiryDetailResponse;
import showroomz.api.app.inquiry.dto.InquiryListResponse;
import showroomz.api.app.inquiry.dto.InquiryOrderSummary;
import showroomz.api.app.inquiry.dto.InquiryRegisterRequest;
import showroomz.api.app.inquiry.dto.InquiryRegisterResponse;
import showroomz.api.app.inquiry.dto.InquirySummaryResponse;
import showroomz.api.app.inquiry.dto.InquiryUpdateRequest;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.inquiry.repository.ProductInquiryRepository;
import showroomz.domain.inquiry.type.InquiryExposureStatus;
import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.cs.type.CsCategory;
import showroomz.domain.member.user.entity.UserSanction;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.member.user.repository.UserSanctionRepository;
import showroomz.domain.member.user.type.UserStatus;
import showroomz.domain.order.entity.Order;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.repository.OrderRepository;
import showroomz.domain.order.service.ClaimDisputeService;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import showroomz.global.dto.PageResponse;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InquiryService {

    private final OneToOneInquiryRepository inquiryRepository;
    private final showroomz.domain.inquiry.service.InquiryBrandCheckService inquiryBrandCheckService;
    private final ProductInquiryRepository productInquiryRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final OrderClaimRepository claimRepository;
    private final ClaimDisputeService claimDisputeService;
    private final UserSanctionRepository sanctionRepository;
    private final OrderRefundTaskRepository refundTaskRepository;

    // 1:1 문의 등록 — 답변은 어드민(운영자)만 등록한다
    @Transactional
    public InquiryRegisterResponse registerInquiry(Long userId, InquiryRegisterRequest request) {
        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (request.isSanctionAppeal()) {
            return registerSanctionAppeal(user, request);
        }
        if (request.getRefundTaskId() != null) {
            return registerRefundAccountNotice(user, request);
        }
        OrderClaim disputed = request.getClaimId() == null ? null
                : requireDisputableClaim(userId, request.getClaimId(), request.getType(), request.getOrderId());
        Long orderId = disputed == null ? request.getOrderId() : disputed.getOrderId();
        requireOwnOrder(userId, orderId);

        OneToOneInquiry inquiry = OneToOneInquiry.builder()
                .user(user)
                .type(request.getType())
                .content(request.getContent())
                .imageUrls(request.getImageUrls())
                .orderId(orderId)
                .claimId(disputed == null ? null : disputed.getId())
                .build();

        inquiryRepository.save(inquiry);
        if (disputed != null) {
            claimDisputeService.file(disputed, inquiry.getId(), LocalDateTime.now());
        }
        return InquiryRegisterResponse.builder()
                .inquiryId(inquiry.getId())
                .build();
    }

    /**
     * 「계정 이용 정지」 소명(C20 1d · 51-6 설계서 5-1) — 이용 정지 중에만 · 유형은 계정 · 관련 주문 없음 · 답변 전 소명 문의는 정지당 1건(반려 이의와
     * 같은 규칙). 별도 이의 신청 화면이 없어 소명 창구는 이 문의 하나다(§25-4) — 문의에 정지 행을 붙여 어드민 해제 모달이 바로 찾게 한다.
     */
    private InquiryRegisterResponse registerSanctionAppeal(Users user, InquiryRegisterRequest request) {
        UserSanction sanction = user.getStatus() != UserStatus.SUSPENDED ? null
                : sanctionRepository.findByUserIdAndReleasedAtIsNull(user.getId()).orElse(null);
        if (sanction == null) {
            throw new BusinessException(ErrorCode.SANCTION_APPEAL_NOT_AVAILABLE);
        }
        requireAppealShape(request.getType(), request.getOrderId());
        if (request.getClaimId() != null || request.getRefundTaskId() != null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "정지 문의에는 반품 · 교환 요청을 연결할 수 없습니다.");
        }
        if (inquiryRepository.findFirstBySanctionIdAndStatusOrderByIdDesc(sanction.getId(), InquiryStatus.WAITING).isPresent()) {
            throw new BusinessException(ErrorCode.SANCTION_APPEAL_ALREADY_EXISTS);
        }
        OneToOneInquiry inquiry = inquiryRepository.save(OneToOneInquiry.builder()
                .user(user)
                .type(CsCategory.ACCOUNT)
                .content(request.getContent())
                .imageUrls(request.getImageUrls())
                .sanctionId(sanction.getId())
                .build());
        return InquiryRegisterResponse.builder()
                .inquiryId(inquiry.getId())
                .build();
    }

    /**
     * 「환불 계좌 안내」(C10-5 · 1021 설계서 4-5) — 원래 결제액을 넘는 운임 환급은 계좌로 보내야 해 계좌를 이 문의로 받는다. 본인 주문의 송금 대기
     * 건만 · 유형은 취소/교환/반품 · 주문은 그 환급 건의 주문. 어드민 06c M3 이 이 문의를 「1:1 문의 #N 로 받은 계좌」로 찾는다.
     */
    private InquiryRegisterResponse registerRefundAccountNotice(Users user, InquiryRegisterRequest request) {
        // 남의 환급 건은 없는 것과 같다 — 존재를 드러내지 않는다.
        OrderRefundTask task = refundTaskRepository.findWithOrder(request.getRefundTaskId())
                .filter(found -> found.getOrder().getUser().getId().equals(user.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND));
        if (!task.isTransferable()) {
            throw new BusinessException(ErrorCode.REFUND_TRANSFER_NOT_PENDING);
        }
        if (request.getType() != CsCategory.CANCEL_EXCHANGE_RETURN) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "환불 계좌 안내 문의의 유형은 취소/교환/반품(CANCEL_EXCHANGE_RETURN)이어야 합니다.");
        }
        Long orderId = task.getOrder().getId();
        if (request.getClaimId() != null || (request.getOrderId() != null && !request.getOrderId().equals(orderId))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "환불 계좌 안내 문의는 그 환급 건의 주문에만 연결할 수 있습니다.");
        }
        OneToOneInquiry inquiry = inquiryRepository.save(OneToOneInquiry.builder()
                .user(user)
                .type(CsCategory.CANCEL_EXCHANGE_RETURN)
                .content(request.getContent())
                .imageUrls(request.getImageUrls())
                .orderId(orderId)
                .refundTaskId(task.getId())
                .build());
        return InquiryRegisterResponse.builder()
                .inquiryId(inquiry.getId())
                .build();
    }

    /** 소명 문의의 모양 — 유형은 계정, 관련 주문 칸은 노출하지 않는다(C20 1d). */
    private static void requireAppealShape(CsCategory type, Long orderId) {
        if (type != CsCategory.ACCOUNT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "정지 문의의 유형은 계정(ACCOUNT)이어야 합니다.");
        }
        if (orderId != null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "정지 문의에는 주문을 연결할 수 없습니다.");
        }
    }

    // 내 문의 내역 조회 (목록) — status가 있으면 해당 상태만 조회한다 ([답변 대기만] 필터)
    public PageResponse<InquiryListResponse> getMyInquiries(Long userId, InquiryStatus status, Pageable pageable) {
        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        Page<OneToOneInquiry> page = (status == null)
                ? inquiryRepository.findByUserOrderByCreatedAtDesc(user, pageable)
                : inquiryRepository.findByUserAndStatusOrderByCreatedAtDesc(user, status, pageable);

        Map<Long, InquiryOrderSummary> orderSummaries = loadOrderSummaries(page.getContent());

        return PageResponse.of(page.map(inquiry ->
                InquiryListResponse.from(inquiry, orderSummaries.get(inquiry.getOrderId()))));
    }

    /** 문의 내역 탭 건수 — 1:1 / 상품 문의를 한 번에 내려 탭 배지를 그린다 (C12) */
    public InquirySummaryResponse getInquirySummary(Long userId) {
        return InquirySummaryResponse.builder()
                .oneToOneTotal(inquiryRepository.countByUser_Id(userId))
                .oneToOneWaiting(inquiryRepository.countByUser_IdAndStatus(userId, InquiryStatus.WAITING))
                .productTotal(productInquiryRepository.countByUser_IdAndExposureStatusNot(userId, InquiryExposureStatus.DELETED))
                .productWaiting(productInquiryRepository.countByUser_IdAndStatusAndExposureStatusNot(userId, InquiryStatus.WAITING, InquiryExposureStatus.DELETED))
                .build();
    }

    // 문의 상세 조회
    public InquiryDetailResponse getInquiryDetail(Long userId, Long inquiryId) {
        OneToOneInquiry inquiry = inquiryRepository.findById(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA));

        // 본인의 문의인지 검증
        if (!inquiry.getUser().getId().equals(userId)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        InquiryOrderSummary order = loadOrderSummaries(List.of(inquiry)).get(inquiry.getOrderId());
        return InquiryDetailResponse.from(inquiry, order);
    }

    // 문의 수정
    @Transactional
    public void updateInquiry(Long userId, Long inquiryId, InquiryUpdateRequest request) {
        OneToOneInquiry inquiry = inquiryRepository.findByIdForUpdate(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA));

        if (!inquiry.getUser().getId().equals(userId)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        if (inquiry.isAnswered()) {
            throw new BusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        }
        Long orderId = request.getOrderId();
        if (inquiry.getClaimId() != null) {
            // 이의 문의는 대상 클레임 · 주문 · 유형이 고정이다 — 내용 · 사진만 고친다.
            requireDisputeShape(request.getType(), orderId, inquiry.getOrderId());
            orderId = inquiry.getOrderId();
        }
        if (inquiry.isSanctionAppeal()) {
            // 정지 소명도 유형 · 주문이 고정이다. 정지가 해제된 뒤에도 답변 전이면 고칠 수 있다 — 이미 접수된 문의다.
            requireAppealShape(request.getType(), orderId);
        }
        requireOwnOrder(userId, orderId);

        inquiry.update(
                request.getType(),
                request.getContent(),
                request.getImageUrls(),
                orderId
        );
    }

    /**
     * 반려 이의로 걸 수 있는 클레임인가(기획 §38-8 B-12 · 앱 자동 연결) — 본인 것 · 반려 보류 중 · 답변 전인 이의가 아직 없음.
     * 교환 반려도 받는다(이의 기록 · 운영자 답변은 같다). 인용은 반품만 된다(어드민 06b).
     */
    private OrderClaim requireDisputableClaim(Long userId, Long claimId, CsCategory type, Long orderId) {
        // 남의 클레임은 없는 것과 같다 — 앱 클레임 API 와 같은 규칙(존재를 드러내지 않는다).
        OrderClaim claim = claimRepository.findById(claimId)
                .filter(found -> found.getUserId().equals(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
        requireDisputeShape(type, orderId, claim.getOrderId());
        // 반려 한 건에 이의는 한 번(68 계획 · AH-34) — 답변(판정)이 끝난 뒤 다시 내면 결제 기한이 계속 멈춘다.
        var previous = claim.getDisputeInquiryId() == null ? java.util.Optional.<OneToOneInquiry>empty()
                : inquiryRepository.findById(claim.getDisputeInquiryId());
        if (previous.isPresent()) {
            throw new BusinessException(previous.get().isAnswered()
                    ? ErrorCode.CLAIM_DISPUTE_CLOSED : ErrorCode.CLAIM_DISPUTE_ALREADY_EXISTS);
        }
        // 반려(원래 상품을 보내기 전) · 사유 번복(뺀 배송비)만(68 계획 · AH-26). 한 번 낸 이의의 안내가 먼저다.
        if (claimDisputeService.targetOf(claim) == null) {
            throw new BusinessException(ErrorCode.CLAIM_STATE_CHANGED, "지금은 이의를 낼 수 없는 요청이에요. 1:1 문의로 보내 주세요.");
        }
        return claim;
    }

    /** 이의 문의의 모양 — 유형은 취소/교환/반품, 주문은 비우거나 클레임의 주문. */
    private static void requireDisputeShape(CsCategory type, Long orderId, Long claimOrderId) {
        if (type != CsCategory.CANCEL_EXCHANGE_RETURN) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "이의 제기 문의의 유형은 취소/교환/반품이어야 합니다.");
        }
        if (orderId != null && !orderId.equals(claimOrderId)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "이의 대상 요청의 주문과 다른 주문입니다.");
        }
    }

    /**
     * 연결하려는 주문이 본인 것인지. 문의 카드({@link InquiryOrderSummary})는 연결된 주문의 상품명·썸네일·주문번호를 그리므로
     * 남의 주문 ID를 받으면 그 주문 정보가 내 화면에 나온다. 주문 상태는 보지 않는다 — 결제 대기·만료 주문도
     * 「결제가 안 돼요」(ORDER_PAYMENT) 문의의 대상이다.
     */
    private void requireOwnOrder(Long userId, Long orderId) {
        if (orderId != null && !orderRepository.existsByIdAndUser_Id(orderId, userId)) {
            throw new BusinessException(ErrorCode.ORDER_ACCESS_DENIED);
        }
    }

    // 문의 삭제 (물리 삭제)
    @Transactional
    public void deleteInquiry(Long userId, Long inquiryId) {
        OneToOneInquiry inquiry = inquiryRepository.findByIdForUpdate(inquiryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA));

        if (!inquiry.getUser().getId().equals(userId)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        if (inquiry.isAnswered()) {
            throw new BusinessException(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        }

        if (inquiry.getClaimId() != null) {
            claimRepository.findById(inquiry.getClaimId())
                    .ifPresent(claim -> claimDisputeService.withdraw(claim, inquiryId, LocalDateTime.now()));
        }
        inquiryBrandCheckService.closeByDeletion(inquiryId, LocalDateTime.now());
        inquiryRepository.delete(inquiry);
    }

    /** 1:1 문의 유형 목록 조회 (§17-2-1 — 5종 단일 레벨) */
    public List<InquiryCategoryResponse> getInquiryCategories() {
        return Arrays.stream(CsCategory.values())
                .map(type -> new InquiryCategoryResponse(type.name(), type.getDescription()))
                .toList();
    }

    /**
     * 문의에 연결된 주문을 주문 ID로 한 번에 조회해 주문 카드용 요약으로 만든다.
     * 주문을 연결하지 않은 문의(orderId = null)는 결과에 포함되지 않아 화면에서도 블록이 노출되지 않는다.
     */
    private Map<Long, InquiryOrderSummary> loadOrderSummaries(List<OneToOneInquiry> inquiries) {
        Set<Long> orderIds = inquiries.stream()
                .map(OneToOneInquiry::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (orderIds.isEmpty()) {
            return new HashMap<>();
        }

        Map<Long, InquiryOrderSummary> summaries = new HashMap<>();
        for (Order order : orderRepository.findAllByIdInWithProducts(orderIds)) {
            summaries.put(order.getId(), InquiryOrderSummary.from(order));
        }
        return summaries;
    }
}
