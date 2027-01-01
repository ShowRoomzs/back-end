package showroomz.domain.proposal.service;

import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalItem;
import showroomz.domain.proposal.type.ProposalReplyDeadlineType;
import showroomz.domain.proposal.type.ProposalSampleType;

import java.util.List;
import java.util.Map;

/** 원본 → 폼(상세 · 복제 폼). 옵션 줄은 상품의 지금 옵션 전부다 — 없어진 옵션은 빠지고, 저장 뒤 생긴 옵션은 리워드가 null 이다. */
public final class ProposalForms {

    public static final String COPY_SUFFIX = " 사본";

    private ProposalForms() {
    }

    public static ProposalForm of(Proposal p, Map<Long, Product> products) {
        return of(p, products, p.getVersion(), p.getTitle(), p.getPeriodText());
    }

    /** 복제 폼(7-1) — 저장하지 않는다. 제목 「{제목} 사본」(30자에서 자름) · 희망 공구 기간 비움 · 버전 없음. */
    public static ProposalForm duplicateOf(Proposal p, Map<Long, Product> products) {
        String title = p.getTitle() + COPY_SUFFIX;
        if (title.length() > ProposalValidator.TITLE_MAX) {
            title = title.substring(0, ProposalValidator.TITLE_MAX);
        }
        return of(p, products, null, title, null);
    }

    private static ProposalForm of(Proposal p, Map<Long, Product> products, Long version, String title, String periodText) {
        List<ProposalForm.Item> items = p.getItems().stream()
                .map(i -> new ProposalForm.Item(i.getProductId(), i.getGroupBuyPrice(),
                        optionsOf(i, products.get(i.getProductId())), i.getIntroduction()))
                .toList();
        return new ProposalForm(version, title,
                p.isReplyUntilClosed() ? ProposalReplyDeadlineType.UNTIL_LINK_CLOSED : ProposalReplyDeadlineType.DAYS,
                p.getReplyDays(), p.getContactName(), p.getContactEmail(), p.getContactPhone(), p.isContactPhoneVisible(),
                p.getBrandIntro(), p.getAchievements(), items, p.isPriceNegotiable(), p.getConsumerBenefit(),
                p.getFixedFeeAmount(), periodText, p.isPeriodNegotiable(), p.getSaleMethod(), p.getSampleType(),
                p.getSampleComposition(), p.getSampleType() == ProposalSampleType.NONE ? null : SampleFeeType.of(p.getSampleFee()),
                p.getSampleFee(), p.getPreparedQuantity(), p.getNote());
    }

    private static List<ProposalForm.Option> optionsOf(ProposalItem item, Product product) {
        return ProposalItemRules.variantsOf(product).stream()
                .map(v -> new ProposalForm.Option(v.getVariantId(), item.unitRewardOf(v.getVariantId()))).toList();
    }

    /**
     * 인플루언서에게 보이는 값이 같은가(71 계획 3-10) — 제목(내부 메모) · 회신 기한(보낸 건마다 다름) · 숨긴 전화번호만 바뀌었으면 같다고 본다.
     * 둘 다 같은 {@code products} 로 만든 폼이어야 한다.
     */
    public static boolean sameForRecipient(ProposalForm a, ProposalForm b) {
        return forRecipient(a).equals(forRecipient(b));
    }

    private static ProposalForm forRecipient(ProposalForm f) {
        return new ProposalForm(null, null, null, null, f.contactName(), f.contactEmail(),
                ProposalForm.isTrue(f.contactPhoneVisible()) ? f.contactPhone() : null, f.contactPhoneVisible(), f.brandIntro(),
                f.achievements(), f.items(), f.priceNegotiable(), f.consumerBenefit(), f.fixedFeeAmount(), f.periodText(),
                f.periodNegotiable(), f.saleMethod(), f.sampleType(), f.sampleComposition(), f.sampleFeeType(), f.sampleFee(),
                f.preparedQuantity(), f.note());
    }
}
