package showroomz.api.seller.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.proposal.service.ProposalPdfService;
import showroomz.api.seller.proposal.dto.ProposalGuideTextView;
import showroomz.api.seller.proposal.dto.ProposalInviteRequest;
import showroomz.api.seller.proposal.dto.ProposalInviteResponse;
import showroomz.domain.market.entity.Market;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.service.ProposalGuideTextRenderer;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalService;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

/** 파트너센터 미가입 초대(61 설계서 4-3 · 8-3) — 링크 · 공용 링크 닫기 · 안내문 미리보기. */
@Service
@RequiredArgsConstructor
public class SellerProposalInviteService {

    static final String LINK_PLACEHOLDER = "(제안 링크)";
    private static final Set<ProposalSendChannel> INVITE_CHANNELS = EnumSet.of(ProposalSendChannel.PDF, ProposalSendChannel.LINK,
            ProposalSendChannel.GUIDE_TEXT);

    private final SellerProposalService sellerProposalService;
    private final ProposalService proposalService;
    private final ProposalInviteService inviteService;
    private final ProposalPdfService pdfService;

    @Transactional
    public ProposalInviteResponse createInvite(String sellerEmail, Long proposalId, ProposalInviteRequest body) {
        if (!INVITE_CHANNELS.contains(body.channel())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보낸 방법은 PDF · LINK · GUIDE_TEXT 만 고를 수 있어요.");
        }
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        ProposalInviteService.InviteResult r = inviteService.createInvite(market, proposalId, body.handle(), body.message(),
                body.channel(), LocalDateTime.now());
        ProposalGuideTextView guide = null;
        if (body.channel() == ProposalSendChannel.GUIDE_TEXT) {
            String recipient = r.kind() == InviteLinkKind.DEDICATED ? r.link().getRecipientHandle() : null;
            guide = ProposalGuideTextView.of(ProposalGuideTextRenderer.render(r.content(), recipient, r.link().getMessage(), r.url(),
                    inviteService.replyDeadlineOf(r.sendId())));
        }
        ProposalInviteResponse.RegisteredCreator registered = r.registeredCreator() == null ? null
                : new ProposalInviteResponse.RegisteredCreator(r.registeredCreator().creatorId(), r.registeredCreator().showroomName(),
                r.registeredCreator().relation());
        return new ProposalInviteResponse(r.code(), r.url(), r.kind(), r.sendId(), guide, registered);
    }

    /** [새 링크 만들기](68 계획 · AK-52) — 닫았던 공용 링크 대신 새 코드의 공용 링크. */
    @Transactional
    public ProposalInviteResponse renewPublicLink(String sellerEmail, Long proposalId) {
        ProposalInviteService.InviteResult r = inviteService.renewPublicLink(sellerProposalService.getMyMarket(sellerEmail),
                proposalId, LocalDateTime.now());
        return new ProposalInviteResponse(r.code(), r.url(), r.kind(), r.sendId(), null, null);
    }

    @Transactional
    public void closePublicLinks(String sellerEmail, Long proposalId) {
        inviteService.closePublicLinks(sellerProposalService.getMyMarket(sellerEmail), proposalId, LocalDateTime.now());
    }

    /** P3c 미리보기 — 받는 사람 · 메시지 없음 · 링크는 자리 표시. 지금 원본으로 만든다(사본을 만들지 않음). */
    @Transactional(readOnly = true)
    public ProposalGuideTextView guideTextPreview(String sellerEmail, Long proposalId) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        Proposal proposal = proposalService.getMine(market, proposalId);
        return ProposalGuideTextView.of(ProposalGuideTextRenderer.render(
                ProposalSnapshotFactory.assemble(proposal, market, proposalService.productsOf(proposal)), null, null,
                LINK_PLACEHOLDER, null));
    }

    @Transactional(readOnly = true)
    public ProposalPdfService.PdfFile invitePdf(String sellerEmail, String code) {
        return pdfService.invitePdf(sellerProposalService.getMyMarket(sellerEmail), code);
    }
}
