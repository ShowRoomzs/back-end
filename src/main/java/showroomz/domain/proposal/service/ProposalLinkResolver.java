package showroomz.domain.proposal.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/** 제안 링크의 코드 → 지금 상태(69 계획 3-10). 옛 전용 링크도 공용과 같은 식으로 판정한다. */
@Component
@RequiredArgsConstructor
public class ProposalLinkResolver {

    public enum State {
        /** 답할 수 있음. */
        OPEN,
        /** 링크를 닫았거나 회신 기한이 지남 — 어느 브랜드의 무슨 제안이었는지는 알려 준다. */
        CLOSED,
        /** 없는 코드 · 지운 제안서 · 정지되거나 탈퇴한 브랜드 — 이유를 나누지 않는다. */
        NOT_FOUND
    }

    /** NOT_FOUND 면 나머지는 모두 null. */
    public record Resolved(State state, ProposalInviteLink link, Proposal proposal, Market market) {

        static final Resolved NOT_FOUND = new Resolved(State.NOT_FOUND, null, null, null);

        public boolean isOpen() {
            return state == State.OPEN;
        }
    }

    private final ProposalInviteLinkRepository linkRepository;
    private final ProposalRepository proposalRepository;
    private final MarketRepository marketRepository;
    private final EntityManager entityManager;

    public Resolved resolve(String rawCode, LocalDateTime now) {
        String code = InviteCodeGenerator.normalize(rawCode);
        return code == null ? Resolved.NOT_FOUND
                : linkRepository.findByCode(code).map(link -> resolve(link, now)).orElse(Resolved.NOT_FOUND);
    }

    /** 제안서 → 링크를 잠그며 다시 읽어 아직 답할 수 있는지 본다 — 「닫기」와 겹치면 먼저 잠근 쪽이 이긴다. 아니면 409. */
    public Resolved lockOpen(Long linkId, LocalDateTime now) {
        ProposalInviteLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED));
        proposalRepository.findById(link.getProposalId())
                .ifPresent(p -> entityManager.refresh(p, LockModeType.PESSIMISTIC_WRITE));
        entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
        Resolved resolved = resolve(link, now);
        if (!resolved.isOpen()) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED);
        }
        return resolved;
    }

    private Resolved resolve(ProposalInviteLink link, LocalDateTime now) {
        Market market = marketRepository.findById(link.getMarketId()).orElse(null);
        Proposal proposal = proposalRepository.findById(link.getProposalId()).orElse(null);
        if (!isAvailable(market, proposal)) {
            return Resolved.NOT_FOUND;
        }
        return new Resolved(link.isOpen() && !link.isPastDeadline(now) ? State.OPEN : State.CLOSED, link, proposal, market);
    }

    static boolean isAvailable(Market market, Proposal proposal) {
        return market != null && !market.isSuspended() && !market.isWithdrawn() && proposal != null && !proposal.isDeleted();
    }
}
