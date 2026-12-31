package showroomz.api.common.proposal.service;

import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalSaleMethod;

/** 다른 패키지 테스트가 같은 사본 견본을 쓰게. */
public final class ProposalPdfTemplateTestAccess {

    private ProposalPdfTemplateTestAccess() {
    }

    public static ProposalSnapshotContent content(String note, boolean optionPricesDiffer) {
        return ProposalPdfTemplateTest.content(note, optionPricesDiffer);
    }

    public static ProposalSnapshotContent content(ProposalSaleMethod saleMethod, ProposalSnapshotContent.Sample sample) {
        return ProposalPdfTemplateTest.content(null, false, saleMethod, sample);
    }

    public static ProposalPdfTemplate template() {
        return ProposalPdfTemplateTest.template();
    }
}
