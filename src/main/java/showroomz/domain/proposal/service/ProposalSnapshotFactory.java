package showroomz.domain.proposal.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.market.entity.Market;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalItem;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.global.utils.RewardCalculator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * 사본 조립(61 설계서 3-6) — 원본 + 그때의 브랜드 · 상품 · 배송 값을 굳히고, 키 순서를 고정해 직렬화한 SHA-256 이 같으면 기존 사본을 다시 쓴다
 * (같은 내용을 열 명에게 보내도 사본은 1행). 사본은 저장 때 만들지 않는다 — 보내거나 내려받을 때.
 */
@Component
@RequiredArgsConstructor
public class ProposalSnapshotFactory {

    /** 진행 일정 자동 간격(3-3). */
    public static final int DEFAULT_SAMPLE_OFFSET_DAYS = 3;
    public static final int DEFAULT_DRAFT_DAYS_BEFORE = 4;
    public static final int DEFAULT_CONTRACT_DAYS_BEFORE = 3;

    static final ObjectMapper MAPPER = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    private final ProposalSnapshotRepository snapshotRepository;

    /** 사본 확보 — 같은 내용이면 있던 행. */
    @Transactional
    public ProposalSnapshot obtain(Proposal proposal, Market market, Map<Long, Product> products, LocalDateTime now) {
        ProposalSnapshotContent content = assemble(proposal, market, products);
        String json = toJson(content);
        String hash = sha256(json);
        return snapshotRepository.findByProposalIdAndContentHash(proposal.getId(), hash)
                .orElseGet(() -> snapshotRepository.save(ProposalSnapshot.of(proposal.getId(), hash, json, now)));
    }

    public static ProposalSnapshotContent read(ProposalSnapshot snapshot) {
        return read(snapshot.getContent());
    }

    public static ProposalSnapshotContent read(String json) {
        try {
            return MAPPER.readValue(json, ProposalSnapshotContent.class);
        } catch (Exception e) {
            throw new IllegalStateException("제안서 사본을 읽을 수 없습니다", e);
        }
    }

    public static ProposalSnapshotContent assemble(Proposal p, Market market, Map<Long, Product> products) {
        List<ProposalSnapshotContent.Item> items = new ArrayList<>();
        BigDecimal minRate = null;
        BigDecimal maxRate = null;
        for (ProposalItem item : p.getItems()) {
            Product product = products.get(item.getProductId());
            if (product == null) {
                continue;
            }
            BigDecimal rate = item.getRewardRate().setScale(1, RoundingMode.HALF_UP);
            minRate = minRate == null || rate.compareTo(minRate) < 0 ? rate : minRate;
            maxRate = maxRate == null || rate.compareTo(maxRate) > 0 ? rate : maxRate;
            items.add(itemOf(item, product, rate));
        }
        ProposalSnapshotContent.Contact contact = new ProposalSnapshotContent.Contact(p.getContactName(), p.getContactEmail(),
                p.isContactPhoneVisible() ? p.getContactPhone() : null);
        ProposalSnapshotContent.Brand brand = new ProposalSnapshotContent.Brand(market.getId(), market.getMarketName(),
                market.getMarketImageUrl(), market.getBrandSiteUrl(), market.getMarketDescription(), p.getAchievements());
        ProposalSnapshotContent.Conditions conditions = new ProposalSnapshotContent.Conditions(minRate, maxRate,
                p.getFixedFeeAmount(),
                new ProposalSnapshotContent.Period(p.getPeriodType().name(), p.getPeriodStartDate(), p.getPeriodEndDate(),
                        periodDays(p), p.isPeriodNegotiable()),
                new ProposalSnapshotContent.Sample(p.getSampleType().name(), p.getSampleComposition()));
        ProposalSnapshotContent.Schedule schedule = new ProposalSnapshotContent.Schedule(
                or(p.getSchedSampleOffsetDays(), DEFAULT_SAMPLE_OFFSET_DAYS),
                or(p.getSchedDraftDaysBefore(), DEFAULT_DRAFT_DAYS_BEFORE),
                or(p.getSchedContractDaysBefore(), DEFAULT_CONTRACT_DAYS_BEFORE),
                p.getSchedSampleOffsetDays() != null, p.getSchedDraftDaysBefore() != null, p.getSchedContractDaysBefore() != null);
        ProposalSnapshotContent.Content content = new ProposalSnapshotContent.Content(p.getContentFeedCount(),
                p.getContentReelsCount(), p.getContentStoryCount(), p.getPostTiming().name(), p.getTeaserStory().name(),
                p.getPostRetentionDays(), p.getHighlights(), p.getMustInclude(), p.isPreReview(), p.getRevisionCount(),
                p.getAvoidExpressions(), p.getPriceDisclosure().name(), p.isSecondaryUse(), p.getSecondaryUseMonths());
        ProposalSnapshotContent.Shipping shipping = new ProposalSnapshotContent.Shipping(market.getDefaultDeliveryFee(),
                market.getFreeShippingThreshold(), market.getJejuSurcharge(), market.getRemoteAreaSurcharge(),
                market.getShippingLeadDays(), p.getPreparedQuantity());
        return new ProposalSnapshotContent(ProposalSnapshotContent.CURRENT_SCHEMA, p.getId(), p.getTitle(), p.getReplyDays(),
                contact, brand, items, p.isPriceNegotiable(), p.getConsumerBenefit(), conditions, schedule, content, shipping,
                p.getNote());
    }

