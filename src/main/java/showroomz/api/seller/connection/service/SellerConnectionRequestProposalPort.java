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

    /** 요청 id → 붙은 제안서 이름. 없는 요청은 빠진다. */
    Map<Long, String> proposalNames(Collection<ConnectionRequest> requests);

    /** 요청 id → 붙은 제안서의 희망 공구 기간 글. 기간을 비운 제안서는 빠진다. */
    Map<Long, String> proposalPeriodTexts(Collection<ConnectionRequest> requests);

    SentConnectionRequestDetail.ProposalSummary proposalSummary(ConnectionRequest request);
}
