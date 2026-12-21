package showroomz.domain.proposal.service;

import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.proposal.entity.ProposalSend;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 사본 → 카드 요약 · 기간 문구(61 설계서 5-6). */
public final class ProposalCards {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    private ProposalCards() {
    }

    public static MessageCardPayload.ProposalSendCard card(ProposalSend send, ProposalSnapshotContent c, String responderName) {
        return new MessageCardPayload.ProposalSendCard(send.getId(), send.getProposalId(), c.title(), c.productCount(),
                periodText(c), send.getReplyDeadlineAt(), responderName, c.brand() == null ? null : c.brand().name());
    }

    /** 「01.12 ~ 01.18」 · 「7일」 · 칸이 비면 null. */
    public static String periodText(ProposalSnapshotContent c) {
        if (c.conditions() == null || c.conditions().period() == null) {
            return null;
        }
        ProposalSnapshotContent.Period p = c.conditions().period();
        return periodText(p.type(), p.start(), p.end(), p.days());
    }

    public static String periodText(String type, LocalDate start, LocalDate end, Integer days) {
        if ("DATES".equals(type) && start != null && end != null) {
            return start.format(MD) + " ~ " + end.format(MD);
        }
        return days == null ? null : days + "일";
    }
}
