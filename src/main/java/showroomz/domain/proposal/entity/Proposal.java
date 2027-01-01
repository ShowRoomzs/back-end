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
import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.proposal.type.ProposalSampleType;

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

    /** 7 · 14 · 30 — 「링크를 닫을 때까지」면 비운다. */
    @Column(name = "reply_days")
    private Integer replyDays;

    /** 회신 기한 「링크를 닫을 때까지」(69 계획 3-7). */
    @Column(name = "reply_until_closed", nullable = false)
    private boolean replyUntilClosed;

    @Column(name = "contact_name", nullable = false, length = 30)
    private String contactName;

    @Column(name = "contact_email", nullable = false, length = 100)
    private String contactEmail;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Column(name = "contact_phone_visible", nullable = false)
    private boolean contactPhoneVisible;

    /** 이 제안서에만 쓰는 브랜드 소개 — 프로필과 따로다(AK-79). 저장 검사는 300자, 옮겨 온 옛 값은 더 길 수 있다. */
    @Column(name = "brand_intro", length = 1000)
    private String brandIntro;

    @Column(name = "achievements", length = 60)
    private String achievements;

    @Column(name = "price_negotiable", nullable = false)
    private boolean priceNegotiable;

    @Column(name = "consumer_benefit", length = 60)
    private String consumerBenefit;

    @Column(name = "fixed_fee_amount")
    private Integer fixedFeeAmount;

    /** 희망 공구 기간 — 글 하나. 날짜로 판정하지 않는다. */
    @Column(name = "period_text", length = 30)
    private String periodText;

    @Column(name = "period_negotiable", nullable = false)
    private boolean periodNegotiable;

    @Enumerated(EnumType.STRING)
    @Column(name = "sale_method", nullable = false, length = 20)
    private ProposalSaleMethod saleMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "sample_type", nullable = false, length = 20)
    private ProposalSampleType sampleType;

    @Column(name = "sample_composition", length = 40)
    private String sampleComposition;

    /** 샘플 비용(원 · 배송비 포함) — 0 = 무료 · 샘플을 주지 않으면 비움. */
    @Column(name = "sample_fee")
    private Integer sampleFee;

    @Column(name = "prepared_quantity")
    private Integer preparedQuantity;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "public_link_closed_at")
    private LocalDateTime publicLinkClosedAt;

    /** 보관 기간이 끝나 지운 연락처 수 — 수락 수를 그대로 두려고 센다(69 계획 3-9). */
    @Column(name = "purged_contact_count", nullable = false)
    private int purgedContactCount;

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

    /** 검증을 마친 폼을 그대로 옮긴다 — 비운 칸 정리(빈 문자열 → null)는 검증기가 한 뒤다. */
    public void apply(ProposalForm f) {
        this.title = f.title();
        this.replyUntilClosed = f.isReplyUntilClosed();
        this.replyDays = this.replyUntilClosed ? null : f.replyDays();
        this.contactName = f.contactName();
        this.contactEmail = f.contactEmail();
        this.contactPhone = f.contactPhone();
        this.contactPhoneVisible = ProposalForm.isTrue(f.contactPhoneVisible());
        this.brandIntro = f.brandIntro();
        this.achievements = f.achievements();
        this.priceNegotiable = ProposalForm.isTrue(f.priceNegotiable());
        this.consumerBenefit = f.consumerBenefit();
        this.fixedFeeAmount = f.fixedFeeAmount();
        this.periodText = f.periodText();
        this.periodNegotiable = ProposalForm.isTrue(f.periodNegotiable());
        this.saleMethod = f.saleMethod();
        this.sampleType = f.sampleType();
        boolean sample = f.sampleType() != ProposalSampleType.NONE;
        this.sampleComposition = sample ? f.sampleComposition() : null;
        this.sampleFee = sample ? SampleFeeType.feeToStore(f.sampleFeeType(), f.sampleFee()) : null;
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
            item.update(i, f.groupBuyPrice(), f.introduction(), f.options());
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

    /** 상품 · 옵션 줄만 고치면 이 행은 그대로라 버전이 오르지 않는다 — 옛 화면의 저장이 새 내용을 덮지 않게 올린다. */
    public void markContentModified(LocalDateTime now) {
        markModified(now);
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
}
