package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 제안서마다 하나인 공용 링크(69 계획 3-5) — 만들기 · 다시 복사 · 열어 두기. 모두 <b>제안서 행을 잠근 뒤</b> 부른다(닫기와 겹치지 않게).
 * 닫은 제안서는 [새 링크 만들기]로만 다시 연다.
 */
@Component
@RequiredArgsConstructor
class ProposalPublicLinks {

    private static final int CODE_ATTEMPTS = 5;

    private final ProposalInviteLinkRepository linkRepository;

    Optional<ProposalInviteLink> findOpen(Long proposalId) {
        return linkRepository.findOpenPublicForUpdate(proposalId).stream().findFirst();
    }

    /** [링크 복사] — 열린 링크가 있으면 코드는 그대로 두고 내용과 회신 기한만 지금 것으로 바꾼다. */
    ProposalInviteLink copy(Proposal lockedProposal, Long snapshotId, LocalDateTime now) {
        requireNotClosed(lockedProposal);
        LocalDateTime deadline = ProposalSendabilityPolicy.replyDeadline(lockedProposal, now);
        ProposalInviteLink link = findOpen(lockedProposal.getId()).orElse(null);
        if (link == null) {
            return linkRepository.save(ProposalInviteLink.publicLink(newCode(), lockedProposal, snapshotId, deadline));
        }
        link.copyAgain(snapshotId, deadline);
        return link;
    }

    /** [새 링크 만들기] — 회신 기한은 처음 복사할 때 정한다(71 계획 3-11). 열린 링크가 있으면 그 링크를 그대로 준다. */
    ProposalInviteLink renew(Proposal lockedProposal, Long snapshotId) {
        lockedProposal.reopenPublicLinks();
        return findOpen(lockedProposal.getId()).orElseGet(
                () -> linkRepository.save(ProposalInviteLink.publicLink(newCode(), lockedProposal, snapshotId, null)));
    }

    /** 「링크를 닫을 때까지」로 보냄 — 열린 링크가 없으면 만든다. 있던 링크의 내용은 이미 지금 내용이다(고칠 때 함께 바뀐다). */
    void keepOpen(Proposal lockedProposal, Long snapshotId) {
        requireNotClosed(lockedProposal);
        findOpen(lockedProposal.getId()).ifPresentOrElse(ProposalInviteLink::keepOpenUntilClosed,
                () -> linkRepository.save(ProposalInviteLink.publicLink(newCode(), lockedProposal, snapshotId, null)));
    }

    private static void requireNotClosed(Proposal proposal) {
        if (proposal.getPublicLinkClosedAt() != null) {
            throw new BusinessException(ErrorCode.PROPOSAL_PUBLIC_LINK_CLOSED);
        }
    }

    private String newCode() {
        for (int i = 0; i < CODE_ATTEMPTS; i++) {
            String code = InviteCodeGenerator.next();
            if (!linkRepository.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("초대 코드를 만들 수 없습니다");
    }
}
