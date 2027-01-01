package showroomz.api.common.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.common.product.service.ProductNoticeViews;
import showroomz.api.common.proposal.dto.ProposalInviteProductResponse;
import showroomz.api.common.proposal.dto.ProposalInviteViewResponse;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductImage;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalItemRules;
import showroomz.domain.proposal.service.ProposalLinkResolver;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.global.config.properties.ProposalProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 제안 링크 화면(01m I1 · I1c · I7 · 69 계획 3-10) — 로그인 없이 읽는 값 조립. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProposalInvitePageService {

    /** 링크 미리보기를 만들러 오는 로봇 — 사람이 연 것으로 세지 않는다. */
    private static final Pattern BOT = Pattern.compile(
            "bot|crawl|spider|slurp|preview|scrap|facebookexternalhit|facebookcatalog|meta-external|whatsapp|telegram|yeti|daum|curl|wget"
                    + "|python-requests|okhttp|headless", Pattern.CASE_INSENSITIVE);

    private final ProposalInviteService inviteService;
    private final ProposalLinkResolver linkResolver;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final ProductNoticeViews noticeViews;
    private final ProposalProperties properties;

    /** @param countableProposalId 열람 수에 넣을 제안서 — 세지 않는 요청이면 null */
    public record Page(ProposalInviteViewResponse body, Long countableProposalId) {
    }

    public Page view(String code, UserPrincipal principal, String visitorToken, String userAgent, boolean preview, LocalDateTime now) {
        ProposalInviteService.InviteView v = inviteService.view(code, member(principal), visitorToken, now);
        ProposalLinkResolver.Resolved r = v.resolved();
        Map<Long, Product> products = r.isOpen() && v.content() != null ? productsOf(v.content()) : Map.of();
        ProposalInviteViewResponse body = ProposalInviteViewResponse.of(v, id -> isDetailAvailable(products.get(id), r.market()),
                properties.isContactAcceptEnabled());
        boolean countable = r.isOpen() && !preview && !isBot(userAgent) && !isOwner(principal, r.market());
        return new Page(body, countable ? r.proposal().getId() : null);
    }

    /**
     * 상품 상세(I1c) — 제안서에 담은 상품만. 가격 · 리워드 · 소개 · 옵션은 사본, 사진 · 설명 · 고시는 상품의 지금 값이다.
     * 재고 · 브랜드상품코드 · 처리 이력은 응답에 두지 않는다.
     */
    public ProposalInviteProductResponse product(String code, Long productId, LocalDateTime now) {
        ProposalLinkResolver.Resolved r = linkResolver.resolve(code, now);
        if (!r.isOpen()) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED);
        }
        ProposalSnapshotContent content = snapshotRepository.findById(r.link().getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED));
        ProposalSnapshotContent.Item item = content.items() == null ? null : content.items().stream()
                .filter(i -> Objects.equals(i.productId(), productId)).findFirst().orElse(null);
        Product product = item == null ? null : productRepository.findById(productId).orElse(null);
        if (!isDetailAvailable(product, r.market())) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        List<String> images = Stream.concat(Stream.of(product.getThumbnailUrl() == null ? "" : product.getThumbnailUrl()),
                        product.getProductImages().stream()
                                .sorted(Comparator.comparing(ProductImage::getOrder, Comparator.nullsLast(Comparator.naturalOrder())))
                                .map(ProductImage::getUrl))
                .filter(url -> url != null && !url.isBlank()).distinct().toList();
        return new ProposalInviteProductResponse(productId, r.market().getMarketName(), item.name(), images, item.regularPrice(),
                item.groupBuyPrice(), item.discountRate(), item.unitRewardMin(), item.unitRewardMax(), item.introduction(),
                item.options() == null ? List.of() : item.options().stream()
                        .map(o -> new ProposalInviteProductResponse.Option(o.name(), o.groupBuyPrice(), o.unitReward())).toList(),
                product.getDescription(), noticeViews.items(product));
    }

    private Map<Long, Product> productsOf(ProposalSnapshotContent content) {
        List<Long> ids = content.items() == null ? List.of()
                : content.items().stream().map(ProposalSnapshotContent.Item::productId).filter(Objects::nonNull).distinct().toList();
        return productRepository.findAllById(ids).stream().collect(Collectors.toMap(Product::getProductId, Function.identity()));
    }

    /** 지웠거나 진열을 내린 상품은 상세를 열 수 없다. */
    private static boolean isDetailAvailable(Product product, Market market) {
        return product != null && product.getDeletedAt() == null
                && ProposalItemRules.productProblem(product, market.getId()) == null;
    }

    private Users member(UserPrincipal principal) {
        return principal == null || principal.getUserId() == null
                || (principal.getRoleType() != RoleType.USER && principal.getRoleType() != RoleType.CREATOR) ? null
                : userRepository.findById(principal.getUserId()).orElse(null);
    }

    /** 그 브랜드가 자기 링크를 열어 본 것 — 파트너센터 토큰이 실려 온 때만 알 수 있다(주소가 달라 보통은 {@code preview=true} 로 온다). */
    private static boolean isOwner(UserPrincipal principal, Market market) {
        return principal != null && principal.getRoleType() == RoleType.SELLER && market.getSeller() != null
                && Objects.equals(principal.getUsername(), market.getSeller().getEmail());
    }

    private static boolean isBot(String userAgent) {
        return userAgent == null || userAgent.isBlank() || BOT.matcher(userAgent).find();
    }
}
