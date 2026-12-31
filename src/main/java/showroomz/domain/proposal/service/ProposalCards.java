package showroomz.domain.proposal.service;

import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.proposal.entity.ProposalSend;

/** 사본 → 카드 요약(61 설계서 5-6). */
public final class ProposalCards {

    private ProposalCards() {
    }

    public static MessageCardPayload.ProposalSendCard card(ProposalSend send, ProposalSnapshotContent c, String responderName) {
        return new MessageCardPayload.ProposalSendCard(send.getId(), send.getProposalId(), c.name(), c.productCount(),
                periodText(c), c.saleMethod(), send.getReplyDeadlineAt(), responderName,
                c.brand() == null ? null : c.brand().name());
    }

    /** 희망 공구 기간 글 — 칸이 비면 null. */
    public static String periodText(ProposalSnapshotContent c) {
        return c.conditions() == null || c.conditions().period() == null ? null : c.conditions().period().text();
    }
}
