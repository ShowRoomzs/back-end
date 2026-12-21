package showroomz.domain.proposal.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.type.ProposalPeriodType;
import showroomz.domain.proposal.type.ProposalPostTiming;
import showroomz.domain.proposal.type.ProposalPriceDisclosure;
import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.domain.proposal.type.ProposalTeaserStory;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 제안서 원본(61 설계서 0-2 · 2-1) — 브랜드가 고칠 수 있다. 받는 사람에게는 늘 보낸 때 사본({@link ProposalSnapshot})이 보인다.
 * 지우면 {@code deletedAt} 만 적는다(보낸 건 · 사본이 가리킨다).
 */
@Entity
@Table(name = "proposal")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Proposal extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "proposal_id")
    private Long id;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "title", nullable = false, length = 30)
    private String title;

    @Column(name = "reply_days", nullable = false)
    private Integer replyDays;

    @Column(name = "contact_name", nullable = false, length = 30)
    private String contactName;

    @Column(name = "contact_email", nullable = false, length = 100)
    private String contactEmail;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Column(name = "contact_phone_visible", nullable = false)
    private boolean contactPhoneVisible;

    @Column(name = "achievements", length = 60)
    private String achievements;

    @Column(name = "price_negotiable", nullable = false)
    private boolean priceNegotiable;

    @Column(name = "consumer_benefit", length = 60)
    private String consumerBenefit;

    @Column(name = "fixed_fee_amount")
    private Integer fixedFeeAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "period_type", nullable = false, length = 10)
    private ProposalPeriodType periodType;

    @Column(name = "period_start_date")
    private LocalDate periodStartDate;

    @Column(name = "period_end_date")
    private LocalDate periodEndDate;

    @Column(name = "period_days")
    private Integer periodDays;

    @Column(name = "period_negotiable", nullable = false)
    private boolean periodNegotiable;

    @Enumerated(EnumType.STRING)
    @Column(name = "sample_type", nullable = false, length = 20)
    private ProposalSampleType sampleType;

    @Column(name = "sample_composition", length = 40)
    private String sampleComposition;

    @Column(name = "sched_sample_offset_days")
    private Integer schedSampleOffsetDays;

    @Column(name = "sched_draft_days_before")
    private Integer schedDraftDaysBefore;

    @Column(name = "sched_contract_days_before")
    private Integer schedContractDaysBefore;

    @Column(name = "content_feed_count", nullable = false)
    private Integer contentFeedCount;

    @Column(name = "content_reels_count", nullable = false)
    private Integer contentReelsCount;

    @Column(name = "content_story_count", nullable = false)
    private Integer contentStoryCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "post_timing", nullable = false, length = 20)
    private ProposalPostTiming postTiming;

    @Enumerated(EnumType.STRING)
    @Column(name = "teaser_story", nullable = false, length = 20)
    private ProposalTeaserStory teaserStory;

    @Column(name = "post_retention_days")
    private Integer postRetentionDays;

    @Column(name = "highlights", length = 100)
    private String highlights;

    @Column(name = "must_include", length = 100)
    private String mustInclude;

    @Column(name = "avoid_expressions", length = 100)
    private String avoidExpressions;

    @Column(name = "pre_review", nullable = false)
    private boolean preReview;

    @Column(name = "revision_count")
    private Integer revisionCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_disclosure", nullable = false, length = 20)
    private ProposalPriceDisclosure priceDisclosure;

    @Column(name = "secondary_use", nullable = false)
    private boolean secondaryUse;

    @Column(name = "secondary_use_months")
    private Integer secondaryUseMonths;

    @Column(name = "prepared_quantity")
    private Integer preparedQuantity;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "public_link_closed_at")
    private LocalDateTime publicLinkClosedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @OneToMany(mappedBy = "proposal", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<ProposalItem> items = new ArrayList<>();

    public static Proposal create(Long marketId, ProposalForm form) {
        Proposal proposal = new Proposal();
        proposal.marketId = marketId;
        proposal.apply(form);
        return proposal;
    }

    /** 검증을 마친 폼을 그대로 옮긴다 — 비운 칸 정리(빈 문자열 → null · 사전 검수 없음 → 수정 횟수 null)는 검증기가 한 뒤다. */
    public void apply(ProposalForm f) {
        this.title = f.title();
        this.replyDays = f.replyDays();
        this.contactName = f.contactName();
        this.contactEmail = f.contactEmail();
        this.contactPhone = f.contactPhone();
        this.contactPhoneVisible = ProposalForm.isTrue(f.contactPhoneVisible());
        this.achievements = f.achievements();
        this.priceNegotiable = ProposalForm.isTrue(f.priceNegotiable());
        this.consumerBenefit = f.consumerBenefit();
        this.fixedFeeAmount = f.fixedFeeAmount();
        this.periodType = f.periodType();
        this.periodStartDate = f.periodType() == ProposalPeriodType.DATES ? f.periodStartDate() : null;
        this.periodEndDate = f.periodType() == ProposalPeriodType.DATES ? f.periodEndDate() : null;
        this.periodDays = f.periodType() == ProposalPeriodType.DAYS ? f.periodDays() : null;
        this.periodNegotiable = ProposalForm.isTrue(f.periodNegotiable());
        this.sampleType = f.sampleType();
        this.sampleComposition = f.sampleType() == ProposalSampleType.NONE ? null : f.sampleComposition();
        this.schedSampleOffsetDays = f.schedSampleOffsetDays();
        this.schedDraftDaysBefore = f.schedDraftDaysBefore();
        this.schedContractDaysBefore = f.schedContractDaysBefore();
        this.contentFeedCount = nz(f.contentFeedCount());
        this.contentReelsCount = nz(f.contentReelsCount());
        this.contentStoryCount = nz(f.contentStoryCount());
        this.postTiming = f.postTiming();
        this.teaserStory = f.teaserStory();
        this.postRetentionDays = f.postRetentionDays();
        this.highlights = f.highlights();
        this.mustInclude = f.mustInclude();
        this.avoidExpressions = f.avoidExpressions();
        this.preReview = ProposalForm.isTrue(f.preReview());
        this.revisionCount = this.preReview ? f.revisionCount() : null;
        this.priceDisclosure = f.priceDisclosure();
        this.secondaryUse = ProposalForm.isTrue(f.secondaryUse());
        this.secondaryUseMonths = this.secondaryUse ? f.secondaryUseMonths() : null;
        this.preparedQuantity = f.preparedQuantity();
        this.note = f.note();
        replaceItems(f.items());
    }

    /**
     * 상품 행 교체 — 같은 상품은 행을 고쳐 쓰고, 빠진 것만 지우고, 새것만 넣는다. 통째로 지우고 다시 넣으면 flush 순서(넣기 → 지우기) 때문에
     * {@code uk_proposal_item_product} 에 걸린다.
     */
    private void replaceItems(List<ProposalForm.Item> forms) {
        Map<Long, ProposalItem> existing = new HashMap<>();
        for (ProposalItem item : items) {
            existing.put(item.getProductId(), item);
        }
        List<ProposalItem> next = new ArrayList<>();
        for (int i = 0; i < forms.size(); i++) {
            ProposalForm.Item f = forms.get(i);
            ProposalItem item = existing.remove(f.productId());
            if (item == null) {
                item = ProposalItem.of(this, f.productId());
            }
            item.update(i, f.groupBuyPrice(), f.rewardRate(), f.features());
            next.add(item);
        }
        items.removeIf(item -> existing.containsKey(item.getProductId()));
        for (ProposalItem item : next) {
            if (!items.contains(item)) {
                items.add(item);
            }
        }
        items.sort(java.util.Comparator.comparing(ProposalItem::getSortOrder));
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }

    public void closePublicLinks(LocalDateTime now) {
        this.publicLinkClosedAt = now;
    }

    /** 공용 링크를 다시 만듦(4-3) — 「닫음」 표시를 지운다. */
    public void reopenPublicLinks() {
        this.publicLinkClosedAt = null;
    }

    /** 브랜드 탈퇴(6-7) — 담당자 연락처를 비운다. 이름 · 이메일은 NOT NULL 이라 자리표시자로 둔다. */
    public void purgeContact() {
        this.contactName = "탈퇴한 브랜드";
        this.contactEmail = "withdrawn@withdrawn.showroomz.invalid";
        this.contactPhone = null;
        this.contactPhoneVisible = false;
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }
}
