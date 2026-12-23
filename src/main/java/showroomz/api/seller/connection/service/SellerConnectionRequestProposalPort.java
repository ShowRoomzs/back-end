package showroomz.api.seller.connection.service;

import showroomz.api.seller.connection.dto.ConnectionRequestCreateRequest;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateResponse;
import showroomz.api.seller.connection.dto.SentConnectionRequestDetail;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;

/** 보낸 연결 요청 화면이 제안서(P1 · P2)에서 빌려 오는 것 — 제안서를 붙여 보내기 · 줄의 제안서 제목 · 상세의 제안서 요약. */
public interface SellerConnectionRequestProposalPort {

    ConnectionRequestCreateResponse requestWithProposal(Market market, Creator target, ConnectionRequestCreateRequest body,
                                                        LocalDateTime now);

    /** 요청 id → 붙은 제안서 제목. 없는 요청은 빠진다. */
    Map<Long, String> proposalTitles(Collection<ConnectionRequest> requests);

    SentConnectionRequestDetail.ProposalSummary proposalSummary(ConnectionRequest request);
}
