package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.claim.dto.SellerClaimRejectRequest;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.repository.OrderClaimHistoryRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.OrderClaimService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/**
 * 탈퇴한 브랜드의 반품 · 교환 검수를 운영자가 대신 판정한다(68 계획 · AH-8 · 파트너센터 약관 제23조⑦). 입력과 효과는 파트너센터 검수와 같고,
 * 이력은 운영자 이름으로 남는다. 환불이 정산 뒤에 나가면 기존 정산 후 환불 경로가 브랜드 반환 청구로 잡는다.
 */
@Component
@RequiredArgsConstructor
class AdminWithdrawnBrandInspector {

    private final OrderClaimRepository claimRepository;
    private final OrderClaimService claimService;
    private final OrderClaimHistoryRepository historyRepository;
    private final MarketRepository marketRepository;

    @Transactional
    void pass(Long claimId, Long adminId, boolean faultToSeller) {
        OrderClaim claim = requireWithdrawnBrand(claimId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        claimService.passInspection(claimId, claim.getMarketId(), adminId, faultToSeller, now);
        historyRepository.reattributeToAdmin(claim.getCollection().getId(), now, adminId);
    }

    @Transactional
    void reject(Long claimId, Long adminId, SellerClaimRejectRequest request) {
        OrderClaim claim = requireWithdrawnBrand(claimId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        claimService.rejectInspection(claimId, claim.getMarketId(), adminId,
                new OrderClaimService.RejectCommand(request.reasonCode(), request.detail(), request.rejectedQuantity(),
                        Boolean.TRUE.equals(request.faultChangedToSeller()), request.consumerMessage(),
                        request.evidenceImageUrls()), now);
        historyRepository.reattributeToAdmin(claim.getCollection().getId(), now, adminId);
    }

    private OrderClaim requireWithdrawnBrand(Long claimId) {
        OrderClaim claim = claimRepository.findById(claimId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
        boolean withdrawn = claim.getMarketId() != null
                && marketRepository.findById(claim.getMarketId()).map(Market::isWithdrawn).orElse(false);
        if (!withdrawn) {
            throw new BusinessException(ErrorCode.CLAIM_STATE_CHANGED, "탈퇴한 브랜드의 요청만 운영자가 검수할 수 있어요.");
        }
        return claim;
    }
}
