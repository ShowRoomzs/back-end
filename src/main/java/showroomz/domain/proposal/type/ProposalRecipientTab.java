package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.EnumSet;
import java.util.Set;

/** 보낸 사람 목록 탭(P4a · 61 설계서 7-7). */
@Getter
@AllArgsConstructor
public enum ProposalRecipientTab {
    ALL(EnumSet.allOf(ProposalSendStatus.class)),
    WAITING(ProposalSendStatus.WAITING),
    ACCEPTED(EnumSet.of(ProposalSendStatus.ACCEPTED)),
    REJECTED(EnumSet.of(ProposalSendStatus.REJECTED)),
    ENDED(ProposalSendStatus.ENDED);

    private final Set<ProposalSendStatus> statuses;
}
