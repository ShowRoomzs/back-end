package showroomz.api.seller.home.service;

import java.util.EnumSet;
import java.util.Set;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.groupbuy.repository.GroupBuyPostRepository;
import showroomz.domain.groupbuy.type.GroupBuyPostStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.contract.entity.Contract;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.home.dto.SellerHomeDto;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 첫 공구 가이드(1017 설계서 4-1 guide · 4-4) — 「시스템이 자동 판정 · 체크를 사람이 누르지 않는다」. 단계 판정은 매번 계산하고
 * 숨김 시각만 저장한다({@code market.home_guide_hidden_at}). 첫 공구가 오픈되면 숨김과 무관하게 사라진다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerHomeGuideService {

    static final String BRAND_INFO = "BRAND_INFO";
    static final String PRODUCT = "PRODUCT";
    static final String CONNECTION = "CONNECTION";
    static final String CONTRACT = "CONTRACT";
    static final String OPEN = "OPEN";

    /** 앞선 순서 — 공구에 가까운 상태가 먼저다. 끝난 계약(거절 · 만료 · 취소 · 해지)은 가이드에 남기지 않는다. */
    private static final List<ContractStatus> CONTRACT_ORDER = List.of(ContractStatus.CONCLUSION_PENDING,
            ContractStatus.SIGNING, ContractStatus.REVIEW_PENDING, ContractStatus.REVIEW_REJECTED, ContractStatus.DRAFT);
    private static final Set<GroupBuyStatus> WAITING_OPEN = EnumSet.of(GroupBuyStatus.PREPARING, GroupBuyStatus.READY);

    private final ProductRepository productRepository;
    private final ConnectionRepository connectionRepository;
    private final ContractRepository contractRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final MarketRepository marketRepository;
    private final ConnectionRequestRepository connectionRequestRepository;
    private final GroupBuyPostRepository groupBuyPostRepository;

    public SellerHomeDto.Guide read(Market market) {
        Long marketId = market.getId();
        long connected = connectionRepository.countConnectedPairsByMarket(marketId);
        boolean opened = groupBuyRepository.existsByMarket_IdAndOpenedAtIsNotNull(marketId);

        Map<String, Boolean> done = new LinkedHashMap<>();
        done.put(BRAND_INFO, true); // 홈에 들어온 셀러는 입점 승인을 마쳤다
        done.put(PRODUCT, productRepository.countSellingByMarket(marketId)
                + productRepository.countSoldOutByMarket(marketId) >= 1);
        done.put(CONNECTION, connected >= 1);
        done.put(CONTRACT, hasConcluded(marketId));
        done.put(OPEN, opened);

        List<SellerHomeDto.GuideStep> steps = new ArrayList<>();
        String currentStep = null;
        int completed = 0;
        for (Map.Entry<String, Boolean> step : done.entrySet()) {
            steps.add(new SellerHomeDto.GuideStep(step.getKey(), step.getValue()));
            if (step.getValue()) {
                completed++;
            } else if (currentStep == null) {
                currentStep = step.getKey();
            }
        }
        String connectedName = connected == 0 ? null
                : connectionRepository.findLatestConnectedPairsByMarket(marketId, PageRequest.of(0, 1)).stream()
                        .findFirst().map(Connection::getCreator).map(c -> c.getShowroomName()).orElse(null);
        boolean hidden = market.getHomeGuideHiddenAt() != null;
        return new SellerHomeDto.Guide(!hidden && !opened, hidden, completed, currentStep, steps,
                current(marketId, currentStep), connected,
                connectedName, market.getShippingLeadDays());
    }

    /** [가이드 숨기기] — 다시 켜는 UI 는 없지만 {@code hidden=false} 도 받는다. */
    @Transactional
    public SellerHomeDto.Guide updateHidden(Long marketId, boolean hidden) {
        Market market = marketRepository.findById(marketId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));
        market.updateHomeGuideHidden(hidden, LocalDateTime.now());
        return read(market);
    }

    /** 지금 단계의 안쪽 상태(1220 X-2) — 지금 단계 하나만 읽는다. */
    private SellerHomeDto.GuideCurrent current(Long marketId, String step) {
        if (CONNECTION.equals(step)) {
            return new SellerHomeDto.GuideCurrent(new SellerHomeDto.GuideConnection(
                    connectionRequestRepository.countByMarket_IdAndStatus(marketId, ConnectionRequestStatus.PENDING)), null, null);
        }
        if (CONTRACT.equals(step)) {
            return new SellerHomeDto.GuideCurrent(null, frontContract(marketId), null);
        }
        if (OPEN.equals(step)) {
            return new SellerHomeDto.GuideCurrent(null, null, firstOpening(marketId));
        }
        return null;
    }

    private SellerHomeDto.GuideContract frontContract(Long marketId) {
        for (ContractStatus status : CONTRACT_ORDER) {
            Contract contract = contractRepository.findGuideCandidates(marketId, status, PageRequest.of(0, 1)).stream()
                    .findFirst().orElse(null);
            if (contract == null) {
                continue;
            }
            boolean signing = status == ContractStatus.SIGNING;
            return new SellerHomeDto.GuideContract(contract.getId(), status,
                    signing ? contract.getBrandSignedAt() != null : null,
                    signing ? contract.getSignatureDeadlineAt() : null);
        }
        return new SellerHomeDto.GuideContract(null, null, null, null);
    }

    private SellerHomeDto.GuideOpen firstOpening(Long marketId) {
        GroupBuy first = groupBuyRepository.findByMarketAndStatuses(marketId, WAITING_OPEN).stream()
                .min(java.util.Comparator.comparing(GroupBuy::getStartAt)).orElse(null);
        if (first == null) {
            return new SellerHomeDto.GuideOpen(null, null, null, null);
        }
        GroupBuyPostStatus post = GroupBuyPostStatus.of(
                groupBuyPostRepository.findByGroupBuyId(first.getId()).orElse(null), first);
        return new SellerHomeDto.GuideOpen(first.getId(), first.getStartAt(), post, post.getLabel());
    }

    private boolean hasConcluded(Long marketId) {
        for (Object[] row : contractRepository.countByStatus(marketId)) {
            if (row[0] == ContractStatus.CONCLUDED && (Long) row[1] > 0) {
                return true;
            }
        }
        return false;
    }
}
