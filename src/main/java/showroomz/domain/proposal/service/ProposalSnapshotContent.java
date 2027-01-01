package showroomz.domain.proposal.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import showroomz.domain.proposal.type.ProposalSaleMethod;

import java.math.BigDecimal;
import java.util.List;

/**
 * 보낸 때 사본의 내용(61 설계서 3-6) — 원본 바깥의 값(브랜드 · 상품 · 배송 · 담당자)도 그때 값으로 굳힌다. 문서 · 링크 · 요청함 · 계약 가져오기가
 * 이 모양을 읽는다. 칸을 더하면 {@link #CURRENT_SCHEMA} 를 올리고, 옛 모양은 {@link ProposalSnapshotFactory#read(String)} 가 읽을 때 지금 모양으로 옮긴다(저장된 JSON 은 고치지 않는다).
 * 회신 줄(보낸 건마다 다름)은 넣지 않는다 — 렌더가 건의 기한을 끼운다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "제안서 사본(보낸 때 내용)")
public record ProposalSnapshotContent(
        Integer schemaVersion,
        Long proposalId,
        @Schema(hidden = true) String title,
        @Schema(description = "제안서 이름 — 담은 상품으로 만든다", example = "수분 크림 60ml 외 2종 공구 제안") String name,
        @Schema(description = "판매 방식") ProposalSaleMethod saleMethod,
        @Schema(description = "회신 기한(일) — 「링크를 닫을 때까지」면 없음") Integer replyDays,
        @Schema(description = "회신 기한이 「링크를 닫을 때까지」인가") Boolean replyUntilClosed,
        Contact contact,
        Brand brand,
        List<Item> items,
        Boolean priceNegotiable,
        String consumerBenefit,
        Conditions conditions,
        Shipping shipping,
        String note) {

    /** 1 = 진행 일정 · 콘텐츠 가이드 · 특장점이 있던 모양 / 2 = 1230(상품마다 리워드율) / 3 = 1231(옵션마다 1개당 리워드). */
    public static final int CURRENT_SCHEMA = 3;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Contact(String name, String email, @Schema(description = "보여 주기를 켠 때만") String phone) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Brand(Long marketId, String name, String logoUrl, String siteUrl,
                        @Schema(description = "소개 — 옛 제안은 300자를 넘을 수 있다") String intro, String achievements) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(Long productId, String name, String thumbnailUrl, Integer regularPrice, Integer groupBuyPrice,
                       Integer discountRate,
                       @Schema(hidden = true, description = "[옛 사본만] 리워드율 — 계약 가져오기만 읽는다. 응답에는 싣지 않는다") BigDecimal rewardRate,
                       @Schema(description = "1개당 리워드 — 옵션 중 가장 낮은 금액", example = "3360") Long unitRewardMin,
                       @Schema(description = "1개당 리워드 — 옵션 중 가장 높은 금액", example = "11010") Long unitRewardMax,
                       @Schema(description = "상품 소개 — 줄바꿈이 있을 수 있다") String introduction,
                       List<Option> options, Boolean optionPricesDiffer) {

        private Item withoutRewardRate() {
            return rewardRate == null ? this : new Item(productId, name, thumbnailUrl, regularPrice, groupBuyPrice, discountRate, null,
                    unitRewardMin, unitRewardMax, introduction, options, optionPricesDiffer);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Option(Long variantId, String name, Integer optionPrice, Integer regularPrice, Integer groupBuyPrice,
                         @Schema(description = "1개당 리워드(원)", example = "3360") Long unitReward, Boolean representative) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Conditions(@Schema(description = "1개당 리워드 — 모든 상품 · 옵션 중 가장 낮은 금액", example = "1630") Long unitRewardMin,
                             @Schema(description = "1개당 리워드 — 모든 상품 · 옵션 중 가장 높은 금액", example = "11010") Long unitRewardMax,
                             @Schema(description = "원고료(고정 지급)") Integer fixedFeeAmount, Period period, Sample sample) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Period(@Schema(description = "희망 공구 기간", example = "1월 12일 ~ 1월 18일 (7일)") String text, Boolean negotiable) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Sample(@Schema(description = "ADVANCE · AFTER_CONFIRM · NONE") String type, String composition,
                         @Schema(description = "샘플 비용(원 · 배송비 포함) — 0 = 무료 · 샘플이 없으면 없음", example = "30000") Integer fee) {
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

    /** 공구 전용 링크로 파는 제안인가 — 쇼룸에서 계약하지 않는다. */
    public boolean soldByExternalLink() {
        return saleMethod == ProposalSaleMethod.EXTERNAL_LINK;
    }

    /** 응답에 싣는 모양 — 브랜드가 적은 제목(내부 메모 · AK-77)과 옛 사본의 리워드율(AK-116)을 뺀다. 사본을 그대로 응답에 싣지 않는다. */
    public ProposalSnapshotContent withoutTitle() {
        return new ProposalSnapshotContent(schemaVersion, proposalId, null, name, saleMethod, replyDays, replyUntilClosed, contact,
                brand, items == null ? null : items.stream().map(Item::withoutRewardRate).toList(), priceNegotiable, consumerBenefit, conditions, shipping, note);
    }

    /** 스튜디오 판 — 담당자 칸도 뺀다(스튜디오는 버튼으로 답한다). */
    public ProposalSnapshotContent withoutContact() {
        return new ProposalSnapshotContent(schemaVersion, proposalId, title, name, saleMethod, replyDays, replyUntilClosed, null,
                brand, items, priceNegotiable, consumerBenefit, conditions, shipping, note);
    }
}
