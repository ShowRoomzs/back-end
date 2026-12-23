package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.service.MarketDescriptionPolicy;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 제안서 원본 저장(61 설계서 3-2 · 3-5). 사본은 여기서 만들지 않는다 — 보내거나 내려받을 때({@link ProposalSnapshotFactory}).
 * 브랜드 소개는 원본이 아니라 {@code Market.marketDescription} 을 고친다(0-8) — 기획 제외 {@code MarketService} 는 거치지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ProposalService {

    public static final int MAX_LIVE_PROPOSALS = 10;

    private final ProposalRepository proposalRepository;
    private final ProductRepository productRepository;

    @Transactional
    public Proposal create(Market market, ProposalForm raw, LocalDateTime now) {
        if (proposalRepository.countByMarketIdAndDeletedAtIsNull(market.getId()) >= MAX_LIVE_PROPOSALS) {
            throw new BusinessException(ErrorCode.PROPOSAL_LIMIT_EXCEEDED);
        }
        ProposalForm form = ProposalValidator.normalize(raw);
        ProposalValidator.validate(form, market.getId(), productsOf(form), null, KstDates.today(now));
        applyBrandIntro(market, form);
        return proposalRepository.save(Proposal.create(market.getId(), form));
    }

    /** 고침 — 행을 잡고 읽은 때의 버전과 비교한다(다르면 409). 행 잠금이 있으므로 같은 버전 두 요청이 동시에 와도 하나만 통과한다. */
    @Transactional
    public Proposal update(Market market, Long proposalId, ProposalForm raw, LocalDateTime now) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .filter(p -> !p.isDeleted() && Objects.equals(p.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
        if (raw.version() == null || !raw.version().equals(proposal.getVersion())) {
            throw new BusinessException(ErrorCode.PROPOSAL_VERSION_CONFLICT);
        }
        ProposalForm form = ProposalValidator.normalize(raw);
        ProposalValidator.validate(form, market.getId(), productsOf(form), proposal, KstDates.today(now));
        applyBrandIntro(market, form);
        proposal.apply(form);
        proposalRepository.flush();
        return proposal;
    }

    public Proposal getMine(Market market, Long proposalId) {
        return proposalRepository.findById(proposalId)
                .filter(p -> !p.isDeleted() && Objects.equals(p.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
    }

    public Map<Long, Product> productsOf(Proposal proposal) {
        return products(proposal.getItems().stream().map(i -> i.getProductId()).toList());
    }

    public Map<Long, Product> productsOf(Collection<Proposal> proposals) {
        return products(proposals.stream().flatMap(p -> p.getItems().stream()).map(i -> i.getProductId()).distinct().toList());
    }

    private Map<Long, Product> productsOf(ProposalForm form) {
        if (form.items() == null) {
            return Map.of();
        }
        return products(form.items().stream().map(ProposalForm.Item::productId).filter(Objects::nonNull).distinct().toList());
    }

    private Map<Long, Product> products(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return productRepository.findByProductIdIn(ids).stream()
                .collect(Collectors.toMap(Product::getProductId, Function.identity()));
    }

    /**
     * 브랜드 소개(3-5) — 고쳤을 때만 온다. 화면이 읽은 값의 해시가 지금 값과 다르면 다른 탭에서 바뀐 것이므로 덮어쓰지 않고 409.
     */
    private void applyBrandIntro(Market market, ProposalForm form) {
        if (form.brandIntro() == null) {
            return;
        }
        String current = MarketDescriptionPolicy.normalize(market.getMarketDescription());
        if (!Objects.equals(form.brandIntroBase(), MarketDescriptionPolicy.hash(current))) {
            throw new BusinessException(ErrorCode.PROPOSAL_BRAND_INTRO_CHANGED);
        }
        String next = MarketDescriptionPolicy.normalize(form.brandIntro());
        if (MarketDescriptionPolicy.isTooLong(next)) {
            throw new DetailedBusinessException(ErrorCode.PROPOSAL_VALIDATION_FAILED, ErrorCode.PROPOSAL_VALIDATION_FAILED.getMessage(),
                    Map.of("violations", List.of(new ProposalViolation("brandIntro", "TOO_LONG",
                            "브랜드 소개는 " + MarketDescriptionPolicy.MAX_LENGTH + "자까지 쓸 수 있어요."))));
        }
        market.setMarketDescription(next);
    }
}
