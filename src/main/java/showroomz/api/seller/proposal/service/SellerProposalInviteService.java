package showroomz.api.seller.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.proposal.dto.ProposalContactResponse;
import showroomz.api.seller.proposal.dto.ProposalGuideTextView;
import showroomz.api.seller.proposal.dto.ProposalInviteResponse;
import showroomz.domain.market.entity.Market;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.service.ProposalContactService;
import showroomz.domain.proposal.service.ProposalGuideTextRenderer;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalSendabilityPolicy;
import showroomz.domain.proposal.service.ProposalService;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;

import java.time.LocalDateTime;

/** 파트너센터 공용 링크(P3e · P4 · 69 계획 3-5) — 복사 · 닫기 · 새로 만들기 · 안내문 미리보기 · 링크에서 받은 연락처. */
@Service
@RequiredArgsConstructor
public class SellerProposalInviteService {

    static final String LINK_PLACEHOLDER = "(제안 링크)";

    private final SellerProposalService sellerProposalService;
    private final ProposalService proposalService;
    private final ProposalInviteService inviteService;
    private final ProposalContactService contactService;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProposalInviteResponse copyPublicLink(String sellerEmail, Long proposalId) {
        return response(inviteService.copyPublicLink(sellerProposalService.getMyMarket(sellerEmail), proposalId, LocalDateTime.now()));
    }

    /** [새 링크 만들기](AK-52) — 닫은 공용 링크 대신 새 코드의 공용 링크. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProposalInviteResponse renewPublicLink(String sellerEmail, Long proposalId) {
        return response(inviteService.renewPublicLink(sellerProposalService.getMyMarket(sellerEmail), proposalId, LocalDateTime.now()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void closePublicLinks(String sellerEmail, Long proposalId) {
        inviteService.closePublicLinks(sellerProposalService.getMyMarket(sellerEmail), proposalId, LocalDateTime.now());
    }

    /** 미리보기(P3a) — 링크는 자리 표시. 지금 원본으로 만든다(사본을 만들지 않음). */
    @Transactional(readOnly = true)
    public ProposalGuideTextView guideTextPreview(String sellerEmail, Long proposalId) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        Proposal proposal = proposalService.getMine(market, proposalId);
        return ProposalGuideTextView.of(ProposalGuideTextRenderer.render(
                ProposalSnapshotFactory.assemble(proposal, market, proposalService.productsOf(proposal)), LINK_PLACEHOLDER,
                ProposalSendabilityPolicy.replyDeadline(proposal, LocalDateTime.now())));
    }

    @Transactional(readOnly = true)
    public ProposalContactResponse contact(String sellerEmail, Long proposalId, Long contactId) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        proposalService.getMine(market, proposalId);
        return ProposalContactResponse.of(contactService.get(market, proposalId, contactId));
    }

    private static ProposalInviteResponse response(ProposalInviteService.InviteResult r) {
        LocalDateTime deadline = r.link().getReplyDeadlineAt();
        return new ProposalInviteResponse(r.code(), r.url(), deadline,
                ProposalGuideTextView.of(ProposalGuideTextRenderer.render(r.content(), r.url(), r.guideDeadline())));
    }
}
