package showroomz.domain.proposal.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 보낸 때 사본의 내용(61 설계서 3-6) — 원본 바깥의 값(브랜드 · 상품 · 배송 · 담당자)도 그때 값으로 굳힌다. 문서 · 링크 · 요청함 · 계약 가져오기가
 * 이 모양을 읽는다. 칸을 더하면 {@link #CURRENT_SCHEMA} 를 올리고, 읽는 쪽은 모르는 칸은 무시 · 없는 칸은 null 로 읽는다.
 * 회신 줄(보낸 건마다 다름)은 넣지 않는다 — 렌더가 건의 기한을 끼운다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "제안서 사본(보낸 때 내용)")
public record ProposalSnapshotContent(
        Integer schemaVersion,
        Long proposalId,
        String title,
        Integer replyDays,
        Contact contact,
        Brand brand,
        List<Item> items,
        Boolean priceNegotiable,
        String consumerBenefit,
        Conditions conditions,
        Schedule schedule,
        Content content,
        Shipping shipping,
        String note) {

    public static final int CURRENT_SCHEMA = 1;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Contact(String name, String email, @Schema(description = "보여 주기를 켠 때만") String phone) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Brand(Long marketId, String name, String logoUrl, String siteUrl,
                        @Schema(description = "소개 전부(1,000자) — PDF 는 앞 300자") String intro, String achievements) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(Long productId, String name, String thumbnailUrl, Integer regularPrice, Integer groupBuyPrice,
                       Integer discountRate, BigDecimal rewardRate, Long unitReward, List<String> features,
                       List<Option> options, Boolean optionPricesDiffer) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Option(Long variantId, String name, Integer optionPrice, Integer regularPrice, Integer groupBuyPrice,
                         Long unitReward, Boolean representative) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Conditions(BigDecimal rewardRateMin, BigDecimal rewardRateMax, Integer fixedFeeAmount, Period period,
                             Sample sample) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Period(String type, LocalDate start, LocalDate end, Integer days, Boolean negotiable) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Sample(String type, String composition) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Schedule(Integer sampleOffsetDays, Integer draftDaysBefore, Integer contractDaysBefore,
                           Boolean sampleOffsetCustom, Boolean draftCustom, Boolean contractCustom) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Content(Integer feed, Integer reels, Integer story, String postTiming, String teaserStory,
                          Integer postRetentionDays, String highlights, String mustInclude, Boolean preReview,
                          Integer revisionCount, String avoidExpressions, String priceDisclosure, Boolean secondaryUse,
                          Integer secondaryUseMonths) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Shipping(Integer deliveryFee, Integer freeShippingThreshold, Integer jejuSurcharge,
                           Integer remoteAreaSurcharge, Integer shippingLeadDays, Integer preparedQuantity) {
    }

    /** 상품 수. */
    public int productCount() {
        return items == null ? 0 : items.size();
    }
}
