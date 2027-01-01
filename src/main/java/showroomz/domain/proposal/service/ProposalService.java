package showroomz.domain.proposal.service;

import jakarta.persistence.LockModeType;
import jakarta.persistence.EntityManager;
import showroomz.global.config.properties.ProposalProperties;
import showroomz.domain.proposal.type.ProposalSaleMethod;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.market.entity.Market;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 제안서 원본 저장(61 설계서 3-2 · 3-5). 사본은 보내거나 내려받을 때 만든다({@link ProposalSnapshotFactory}). 고칠 때만 열린 링크와
 * 기다리는 건의 내용을 함께 바꾼다({@link ProposalRevisionService}).
 * 브랜드 소개도 제안서의 값이다 — 저장해도 프로필({@code Market.marketDescription})은 바뀌지 않는다(AK-79).
 */
@Service
@RequiredArgsConstructor
public class ProposalService {

    public static final int MAX_LIVE_PROPOSALS = 10;

    private final ProposalRepository proposalRepository;
    private final ProductRepository productRepository;
    private final ProposalProperties proposalProperties;
    private final ProposalRevisionService revisionService;
    private final EntityManager entityManager;

    @Transactional
    public Proposal create(Market market, ProposalForm raw) {
        if (proposalRepository.countByMarketIdAndDeletedAtIsNull(market.getId()) >= MAX_LIVE_PROPOSALS) {
            throw new BusinessException(ErrorCode.PROPOSAL_LIMIT_EXCEEDED);
        }
        ProposalForm form = ProposalValidator.normalize(raw);
        Map<Long, Product> products = productsOf(form);
        ProposalValidator.validate(form, market.getId(), products, proposalProperties.isContactAcceptEnabled());
        return proposalRepository.save(Proposal.create(market.getId(), ProposalValidator.alignOptions(form, products)));
    }

    /**
     * 고침 — 행을 잡고 읽은 때의 버전과 비교한다(다르면 409). 행 잠금이 있으므로 같은 버전 두 요청이 동시에 와도 하나만 통과한다.
     * 받는 사람에게 보이는 값이 바뀌었으면 공용 링크와 답을 기다리는 사람 것도 같은 트랜잭션에서 바꾼다(AK-120).
     */
    @Transactional
    public Proposal update(Market market, Long proposalId, ProposalForm raw, LocalDateTime now) {
        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .filter(p -> !p.isDeleted() && Objects.equals(p.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
        if (raw.version() == null || !raw.version().equals(proposal.getVersion())) {
            throw new BusinessException(ErrorCode.PROPOSAL_VERSION_CONFLICT);
        }
        ProposalForm form = ProposalValidator.normalize(raw);
        Map<Long, Product> products = productsOf(form);
        ProposalValidator.validate(form, market.getId(), products, proposalProperties.isContactAcceptEnabled()
                || proposal.getSaleMethod() == ProposalSaleMethod.EXTERNAL_LINK);
        // 저장 전후를 지금 상품으로 견준다 — 사본 해시에는 제목이 들어 있어 제목만 고쳐도 달라진다.
        ProposalForm before = ProposalForms.of(proposal, productsOf(proposal));
        proposal.apply(ProposalValidator.alignOptions(form, products));
        boolean contentChanged = !ProposalForms.sameForRecipient(before, ProposalForms.of(proposal, products));
        if (contentChanged) {
            proposal.markContentModified(now);
        }
        proposalRepository.flush();
        if (contentChanged) {
            revisionService.spread(proposal, market, products, now);
        }
        return proposal;
    }

    public Proposal getMine(Market market, Long proposalId) {
        return proposalRepository.findById(proposalId)
                .filter(p -> !p.isDeleted() && Objects.equals(p.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
    }

    /** 내 제안서를 잠그며 다시 읽는다 — 같은 트랜잭션에서 먼저 읽었어도 다른 쪽이 바꾼 내용 · 닫힘을 본다. */
    public Proposal lockMine(Market market, Long proposalId) {
        Proposal proposal = getMine(market, proposalId);
        entityManager.refresh(proposal, LockModeType.PESSIMISTIC_WRITE);
        if (proposal.isDeleted()) {
            throw new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND);
        }
        return proposal;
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
}
