package showroomz.domain.proposal.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.proposal.type.ProposalSampleType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * 사본 조립(61 설계서 3-6) — 원본 + 그때의 브랜드 · 상품 · 배송 값을 굳히고, 키 순서를 고정해 직렬화한 SHA-256 이 같으면 기존 사본을 다시 쓴다
 * (같은 내용을 열 명에게 보내도 사본은 1행). 사본은 저장 때 만들지 않는다 — 보내거나 내려받을 때.
 */
@Component
@RequiredArgsConstructor
public class ProposalSnapshotFactory {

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

    /** 옛 모양(1 · 2)은 지금 모양으로 옮겨 읽는다 — 읽는 쪽은 옛 칸을 알 필요가 없다. */
    public static ProposalSnapshotContent read(String json) {
        try {
            JsonNode node = MAPPER.readTree(json);
            int schema = node.path("schemaVersion").asInt(1);
            if (schema < 2) {
                upgradeFromV1((ObjectNode) node);
            }
            if (schema < 3) {
                upgradeFromV2((ObjectNode) node);
            }
            return MAPPER.treeToValue(node, ProposalSnapshotContent.class);
        } catch (Exception e) {
            throw new IllegalStateException("제안서 사본을 읽을 수 없습니다", e);
        }
    }

    /**
     * 1 → 2(69 계획 3-2) — 기간은 글로, 특장점은 줄바꿈으로 이은 상품 소개로, 샘플은 무료로, 판매 방식은 쇼룸으로. 이름은 사본의 상품으로 만든다.
     * 진행 일정 · 콘텐츠 가이드는 모르는 칸이라 읽히지 않는다. 원본을 옮기는 마이그레이션 SQL 과 같은 글을 만든다.
     */
    private static void upgradeFromV1(ObjectNode root) {
        List<String> names = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            names.add(item.path("name").asText(null));
            List<String> features = new ArrayList<>();
            item.path("features").forEach(f -> {
                if (!f.asText("").isBlank()) {
                    features.add(f.asText());
                }
            });
            if (!features.isEmpty()) {
                ((ObjectNode) item).put("introduction", String.join("\n", features));
            }
        }
        root.put("name", ProposalNames.proposalName(names));
        root.put("saleMethod", ProposalSaleMethod.SHOWROOM.name());
        root.put("replyUntilClosed", false);
        if (root.path("conditions").path("period") instanceof ObjectNode period) {
            period.put("text", periodTextOf(period));
        }
        if (root.path("conditions").path("sample") instanceof ObjectNode sample
                && !ProposalSampleType.NONE.name().equals(sample.path("type").asText())) {
            sample.put("fee", 0);
        }
    }

    /**
     * 2 → 3(71 계획 3-2) — 옛 사본에도 옵션마다 1개당 금액이 있어 그 값을 쓴다(1원 단위일 수 있다). 리워드율은 계약 가져오기가 읽도록 남긴다.
     */
    private static void upgradeFromV2(ObjectNode root) {
        List<Long> all = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            List<Long> rewards = new ArrayList<>();
            item.path("options").forEach(o -> {
                if (o.hasNonNull("unitReward")) {
                    rewards.add(o.get("unitReward").asLong());
                }
            });
            if (rewards.isEmpty() && item.hasNonNull("unitReward")) {
                rewards.add(item.get("unitReward").asLong());
            }
            if (!rewards.isEmpty()) {
                ((ObjectNode) item).put("unitRewardMin", Collections.min(rewards)).put("unitRewardMax", Collections.max(rewards));
                all.addAll(rewards);
            }
        }
        if (!all.isEmpty() && root.path("conditions") instanceof ObjectNode conditions) {
            conditions.put("unitRewardMin", Collections.min(all)).put("unitRewardMax", Collections.max(all));
        }
        root.put("schemaVersion", ProposalSnapshotContent.CURRENT_SCHEMA);
    }

    /** 「1월 12일 ~ 1월 18일 (7일)」 · 「7일」. */
    private static String periodTextOf(ObjectNode period) {
        if ("DATES".equals(period.path("type").asText()) && period.hasNonNull("start") && period.hasNonNull("end")) {
            LocalDate start = LocalDate.parse(period.get("start").asText());
            LocalDate end = LocalDate.parse(period.get("end").asText());
            return monthDay(start) + " ~ " + monthDay(end) + " (" + (ChronoUnit.DAYS.between(start, end) + 1) + "일)";
        }
        return period.hasNonNull("days") ? period.get("days").asInt() + "일" : null;
    }

    private static String monthDay(LocalDate d) {
        return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일";
    }

    public static ProposalSnapshotContent assemble(Proposal p, Market market, Map<Long, Product> products) {
        List<ProposalSnapshotContent.Item> items = new ArrayList<>();
        for (ProposalItem item : p.getItems()) {
            Product product = products.get(item.getProductId());
            if (product != null) {
                items.add(itemOf(item, product));
            }
        }
        ProposalSnapshotContent.Contact contact = new ProposalSnapshotContent.Contact(p.getContactName(), p.getContactEmail(),
                p.isContactPhoneVisible() ? p.getContactPhone() : null);
        ProposalSnapshotContent.Brand brand = new ProposalSnapshotContent.Brand(market.getId(), market.getMarketName(),
                market.getMarketImageUrl(), market.getBrandSiteUrl(), p.getBrandIntro(), p.getAchievements());
        ProposalSnapshotContent.Conditions conditions = new ProposalSnapshotContent.Conditions(
                min(items.stream().map(ProposalSnapshotContent.Item::unitRewardMin)),
                max(items.stream().map(ProposalSnapshotContent.Item::unitRewardMax)),
                p.getFixedFeeAmount(), new ProposalSnapshotContent.Period(p.getPeriodText(), p.isPeriodNegotiable()),
                new ProposalSnapshotContent.Sample(p.getSampleType().name(), p.getSampleComposition(), p.getSampleFee()));
        ProposalSnapshotContent.Shipping shipping = new ProposalSnapshotContent.Shipping(market.getDefaultDeliveryFee(),
                market.getFreeShippingThreshold(), market.getJejuSurcharge(), market.getRemoteAreaSurcharge(),
                market.getShippingLeadDays(), p.getPreparedQuantity());
        return new ProposalSnapshotContent(ProposalSnapshotContent.CURRENT_SCHEMA, p.getId(), p.getTitle(),
                ProposalNames.proposalName(items.stream().map(ProposalSnapshotContent.Item::name).toList()), p.getSaleMethod(),
                p.getReplyDays(), p.isReplyUntilClosed(), contact, brand, items, p.isPriceNegotiable(), p.getConsumerBenefit(),
                conditions, shipping, p.getNote());
    }

    private static ProposalSnapshotContent.Item itemOf(ProposalItem item, Product product) {
        int regular = product.getRegularPrice() == null ? 0 : product.getRegularPrice();
        int groupBuy = item.getGroupBuyPrice();
        List<ProposalSnapshotContent.Option> options = new ArrayList<>();
        boolean differ = false;
        for (ProductVariant v : ProposalItemRules.variantsOf(product)) {
            int optionRegular = ProposalItemRules.optionRegularPrice(product, v);
            int optionPrice = optionRegular - regular;
            differ |= optionPrice != 0;
            Integer unitReward = item.unitRewardOf(v.getVariantId());
            options.add(new ProposalSnapshotContent.Option(v.getVariantId(), v.getName(), optionPrice, optionRegular,
                    ProposalItemRules.optionSalePrice(product, v, groupBuy), unitReward == null ? null : unitReward.longValue(), Boolean.TRUE.equals(v.getIsRepresentative())));
        }
        return new ProposalSnapshotContent.Item(product.getProductId(), product.getName(), product.getThumbnailUrl(), regular,
                groupBuy, discountRate(regular, groupBuy), null,
                min(options.stream().map(ProposalSnapshotContent.Option::unitReward)),
                max(options.stream().map(ProposalSnapshotContent.Option::unitReward)),
                item.getIntroduction(), options, differ);
    }

    private static Long min(Stream<Long> rewards) {
        return rewards.filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
    }

    private static Long max(Stream<Long> rewards) {
        return rewards.filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
    }

    /** 할인율 = ⌊(정가 − 공구가) ÷ 정가 × 100⌋(계약과 같은 내림). */
    public static int discountRate(int regular, int groupBuy) {
        if (regular <= 0) {
            return 0;
        }
        return BigDecimal.valueOf(regular - groupBuy).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(regular), 0, RoundingMode.DOWN).intValue();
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