    private static ProposalSnapshotContent.Item itemOf(ProposalItem item, Product product, BigDecimal rate) {
        int regular = product.getRegularPrice() == null ? 0 : product.getRegularPrice();
        int groupBuy = item.getGroupBuyPrice();
        List<ProposalSnapshotContent.Option> options = new ArrayList<>();
        boolean differ = false;
        List<ProductVariant> variants = new ArrayList<>(product.getVariants());
        variants.sort(Comparator.comparing(ProductVariant::getVariantId, Comparator.nullsLast(Comparator.naturalOrder())));
        for (ProductVariant v : variants) {
            int optionRegular = v.getRegularPrice() == null ? regular : v.getRegularPrice();
            int optionPrice = optionRegular - regular;
            differ |= optionPrice != 0;
            int optionGroupBuy = groupBuy + optionPrice;
            options.add(new ProposalSnapshotContent.Option(v.getVariantId(), v.getName(), optionPrice, optionRegular,
                    optionGroupBuy, RewardCalculator.calcUnitReward(optionGroupBuy, rate), Boolean.TRUE.equals(v.getIsRepresentative())));
        }
        return new ProposalSnapshotContent.Item(product.getProductId(), product.getName(), product.getThumbnailUrl(), regular,
                groupBuy, discountRate(regular, groupBuy), rate, RewardCalculator.calcUnitReward(groupBuy, rate),
                item.getFeatures().isEmpty() ? null : item.getFeatures(), options, differ);
    }

    /** 할인율 = ⌊(정가 − 공구가) ÷ 정가 × 100⌋(계약과 같은 내림). */
    public static int discountRate(int regular, int groupBuy) {
        if (regular <= 0) {
            return 0;
        }
        return BigDecimal.valueOf(regular - groupBuy).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(regular), 0, RoundingMode.DOWN).intValue();
    }

    private static Integer periodDays(Proposal p) {
        if (p.getPeriodStartDate() != null && p.getPeriodEndDate() != null) {
            return (int) java.time.temporal.ChronoUnit.DAYS.between(p.getPeriodStartDate(), p.getPeriodEndDate()) + 1;
        }
        return p.getPeriodDays();
    }

    private static int or(Integer v, int fallback) {
        return v == null ? fallback : v;
    }

    static String toJson(ProposalSnapshotContent content) {
        try {
            return MAPPER.writeValueAsString(content);
        } catch (Exception e) {
            throw new IllegalStateException("제안서 사본 직렬화 실패", e);
        }
    }

    static String sha256(String json) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
