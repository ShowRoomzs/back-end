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

    /** 「1개당 1,630원 ~ 11,010원」 · 금액이 하나면 「1개당 3,840원」 — 안내문 · PDF 가 같이 쓴다. 금액이 없으면 null. */
    public static String unitRewardText(Long min, Long max) {
        if (min == null) {
            return null;
        }
        return String.format("1개당 %,d원", min) + (max == null || max.equals(min) ? "" : String.format(" ~ %,d원", max));
    }

    /** 희망 공구 기간 글 — 칸이 비면 null. */
    public static String periodText(ProposalSnapshotContent c) {
        return c.conditions() == null || c.conditions().period() == null ? null : c.conditions().period().text();
    }
}
