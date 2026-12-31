package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.notification.repository.NotificationRepository;
import showroomz.domain.proposal.entity.ProposalContact;
import showroomz.domain.proposal.repository.ProposalContactRepository;
import showroomz.domain.proposal.repository.ProposalRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 연락처 지우기(69 계획 3-9) — 행을 지우고, 브랜드 알림에 남은 이름도 함께 지운다. 보관 기한이 끝나 지울 때만 수락 수를 남긴다
 * (제안서 삭제 · 브랜드 탈퇴는 볼 사람이 없다).
 */
@Service
@RequiredArgsConstructor
public class ProposalContactEraser {

    static final String ERASED_TITLE = "인플루언서가 제안을 수락했어요";
    static final String ERASED_BODY = "보관 기한이 지나 연락처를 지웠어요";

    private final ProposalContactRepository contactRepository;
    private final ProposalRepository proposalRepository;
    private final NotificationRepository notificationRepository;

    static String notificationKey(Long contactId) {
        return "proposal-contact:" + contactId;
    }

    /** 보관 기한이 끝난 한 건 — 그 사이 같은 번호로 다시 남겨 기한이 늘었으면 두고 false. */
    @Transactional
    public boolean purgeExpired(Long contactId, LocalDateTime now) {
        Long proposalId = contactRepository.findById(contactId).map(ProposalContact::getProposalId).orElse(null);
        if (proposalId == null || contactRepository.deleteIfDue(contactId, now) == 0) {
            return false;
        }
        proposalRepository.addPurgedContact(proposalId);
        eraseNotifications(List.of(contactId));
        return true;
    }

    @Transactional
    public void eraseOfProposal(Long proposalId) {
        erase(contactRepository.findIdsByProposalId(proposalId));
    }

    @Transactional
    public void eraseOfMarket(Long marketId) {
        erase(contactRepository.findIdsByMarketId(marketId));
    }

    private void erase(List<Long> contactIds) {
        if (!contactIds.isEmpty()) {
            contactRepository.deleteByIds(contactIds);
            eraseNotifications(contactIds);
        }
    }

    private void eraseNotifications(List<Long> contactIds) {
        notificationRepository.eraseActor(contactIds.stream().map(ProposalContactEraser::notificationKey).toList(), ERASED_TITLE,
                ERASED_BODY);
    }
}
