package showroomz.domain.proposal.service;

import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalItem;

import java.util.List;

/** 원본 → 폼(상세 · 복제 폼). 브랜드 소개는 원본에 없다(프로필 값 · 0-8) — 폼의 brandIntro 는 늘 null. */
public final class ProposalForms {

    public static final String COPY_SUFFIX = " 사본";

    private ProposalForms() {
    }

    public static ProposalForm of(Proposal p) {
        List<ProposalForm.Item> items = p.getItems().stream()
                .map(i -> new ProposalForm.Item(i.getProductId(), i.getGroupBuyPrice(), i.getRewardRate(), features(i)))
                .toList();
        return new ProposalForm(p.getVersion(), p.getTitle(), p.getReplyDays(), p.getContactName(), p.getContactEmail(),
                p.getContactPhone(), p.isContactPhoneVisible(), null, null, p.getAchievements(), items, p.isPriceNegotiable(),
                p.getConsumerBenefit(), p.getFixedFeeAmount(), p.getPeriodType(), p.getPeriodStartDate(), p.getPeriodEndDate(),
                p.getPeriodDays(), p.isPeriodNegotiable(), p.getSampleType(), p.getSampleComposition(),
                p.getSchedSampleOffsetDays(), p.getSchedDraftDaysBefore(), p.getSchedContractDaysBefore(),
                p.getContentFeedCount(), p.getContentReelsCount(), p.getContentStoryCount(), p.getPostTiming(),
                p.getTeaserStory(), p.getPostRetentionDays(), p.getHighlights(), p.getMustInclude(), p.getAvoidExpressions(),
                p.isPreReview(), p.getRevisionCount(), p.getPriceDisclosure(), p.isSecondaryUse(), p.getSecondaryUseMonths(),
                p.getPreparedQuantity(), p.getNote());
    }

    /** 복제 폼(7-1) — 저장하지 않는다. 제목 「{제목} 사본」(30자에서 자름) · 공구 기간 비움 · 버전 없음. */
    public static ProposalForm duplicateOf(Proposal p) {
        ProposalForm f = of(p);
        String title = p.getTitle() + COPY_SUFFIX;
        if (title.length() > ProposalValidator.TITLE_MAX) {
            title = title.substring(0, ProposalValidator.TITLE_MAX);
        }
        return new ProposalForm(null, title, f.replyDays(), f.contactName(), f.contactEmail(), f.contactPhone(),
                f.contactPhoneVisible(), null, null, f.achievements(), f.items(), f.priceNegotiable(), f.consumerBenefit(),
                f.fixedFeeAmount(), f.periodType(), null, null, null, f.periodNegotiable(), f.sampleType(),
                f.sampleComposition(), f.schedSampleOffsetDays(), f.schedDraftDaysBefore(), f.schedContractDaysBefore(),
                f.contentFeedCount(), f.contentReelsCount(), f.contentStoryCount(), f.postTiming(), f.teaserStory(),
                f.postRetentionDays(), f.highlights(), f.mustInclude(), f.avoidExpressions(), f.preReview(), f.revisionCount(),
                f.priceDisclosure(), f.secondaryUse(), f.secondaryUseMonths(), f.preparedQuantity(), f.note());
    }

    private static List<String> features(ProposalItem i) {
        List<String> f = i.getFeatures();
        return f.isEmpty() ? null : f;
    }
}
