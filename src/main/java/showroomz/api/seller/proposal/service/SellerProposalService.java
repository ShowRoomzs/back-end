package showroomz.api.seller.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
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
import showroomz.domain.proposal.service.ProposalValidator;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.InviteLinkStatus;
import showroomz.domain.proposal.type.ProposalPeriodType;
import showroomz.domain.proposal.type.ProposalPostTiming;
import showroomz.domain.proposal.type.ProposalPriceDisclosure;
import showroomz.domain.proposal.type.ProposalRecipientTab;
import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.domain.proposal.type.ProposalTeaserStory;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.math.BigDecimal;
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

    /** 초안(P1a) — 진열 상위 N개 · 공구가는 정가의 85%(10원 내림) · 리워드율 10%. */
    static final int DRAFT_PRODUCT_COUNT = 3;
    static final BigDecimal DRAFT_GROUP_BUY_RATIO = new BigDecimal("0.85");
    static final BigDecimal DRAFT_REWARD_RATE = new BigDecimal("10.0");
    static final int RECENT_RECIPIENTS = 8;

    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final ProductRepository productRepository;
    private final ProposalRepository proposalRepository;
    private final ProposalSendRepository sendRepository;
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
        List<ProposalListResponse.Item> items = proposals.stream().map(p -> {
            List<ProposalSend> sends = latest.getOrDefault(p.getId(), List.of());
            List<String> thumbs = p.getItems().stream().map(i -> products.get(i.getProductId())).filter(Objects::nonNull)
                    .map(Product::getThumbnailUrl).filter(Objects::nonNull).limit(3).toList();
            return new ProposalListResponse.Item(p.getId(), p.getTitle(), thumbs, p.getItems().size(),
                    ProposalRecipientReader.count(sends, ProposalSendStatus.ACCEPTED, now),
                    ProposalRecipientReader.count(sends, ProposalSendStatus.REJECTED, now), p.getModifiedAt(),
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
                ProposalBrandView.of(market), ProposalShippingView.of(market), contact, draft(market, displayed, contact),
                proposalRepository.countByMarketIdAndDeletedAtIsNull(market.getId()), ProposalService.MAX_LIVE_PROPOSALS);
    }

    @Transactional
    public ProposalSaveResponse create(String sellerEmail, ProposalForm form) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.create(market, form, LocalDateTime.now());
        proposalRepository.flush();
        return new ProposalSaveResponse(p.getId(), p.getVersion());
    }

    @Transactional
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
        List<ProposalRecipientItem> recent = recipientReader.toItems(latest.stream().limit(RECENT_RECIPIENTS).toList(), null, now);
        List<ContractFormSourcesResponse.ProductOption> itemProducts = p.getItems().stream()
                .sorted(Comparator.comparing(ProposalItem::getSortOrder))
                .map(i -> products.get(i.getProductId())).filter(Objects::nonNull)
                .map(SellerProposalService::productOption).toList();
        return new ProposalDetailResponse(p.getId(), p.getVersion(), p.getCreatedAt(), p.getModifiedAt(), ProposalForms.of(p),
                itemProducts, ProposalBrandView.of(market), ProposalShippingView.of(market),
                ProposalSendabilityPolicy.evaluate(p, products, now),
                new ProposalDetailResponse.Stats(ProposalRecipientReader.count(latest, ProposalSendStatus.ACCEPTED, now),
                        ProposalRecipientReader.count(latest, ProposalSendStatus.REJECTED, now)),
                recent, latest.size(), publicLink(p));
    }

    public ProposalForm duplicateForm(String sellerEmail, Long proposalId) {
        Market market = getMyMarket(sellerEmail);
        return ProposalForms.duplicateOf(proposalService.getMine(market, proposalId));
    }

    public ProposalRecipientListResponse recipients(String sellerEmail, Long proposalId, ProposalRecipientTab tab, String keyword) {
        Market market = getMyMarket(sellerEmail);
        Proposal p = proposalService.getMine(market, proposalId);
        LocalDateTime now = LocalDateTime.now();
        List<ProposalSend> latest = recipientReader.latestPerRecipient(p.getId());
        ProposalRecipientTab t = tab == null ? ProposalRecipientTab.ALL : tab;
        List<ProposalSend> inTab = latest.stream().filter(s -> t.getStatuses().contains(s.displayStatus(now))).toList();
        return new ProposalRecipientListResponse(ProposalRecipientReader.tabs(latest, now), recipientReader.toItems(inTab, keyword, now));
    }

    private ProposalDetailResponse.PublicLink publicLink(Proposal p) {
        List<ProposalInviteLink> open = inviteLinkRepository.findByProposalIdAndKindAndStatus(p.getId(), InviteLinkKind.PUBLIC,
                InviteLinkStatus.OPEN);
        long applicants = sendRepository.findByProposalIdAndStatusIn(p.getId(), java.util.EnumSet.allOf(ProposalSendStatus.class))
                .stream().filter(s -> s.getChannel() == ProposalSendChannel.PUBLIC_LINK).count();
        if (!open.isEmpty()) {
            ProposalInviteLink latest = open.stream().max(Comparator.comparing(ProposalInviteLink::getId)).get();
            return new ProposalDetailResponse.PublicLink("OPEN", inviteUrls.of(latest.getCode()), applicants, null);
        }
        if (p.getPublicLinkClosedAt() != null) {
            return new ProposalDetailResponse.PublicLink("CLOSED", null, applicants, p.getPublicLinkClosedAt());
        }
        return new ProposalDetailResponse.PublicLink("NONE", null, applicants, null);
    }

    /** 「초안을 채워 드려요」(P1a) — 저장 검증을 통과하는 기본값. 공구 기간은 일수(7일 · 조율 가능)로 둬 날짜 규칙에 걸리지 않게 한다. */
    private static ProposalForm draft(Market market, List<Product> displayed, ProposalFormSourcesResponse.Contact contact) {
        List<ProposalForm.Item> items = displayed.stream()
                .filter(p -> p.getRegularPrice() != null && p.getRegularPrice() >= 10)
                .limit(DRAFT_PRODUCT_COUNT)
                .map(p -> new ProposalForm.Item(p.getProductId(), draftPrice(p.getRegularPrice()), DRAFT_REWARD_RATE, null))
                .toList();
        String title = (market.getMarketName() == null ? "" : market.getMarketName() + " ") + "공구 제안";
        if (title.length() > ProposalValidator.TITLE_MAX) {
            title = title.substring(0, ProposalValidator.TITLE_MAX);
        }
        return new ProposalForm(null, title, 14, contact.name(), contact.email(), contact.phone(), false, null, null, null,
                items, true, null, null, ProposalPeriodType.DAYS, null, null, 7, true, ProposalSampleType.NONE, null,
                null, null, null, 0, 1, 0, ProposalPostTiming.OPEN_DAY, ProposalTeaserStory.NONE, null, null, null, null,
                false, null, ProposalPriceDisclosure.ALLOWED, false, null, null, null);
    }

    static int draftPrice(int regular) {
        int price = new BigDecimal(regular).multiply(DRAFT_GROUP_BUY_RATIO).intValue() / 10 * 10;
        return Math.max(10, Math.min(price, regular / 10 * 10));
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
