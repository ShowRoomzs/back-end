package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.inquiry.service.AdminInquiryService;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.OrderClaimService;

import java.time.LocalDateTime;

/**
 * 반려 이의 인용 + 연결된 1:1 문의 답변(1226 AJ-2) — 한 트랜잭션이라 인용만 되고 문의가 「접수」로 남는 일이 없다. 재발송비 결제 취소는
 * 커밋 뒤에 해야 해서 여기 넣지 않는다({@code AdminClaimService.acceptDispute}).
 */
@Component
@RequiredArgsConstructor
class AdminDisputeAcceptor {

    static final String RESULT_ANSWER = "보내 주신 이의를 검토해 반품 반려를 취소했어요. 환불을 진행할게요. 환불 금액과 진행 상황은 주문 상세에서 확인해 주세요.";

    private final OrderClaimService claimService;
    private final OrderClaimRepository claimRepository;
    private final OneToOneInquiryRepository inquiryRepository;
    private final AdminInquiryService inquiryService;

    @Transactional
    OrderClaimService.DisputeAcceptance accept(Long claimId, Long adminId, String detail) {
        // 인용하면 클레임 상태가 바뀐다 — 연결된 문의는 먼저 읽어 둔다.
        Long inquiryId = claimRepository.findById(claimId).map(OrderClaim::getDisputeInquiryId).orElse(null);
        OrderClaimService.DisputeAcceptance accepted =
                claimService.acceptRejectionDispute(claimId, adminId, detail, LocalDateTime.now());
        if (inquiryId != null) {
            inquiryRepository.findById(inquiryId)
                    .ifPresent(inquiry -> inquiryService.answerWithResult(inquiry, adminId, RESULT_ANSWER));
        }
        return accepted;
    }
}
