package showroomz.api.seller.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import showroomz.api.seller.settlement.dto.SellerSettlementDto;
import showroomz.domain.market.entity.Market;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.service.SettlementTaxDocumentService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/**
 * 파트너센터 현금영수증 확인 · 반려(개편정리 업데이트 2026-12-10 2-2) — 간이과세자(세금계산서 발급 불가) 인플루언서가 브랜드 사업자번호 앞으로 발급한
 * 지출증빙용 현금영수증을 <b>브랜드</b>가 확인한다(세금계산서의 운영팀 확인과 주체가 다르다). 반려하지 않으면 제출일 + 2영업일 끝에 자동 확인된다.
 * 소유 검사만 하고 도메인 서비스를 부른다. 결과는 갱신된 카드다.
 */
@Service
@RequiredArgsConstructor
public class SellerCashReceiptService {

    private final SellerSettlementAccessGuard accessGuard;
    private final SettlementTaxDocumentService taxDocumentService;
    private final SettlementRepository settlementRepository;
    private final SellerSettlementBlocks blocks;

    public SellerSettlementDto.CashReceipt confirm(String sellerEmail, Long settlementId) {
        return handle(sellerEmail, settlementId, null);
    }

    public SellerSettlementDto.CashReceipt reject(String sellerEmail, Long settlementId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반려 사유를 입력해 주세요.");
        }
        return handle(sellerEmail, settlementId, reason);
    }

    private SellerSettlementDto.CashReceipt handle(String sellerEmail, Long settlementId, String rejectNote) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Settlement owned = accessGuard.loadOwned(settlementId, market);
        Long sellerId = market.getSeller() == null ? null : market.getSeller().getId();
        taxDocumentService.confirmCashReceiptByBrand(owned.getId(), market.getId(), sellerId, rejectNote,
                LocalDateTime.now());
        Settlement reloaded = settlementRepository.findDetailById(settlementId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        return blocks.cashReceiptOf(reloaded);
    }
}
