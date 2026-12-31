package showroomz.domain.proposal.service;

import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.type.ProposalReplyDeadlineType;
import showroomz.domain.proposal.type.ProposalSampleType;

import java.util.List;

/** 원본 → 폼(상세 · 복제 폼). */
public final class ProposalForms {

    public static final String COPY_SUFFIX = " 사본";

    private ProposalForms() {
    }

    public static ProposalForm of(Proposal p) {
        return of(p, p.getVersion(), p.getTitle(), p.getPeriodText());
    }

    /** 복제 폼(7-1) — 저장하지 않는다. 제목 「{제목} 사본」(30자에서 자름) · 희망 공구 기간 비움 · 버전 없음. */
    public static ProposalForm duplicateOf(Proposal p) {
        String title = p.getTitle() + COPY_SUFFIX;
        if (title.length() > ProposalValidator.TITLE_MAX) {
            title = title.substring(0, ProposalValidator.TITLE_MAX);
        }
        return of(p, null, title, null);
    }

    private static ProposalForm of(Proposal p, Long version, String title, String periodText) {
        List<ProposalForm.Item> items = p.getItems().stream()
                .map(i -> new ProposalForm.Item(i.getProductId(), i.getGroupBuyPrice(), i.getRewardRate(), i.getIntroduction()))
                .toList();
        return new ProposalForm(version, title,
                p.isReplyUntilClosed() ? ProposalReplyDeadlineType.UNTIL_LINK_CLOSED : ProposalReplyDeadlineType.DAYS,
                p.getReplyDays(), p.getContactName(), p.getContactEmail(), p.getContactPhone(), p.isContactPhoneVisible(),
                p.getBrandIntro(), p.getAchievements(), items, p.isPriceNegotiable(), p.getConsumerBenefit(),
                p.getFixedFeeAmount(), periodText, p.isPeriodNegotiable(), p.getSaleMethod(), p.getSampleType(),
                p.getSampleComposition(), p.getSampleType() == ProposalSampleType.NONE ? null : SampleFeeType.of(p.getSampleFee()),
                p.getSampleFee(), p.getPreparedQuantity(), p.getNote());
    }
}
