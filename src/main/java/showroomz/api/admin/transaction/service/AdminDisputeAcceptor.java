package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.inquiry.service.AdminInquiryService;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.OrderClaimService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/**
 * 반려 이의 인용 + 연결된 1:1 문의 답변(1226 AJ-2) — 한 트랜잭션이라 인용만 되고 문의가 「접수」로 남는 일이 없다. 재발송비 결제 취소는
 * 커밋 뒤에 해야 해서 여기 넣지 않는다({@code AdminClaimService.acceptDispute}).
 */
@Component
@RequiredArgsConstructor
class AdminDisputeAcceptor {


    private final OrderClaimService claimService;
    private final OrderClaimRepository claimRepository;
    private final OneToOneInquiryRepository inquiryRepository;
    private final AdminInquiryService inquiryService;
    private final showroomz.domain.order.service.ClaimDisputeService disputeService;

    @Transactional
    OrderClaimService.DisputeAcceptance accept(Long claimId, Long adminId, String detail) {
        // 인용하면 클레임 상태가 바뀐다 — 연결된 문의는 먼저 읽어 둔다.
        Long inquiryId = claimRepository.findById(claimId).map(OrderClaim::getDisputeInquiryId).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        OrderClaimService.DisputeAcceptance accepted =
                claimService.acceptRejectionDispute(claimId, adminId, detail, now);
        if (inquiryId != null) {
            // 판정 기록 — 반려 유지와 동시에 눌렀으면 먼저 한 쪽만(68 계획 · AH-25 ⑤). 늦은 쪽은 되돌린다.
            if (claimRepository.decideDispute(claimId, "ACCEPTED", detail, adminId, now) != 1) {
                throw new BusinessException(ErrorCode.CLAIM_DISPUTE_CLOSED);
            }
            // 판정 사유를 그대로 1:1 문의 답변으로(AH-25 ② — 정해진 결과 글은 보내지 않는다).
            inquiryRepository.findById(inquiryId)
                    .ifPresent(inquiry -> inquiryService.answerWithResult(inquiry, adminId, detail));
        }
        // 판정이 적힌 뒤에 본다 — 같은 박스의 멈춘 기한이 다시 흐른다(사유 번복은 여기서 처음 푼다).
        claimRepository.findById(claimId).ifPresent(claim -> disputeService.resumeIfNoDispute(claim.getCollection().getId(), now));
        return accepted;
    }

    /** 반려 유지(68 계획 · AH-25) — 판정 사유를 1:1 문의 답변으로 등록 · 멈춘 기한은 다시 흐른다. */
    @Transactional
    LocalDateTime keep(Long claimId, Long adminId, String reason) {
        OrderClaim claim = claimRepository.findById(claimId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
        if (claim.getDisputeInquiryId() == null) {
            throw new BusinessException(ErrorCode.CLAIM_STATE_CHANGED, "이의가 접수되지 않은 요청이에요.");
        }
        Long inquiryId = claim.getDisputeInquiryId();
        LocalDateTime now = LocalDateTime.now();
        if (!disputeService.keepRejection(claim, adminId, reason, now)) {
            throw new BusinessException(ErrorCode.CLAIM_DISPUTE_CLOSED);
        }
        inquiryRepository.findById(inquiryId).ifPresent(inquiry -> inquiryService.answerWithResult(inquiry, adminId, reason));
        return now;
    }
}
