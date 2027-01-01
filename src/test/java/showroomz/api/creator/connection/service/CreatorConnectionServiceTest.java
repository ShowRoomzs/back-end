package showroomz.api.creator.connection.service;

import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.notification.service.NotificationPublisher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.creator.connection.dto.ConnectionRequestItem;
import showroomz.api.creator.connection.type.ConnectionRequestStatusFilter;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CreatorConnectionServiceTest {

    private static final String CREATOR_EMAIL = "soyeon@showroomz.co.kr";
    private static final long CREATOR_ID = 12L;

    /** 수락 · 거절은 새 요청 서비스가 한다(61 설계서 7-6) — 여기는 넘기는 것만 본다. */
    @Mock
    private showroomz.domain.connection.service.ConnectionRequestService connectionRequestService;

    @Mock
    private ConnectionRepository connectionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CreatorRepository creatorRepository;

    @InjectMocks
    private CreatorConnectionService creatorConnectionService;

    private final Creator me = Creator.builder().id(CREATOR_ID).showroomName("뷰티_소연").build();

    private void givenAuthenticatedCreator() {
        Users user = new Users();
        given(userRepository.findByUsername(CREATOR_EMAIL)).willReturn(Optional.of(user));
        given(creatorRepository.findByUser(user)).willReturn(Optional.of(me));
    }

    private static Market market() {
        Market market = new Market();
        market.setMarketName("코코브라운");
        return market;
    }

    private Connection requestedPair() {
        return Connection.requestPair(market(), me);
    }

    @Test
    @DisplayName("요청 목록은 브랜드 정보와 상태(REQUESTED/CONNECTED/REJECTED)를 내려준다")
    void requestItemCarriesMarketInfoAndStatus() {
        Market market = market();
        market.setId(7L);
        market.setMarketImageUrl("https://example.com/market/7.jpg");

        givenAuthenticatedCreator();
        given(connectionRepository.findRequestsByCreator(eq(me), eq(ConnectionRequestStatusFilter.REQUESTED.getStatuses()),
                isNull(), any()))
                .willReturn(new PageImpl<>(List.of(Connection.requestPair(market, me))));

        ConnectionRequestItem item = creatorConnectionService
                .getRequests(CREATOR_EMAIL, ConnectionRequestStatusFilter.REQUESTED, null, new PagingRequest())
                .getContent().get(0);

        assertThat(item.getMarketId()).isEqualTo(7L);
        assertThat(item.getMarketName()).isEqualTo("코코브라운");
        assertThat(item.getMarketImageUrl()).isEqualTo("https://example.com/market/7.jpg");
        assertThat(item.getStatus()).isEqualTo(ConnectionStatus.REQUESTED);
        assertThat(item.getRequestedAt()).isNotNull();
    }

    @Test
    @DisplayName("status=ALL이면 수락·거절된 요청도 포함하고 status로 구분한다")
    void includesAcceptedAndRejectedWhenStatusAll() {
        Market acceptedMarket = market();
        acceptedMarket.setId(1L);
        acceptedMarket.setMarketName("수락브랜드");
        Connection accepted = Connection.requestPair(acceptedMarket, me);
        accepted.markConnected();

        Market rejectedMarket = market();
        rejectedMarket.setId(2L);
        rejectedMarket.setMarketName("거절브랜드");
        Connection rejected = Connection.requestPair(rejectedMarket, me);
        rejected.markRejected();

        givenAuthenticatedCreator();
        given(connectionRepository.findRequestsByCreator(eq(me), eq(ConnectionRequestStatusFilter.ALL.getStatuses()),
                isNull(), any()))
                .willReturn(new PageImpl<>(List.of(accepted, rejected)));

        var items = creatorConnectionService
                .getRequests(CREATOR_EMAIL, ConnectionRequestStatusFilter.ALL, null, new PagingRequest())
                .getContent();

        assertThat(items).extracting(ConnectionRequestItem::getStatus)
                .containsExactly(ConnectionStatus.CONNECTED, ConnectionStatus.REJECTED);
        assertThat(items).extracting(ConnectionRequestItem::getMarketName)
                .containsExactly("수락브랜드", "거절브랜드");
    }

    @Test
    @DisplayName("status=REQUESTED면 미처리 상태 목록만 조회한다")
    void filtersRequestedOnly() {
        givenAuthenticatedCreator();
        given(connectionRepository.findRequestsByCreator(eq(me), eq(ConnectionRequestStatusFilter.REQUESTED.getStatuses()),
                isNull(), any()))
                .willReturn(new PageImpl<>(List.of()));

        creatorConnectionService.getRequests(CREATOR_EMAIL, ConnectionRequestStatusFilter.REQUESTED, null,
                new PagingRequest());

        verify(connectionRepository)
                .findRequestsByCreator(eq(me), eq(ConnectionRequestStatusFilter.REQUESTED.getStatuses()), isNull(), any());
    }

    @Test
    @DisplayName("브랜드명 검색어는 공백을 정리해서 넘기고, 빈 값이면 전체 조회(null)로 넘긴다")
    void normalizesSearchKeyword() {
        givenAuthenticatedCreator();
        given(connectionRepository.findRequestsByCreator(eq(me), any(), any(), any()))
                .willReturn(new PageImpl<>(List.of()));

        creatorConnectionService.getRequests(CREATOR_EMAIL, ConnectionRequestStatusFilter.ALL, "  데일리  ",
                new PagingRequest());
        creatorConnectionService.getRequests(CREATOR_EMAIL, ConnectionRequestStatusFilter.ALL, "   ",
                new PagingRequest());

        verify(connectionRepository)
                .findRequestsByCreator(eq(me), eq(ConnectionRequestStatusFilter.ALL.getStatuses()), eq("데일리"), any());
        verify(connectionRepository)
                .findRequestsByCreator(eq(me), eq(ConnectionRequestStatusFilter.ALL.getStatuses()), isNull(), any());
    }

    @Test
    @DisplayName("옛 수락 경로(쌍 id)는 그 쌍의 기다리는 요청을 찾아 새 요청 서비스로 넘긴다 — 연결만 수락 (61 설계서 7-6)")
    void acceptDelegatesToPendingRequest() {
        givenAuthenticatedCreator();
        given(connectionRequestService.findPendingRequestId(me, 1L)).willReturn(31L);

        creatorConnectionService.accept(CREATOR_EMAIL, 1L);

        verify(connectionRequestService).accept(eq(me), eq(31L), eq(false), any(), any());
    }

    @Test
    @DisplayName("옛 거절 경로(쌍 id)도 같은 요청으로 넘긴다")
    void rejectDelegatesToPendingRequest() {
        givenAuthenticatedCreator();
        given(connectionRequestService.findPendingRequestId(me, 1L)).willReturn(31L);

        creatorConnectionService.reject(CREATOR_EMAIL, 1L);

        verify(connectionRequestService).reject(eq(me), eq(31L), any());
    }

    @Test
    @DisplayName("기다리는 요청이 없는 쌍(이미 처리됨 · 남의 것)은 요청 서비스의 판정 그대로 막힌다")
    void missingPendingRequestPropagates() {
        givenAuthenticatedCreator();
        given(connectionRequestService.findPendingRequestId(me, 1L))
                .willThrow(new BusinessException(ErrorCode.CONNECTION_INVALID_STATUS));

        assertThatThrownBy(() -> creatorConnectionService.accept(CREATOR_EMAIL, 1L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.CONNECTION_INVALID_STATUS);
    }
}
