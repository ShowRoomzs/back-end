package showroomz.api.creator.proposal.service;

import showroomz.api.common.proposal.service.ProposalPdfService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;
import showroomz.api.common.proposal.service.ProposalSendViews;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.service.ProposalSendService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** 스튜디오 받은 제안(S14 ~ S19 · 61 설계서 7-4) — 남의 건은 404. 요청함에 붙은 건은 요청함에서 답한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CreatorProposalSendService {

    private final UserRepository userRepository;
    private final CreatorRepository creatorRepository;
    private final MarketRepository marketRepository;
    private final ProposalSendRepository sendRepository;
    private final ProposalSendService sendService;
    private final ProposalSendViews views;
    private final MessageThreadRepository threadRepository;
    private final ProposalPdfService pdfService;

    public ProposalSendDetailResponse detail(String creatorEmail, Long sendId) {
        Creator creator = getMyCreator(creatorEmail);
        ProposalSend send = getMine(creator, sendId);
        Market m = marketRepository.findById(send.getMarketId()).orElse(null);
        ProposalSendDetailResponse.Party brand = m == null
                ? new ProposalSendDetailResponse.Party("BRAND", send.getMarketId(), "탈퇴한 브랜드", null, true)
                : new ProposalSendDetailResponse.Party("BRAND", m.getId(), m.getMarketName(), m.getMarketImageUrl(), false);
        return views.detail(send, true, null, brand);
    }

    /** 건을 잠근 뒤에 읽는 사본이 먼저 끝난 「제안서 수정」의 것이어야 한다 — 그래서 답하기는 {@code READ_COMMITTED}. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProposalSendDetailResponse accept(String creatorEmail, Long sendId, Long seenSnapshotId) {
        Creator creator = getMyCreator(creatorEmail);
        sendService.accept(creator, sendId, seenSnapshotId, LocalDateTime.now());
        return detail(creatorEmail, sendId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProposalSendDetailResponse reject(String creatorEmail, Long sendId) {
        Creator creator = getMyCreator(creatorEmail);
        sendService.reject(creator, sendId, LocalDateTime.now());
        return detail(creatorEmail, sendId);
    }

    /** 대화방 제안 패널(S15) — 이 브랜드에게 받은 건(최신 순). 가입 전 미가입 건은 creatorId 가 붙은 뒤부터 보인다. */
    public List<ProposalSendSummaryItem> threadProposals(String creatorEmail, Long threadId) {
        Creator creator = getMyCreator(creatorEmail);
        MessageThread thread = threadRepository.findById(threadId)
                .orElseThrow(() -> new BusinessException(ErrorCode.THREAD_NOT_FOUND));
        Connection c = thread.getConnection();
        if (c.getCreator() == null || !c.getCreator().getId().equals(creator.getId()) || c.getMarket() == null) {
            throw new BusinessException(ErrorCode.THREAD_ACCESS_DENIED);
        }
        return views.summaries(sendRepository.findByMarketIdAndCreatorIdOrderByIdDesc(c.getMarket().getId(), creator.getId()));
    }

    public ProposalPdfService.PdfFile pdf(String creatorEmail, Long sendId) {
        return pdfService.creatorSendPdf(getMyCreator(creatorEmail), sendId);
    }

    private ProposalSend getMine(Creator creator, Long sendId) {
        return sendRepository.findById(sendId).filter(s -> Objects.equals(s.getCreatorId(), creator.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND));
    }

    Creator getMyCreator(String creatorEmail) {
        Users user = userRepository.findByUsername(creatorEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return creatorRepository.findByUser(user).orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }
}
