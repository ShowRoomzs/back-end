package showroomz.api.seller.proposal.service;

import showroomz.global.config.properties.ProposalProperties;
import showroomz.domain.proposal.type.ProposalReplyDeadlineType;
import showroomz.domain.proposal.repository.ProposalLinkApplicationRepository;
import showroomz.domain.proposal.repository.ProposalContactRepository;
import showroomz.domain.proposal.entity.ProposalContact;
import showroomz.domain.market.service.MarketDescriptionPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.api.seller.proposal.dto.ProposalBrandView;
import showroomz.api.seller.proposal.dto.ProposalDetailResponse;
import showroomz.api.seller.proposal.dto.ProposalFormSourcesResponse;
import showroomz.api.seller.proposal.dto.ProposalListResponse;
import showroomz.api.seller.proposal.dto.ProposalRecipientItem;
import showroomz.api.seller.proposal.dto.ProposalRecipientListResponse;
import showroomz.api.seller.proposal.dto.ProposalSaveResponse;
import showroomz.api.seller.proposal.dto.ProposalShippingView;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.entity.ProposalItem;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.service.ProposalForms;
import showroomz.domain.proposal.service.ProposalInviteUrls;
import showroomz.domain.proposal.service.ProposalSendabilityPolicy;
import showroomz.domain.proposal.service.ProposalService;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.InviteLinkStatus;
import showroomz.domain.proposal.type.ProposalRecipientTab;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 파트너센터 제안서(P1 · P1a · P2 · P4 · P4a · 61 설계서 7-1). 저장 규칙은 {@link ProposalService}, 여기는 소유 판정과 응답 조립.
 * 남의 제안서 id 는 404 다(12-3).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerProposalService {

    static final int DRAFT_REPLY_DAYS = 14;
    static final int RECENT_RECIPIENTS = 5;

    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final ProductRepository productRepository;
    private final ProposalRepository proposalRepository;
    private final ProposalSendRepository sendRepository;
    private final ProposalContactRepository contactRepository;
    private final ProposalLinkApplicationRepository linkApplicationRepository;
    private final ProposalProperties proposalProperties;
    private final ProposalInviteLinkRepository inviteLinkRepository;
    private final ProposalService proposalService;
    private final ProposalRecipientReader recipientReader;
    private final ProposalInviteUrls inviteUrls;

    public ProposalListResponse list(String sellerEmail) {
        Market market = getMyMarket(sellerEmail);
        LocalDateTime now = LocalDateTime.now();
        List<Proposal> proposals = proposalRepository.findByMarketIdAndDeletedAtIsNullOrderByModifiedAtDesc(market.getId());
        Map<Long, Product> products = proposalService.productsOf(proposals);
        Map<Long, List<ProposalSend>> latest = recipientReader.latestPerRecipient(proposals.stream().map(Proposal::getId).toList());
        Map<Long, ProposalRecipientReader.LinkCounts> links = recipientReader.linkCounts(proposals.stream().map(Proposal::getId).toList());
        List<ProposalListResponse.Item> items = proposals.stream().map(p -> {
            ProposalRecipientReader.LinkCounts link = links.get(p.getId());
            List<ProposalSend> sends = latest.getOrDefault(p.getId(), List.of());
            List<String> thumbs = p.getItems().stream().map(i -> products.get(i.getProductId())).filter(Objects::nonNull)
                    .map(Product::getThumbnailUrl).filter(Objects::nonNull).limit(3).toList();
            return new ProposalListResponse.Item(p.getId(), p.getTitle(), thumbs, p.getItems().size(),
                    accepted(p, sends, link, now),
                    rejected(sends, now), p.getModifiedAt(),
                    ProposalSendabilityPolicy.evaluate(p, products, now));
        }).toList();
        return new ProposalListResponse(items, items.size(), ProposalService.MAX_LIVE_PROPOSALS);
    }

    public ProposalFormSourcesResponse formSources(String sellerEmail) {
        Seller seller = getSeller(sellerEmail);
        Market market = getMarket(seller);
        List<Product> displayed = productRepository.findDisplayedByMarketId(market.getId());
        ProposalFormSourcesResponse.Contact contact = new ProposalFormSourcesResponse.Contact(seller.getName(), seller.getEmail(),
                seller.getPhoneNumber());
        return new ProposalFormSourcesResponse(displayed.stream().map(SellerProposalService::productOption).toList(),
                ProposalBrandView.of(market), ProposalShippingView.of(market), contact, draft(market, contact),
                proposalRepository.countByMarketIdAndDeletedAtIsNull(market.getId()), ProposalService.MAX_LIVE_PROPOSALS,
                proposalProperties.isContactAcceptEnabled());
    }

    @Transactional
    public ProposalSaveResponse create(String sellerEmail, ProposalForm form) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.create(market, form);
        proposalRepository.flush();
        return new ProposalSaveResponse(p.getId(), p.getVersion());
    }

    /** 제안서를 잠근 뒤에 읽는 링크 · 보낸 건이 먼저 끝난 요청의 결과여야 한다 — 그래서 {@code READ_COMMITTED}. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProposalSaveResponse update(String sellerEmail, Long proposalId, ProposalForm form) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.update(market, proposalId, form, LocalDateTime.now());
        return new ProposalSaveResponse(p.getId(), p.getVersion());
    }

    public ProposalDetailResponse detail(String sellerEmail, Long proposalId) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.getMine(market, proposalId);
        LocalDateTime now = LocalDateTime.now();
        Map<Long, Product> products = proposalService.productsOf(p);
        List<ProposalSend> latest = recipientReader.latestPerRecipient(p.getId());
        ProposalRecipientReader.LinkCounts link = recipientReader.linkCounts(List.of(p.getId())).get(p.getId());
        List<ProposalContact> contacts = contactRepository.findByProposalIdOrderByAcceptedAtDescIdDesc(p.getId());
        List<ProposalRecipientItem> recent = recipientReader.merged(latest.stream().limit(RECENT_RECIPIENTS).toList(),
                contacts.stream().limit(RECENT_RECIPIENTS).toList(), null, now).stream().limit(RECENT_RECIPIENTS).toList();
        List<ContractFormSourcesResponse.ProductOption> itemProducts = p.getItems().stream()
                .sorted(Comparator.comparing(ProposalItem::getSortOrder))
                .map(i -> products.get(i.getProductId())).filter(Objects::nonNull)
                .map(SellerProposalService::productOption).toList();
        return new ProposalDetailResponse(p.getId(), p.getVersion(), p.getCreatedAt(), p.getModifiedAt(), ProposalForms.of(p, products),
                itemProducts, ProposalBrandView.of(market), ProposalShippingView.of(market),
                ProposalSendabilityPolicy.evaluate(p, products, now),
                new ProposalDetailResponse.Stats(accepted(p, latest, link, now), rejected(latest, now)),
                recent, latest.size() + contacts.size() + p.getPurgedContactCount(), publicLink(p, link, now),
                sendRepository.countWaiting(p.getId(), now), inviteLinkRepository.findByProposalIdAndStatus(p.getId(), InviteLinkStatus.OPEN)
                .stream().anyMatch(l -> !l.isPastDeadline(now)));
    }

    public ProposalForm duplicateForm(String sellerEmail, Long proposalId) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.getMine(market, proposalId);
        return ProposalForms.duplicateOf(p, proposalService.productsOf(p));
    }

    public ProposalRecipientListResponse recipients(String sellerEmail, Long proposalId, ProposalRecipientTab tab, String keyword) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.getMine(market, proposalId);
        LocalDateTime now = LocalDateTime.now();
        List<ProposalSend> latest = recipientReader.latestPerRecipient(p.getId());
        ProposalRecipientTab t = tab == null ? ProposalRecipientTab.ALL : tab;
        List<ProposalSend> inTab = latest.stream().filter(s -> t.getStatuses().contains(s.displayStatus(now))).toList();
        List<ProposalContact> contacts = contactRepository.findByProposalIdOrderByAcceptedAtDescIdDesc(p.getId());
        // 탭 숫자는 목록에 보이는 줄 수다 — 이름 없는 거절 · 지운 연락처는 세지 않는다(AK-94 · 95).
        Map<ProposalRecipientTab, Long> tabs = ProposalRecipientReader.tabs(latest, now);
        tabs.merge(ProposalRecipientTab.ALL, (long) contacts.size(), Long::sum);
        tabs.merge(ProposalRecipientTab.ACCEPTED, (long) contacts.size(), Long::sum);
        return new ProposalRecipientListResponse(tabs, recipientReader.merged(inTab,
                t.getStatuses().contains(ProposalSendStatus.ACCEPTED) ? contacts : List.of(), keyword, now));
    }

    /** 수락 인원 — 지운 연락처도 센다(줄은 사라져도 수는 남는다 · P4g). */
    private static long accepted(Proposal p, List<ProposalSend> latest, ProposalRecipientReader.LinkCounts link, LocalDateTime now) {
        return ProposalRecipientReader.count(latest, ProposalSendStatus.ACCEPTED, now) + link.contacts() + p.getPurgedContactCount();
    }

    /** 거절 인원 — 보낸 사람 안에서만. 링크에서 이름 없이 거절한 사람은 「공용 링크」 칸에만 센다(AK-94). */
    private static long rejected(List<ProposalSend> latest, LocalDateTime now) {
        return ProposalRecipientReader.count(latest, ProposalSendStatus.REJECTED, now);
    }

    private ProposalDetailResponse.PublicLink publicLink(Proposal p, ProposalRecipientReader.LinkCounts link, LocalDateTime now) {
        ProposalInviteLink open = inviteLinkRepository.findFirstByProposalIdAndKindAndStatusOrderByIdDesc(p.getId(),
                InviteLinkKind.PUBLIC, InviteLinkStatus.OPEN).orElse(null);
        String status = open != null ? "OPEN" : p.getPublicLinkClosedAt() != null ? "CLOSED" : "NONE";
        return new ProposalDetailResponse.PublicLink(status, open == null ? null : inviteUrls.of(open.getCode()),
                open == null ? null : open.getReplyDeadlineAt(),
                open != null && open.getReplyDeadlineAt() == null && p.isReplyUntilClosed(), open != null && open.isPastDeadline(now), link.opened(), linkApplicationRepository.countApplicants(p.getId()),
                link.declined(), sendRepository.countByProposalIdAndReplyUntilClosedTrueAndStatusIn(p.getId(), ProposalSendStatus.WAITING), open == null ? p.getPublicLinkClosedAt() : null);
    }

    /** 새 제안서의 처음 값(AK-74) — 상품 · 가격 · 조건은 채우지 않는다. */
    private static ProposalForm draft(Market market, ProposalFormSourcesResponse.Contact contact) {
        return new ProposalForm(null, null, ProposalReplyDeadlineType.DAYS, DRAFT_REPLY_DAYS, contact.name(), contact.email(),
                contact.phone(), false, MarketDescriptionPolicy.normalize(market.getMarketDescription()), null, List.of(), false, null,
                null, null, false, null, null, null, null, null, null, null);
    }

    static ContractFormSourcesResponse.ProductOption productOption(Product p) {
        List<ContractFormSourcesResponse.Variant> variants = p.getVariants().stream()
                .sorted(Comparator.comparing(ProductVariant::getVariantId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(v -> new ContractFormSourcesResponse.Variant(v.getVariantId(), v.getName(),
                        v.getRegularPrice() == null ? p.getRegularPrice() : v.getRegularPrice(), v.getStock(),
                        Boolean.TRUE.equals(v.getIsRepresentative())))
                .toList();
        return new ContractFormSourcesResponse.ProductOption(p.getProductId(), p.getName(), p.getRegularPrice(), p.getThumbnailUrl(),
                variants);
    }

    Market getMyMarket(String sellerEmail) {
        return getMarket(getSeller(sellerEmail));
    }

    private Seller getSeller(String sellerEmail) {
        return sellerRepository.findByEmail(sellerEmail).orElseThrow(() -> new BusinessException(ErrorCode.SELLER_NOT_FOUND));
    }

    private Market getMarket(Seller seller) {
        return marketRepository.findBySeller(seller).orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));
    }
}
