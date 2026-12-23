package showroomz.api.common.proposal.service;

import showroomz.domain.proposal.service.ProposalSnapshotContent;

/** 다른 패키지 테스트가 같은 사본 견본을 쓰게. */
public final class ProposalPdfTemplateTestAccess {

    private ProposalPdfTemplateTestAccess() {
    }

    public static ProposalSnapshotContent content(String note, boolean optionPricesDiffer) {
        return ProposalPdfTemplateTest.content(note, optionPricesDiffer);
    }

    public static ProposalPdfTemplate template() {
        return ProposalPdfTemplateTest.template();
    }
}
