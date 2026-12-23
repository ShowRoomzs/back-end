package showroomz.api.creator.connection.service;

import showroomz.api.creator.connection.dto.ReceivedConnectionRequestDetail;
import showroomz.domain.connection.entity.ConnectionRequest;

import java.util.Collection;
import java.util.Map;

/** 받은 연결 요청 화면이 제안서(P2)에서 빌려 오는 것. */
public interface CreatorConnectionRequestProposalPort {

    Map<Long, String> proposalTitles(Collection<ConnectionRequest> requests);

    ReceivedConnectionRequestDetail.Proposal proposalSummaryForCreator(ConnectionRequest request);

    /** 붙은 건이 기다리는 중 · 기한 안인가 — [제안서도 함께 수락] 체크를 보일지. */
    boolean canAcceptWithProposal(ConnectionRequest request);
}
