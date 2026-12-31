package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.domain.member.brand.type.BrandBlockedAction;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ThreadKind;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.type.InviteLinkClosedReason;
import showroomz.domain.proposal.type.InviteLinkKind;
import showroomz.domain.proposal.type.InviteLinkStatus;
import showroomz.domain.proposal.type.ProposalExpireReason;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 미가입 초대(61 설계서 4-3 · 6절) — 링크 만들기 · 공개 조회 · [관심 없어요] · 로그인 뒤 이어받기 · 신청 · 승인 · 반려 훅.
 *
 * <p>승인 · 이어받기로 요청을 만들 때는 보내기 판정(3-4)을 하지 않는다 — 이미 보낸 것이다. 브랜드가 정지 · 탈퇴면 요청을 만들지 않는다.
 * 승인 훅은 예상할 수 있는 「못 만드는」 경우를 미리 판정해 건너뛴다(예외를 삼키지 않는다 — 6-5).
 */
@Service
@RequiredArgsConstructor
public class ProposalInviteService {

    /** 승인 뒤 최소 답할 시간 — 승인일(KST) + 3일 23:59:59(6-1). */
    static final int MIN_DAYS_AFTER_APPROVAL = 3;
    static final Pattern HANDLE = Pattern.compile("^[a-z0-9._]{1,30}$");
    private static final int CODE_ATTEMPTS = 5;

    private final ProposalRepository proposalRepository;
    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ProposalInviteLinkRepository linkRepository;
    private final ProposalService proposalService;
    private final ProposalSendService sendService;
    private final ProposalSnapshotFactory snapshotFactory;
    private final ProposalInviteUrls inviteUrls;
    private final MarketRepository marketRepository;
    private final CreatorRepository creatorRepository;
    private final CreatorApplicationRepository applicationRepository;
    private final ConnectionRepository connectionRepository;
    private final ConnectionRequestRepository connectionRequestRepository;
    private final ConnectionRequestService connectionRequestService;
    private final MessageThreadRepository threadRepository;
    private final BrandSanctionGuard brandSanctionGuard;
    private final NotificationPublisher notificationPublisher;

    public enum ViewState { OPEN, CLAIMED_BY_OTHER, CLOSED }

    public enum ClaimOutcome { NEED_APPLICATION, APPLICATION_PENDING, REQUEST_CREATED, THREAD_CARD, CLOSED }

    public record RegisteredCreator(Long creatorId, String showroomName, String relation) {
    }

    public record InviteResult(String code, String url, Long sendId, InviteLinkKind kind, ProposalInviteLink link,
                               ProposalSnapshotContent content, RegisteredCreator registeredCreator) {
    }

    public record InviteView(ViewState state, Market market, ProposalSnapshotContent content, String message,
                             LocalDateTime replyDeadlineAt, boolean canDecline, boolean canApply, InviteLinkKind kind) {
    }

    public record ClaimResult(ClaimOutcome outcome, Long requestId, Long threadId, Long messageId, String prefillAccountId) {

        static ClaimResult of(ClaimOutcome outcome) {
            return new ClaimResult(outcome, null, null, null, null);
        }
    }

    // ── 링크 만들기(브랜드) ───────────────────────────────────────────────

    /**
     * 미가입 탭 보내기(4-3) — handle 이 있으면 전용 링크(그 사람의 기다리는 건 하나 · 같은 사본의 열린 링크는 다시 씀), 없으면 공용 링크.
     * 예전 사본의 링크는 닫지 않는다 — 이미 건넨 PDF 의 QR 이 살아 있어야 한다.
     */
    @Transactional
    public InviteResult createInvite(Market market, Long proposalId, String rawHandle, String message, ProposalSendChannel channel,
                                     LocalDateTime now) {
        brandSanctionGuard.requireNotSuspended(market, BrandBlockedAction.PROPOSAL_SEND);
        Proposal pre = proposalService.getMine(market, proposalId);
        Map<Long, Product> products = proposalService.productsOf(pre);
        ProposalSendabilityPolicy.require(pre, products, now);
        String handle = normalizeHandle(rawHandle);
        String normalizedMessage = normalizeMessage(message);

        Proposal proposal = proposalRepository.findByIdForUpdate(proposalId)
                .filter(p -> !p.isDeleted() && Objects.equals(p.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
        ProposalSnapshot snapshot = snapshotFactory.obtain(proposal, market, products, now);
        ProposalSnapshotContent content = ProposalSnapshotFactory.read(snapshot);

        if (handle == null) {
            // 닫은 공용 링크는 저절로 다시 열리지 않는다(68 계획 · AK-52) — [새 링크 만들기]로만 연다.
            if (proposal.getPublicLinkClosedAt() != null) {
                throw new BusinessException(ErrorCode.PROPOSAL_PUBLIC_LINK_CLOSED);
            }
            ProposalInviteLink link = linkRepository.findFirstByProposalIdAndSnapshotIdAndKindAndStatus(proposal.getId(),
                    snapshot.getId(), InviteLinkKind.PUBLIC, InviteLinkStatus.OPEN)
                    .orElseGet(() -> linkRepository.save(ProposalInviteLink.publicLink(newCode(), proposal, snapshot.getId())));
            return new InviteResult(link.getCode(), inviteUrls.of(link.getCode()), null, InviteLinkKind.PUBLIC, link, content, null);
        }

        ProposalSend send = sendRepository.findFirstByProposalIdAndRecipientKeyAndStatusInOrderByIdDesc(proposal.getId(),
                ProposalSend.handleKey(handle), ProposalSendStatus.WAITING).orElse(null);
        if (send == null) {
            send = sendRepository.save(ProposalSend.toHandle(proposal, snapshot.getId(), handle, channel, normalizedMessage,
                    ProposalSendabilityPolicy.replyDeadline(proposal.getReplyDays(), now), now));
        } else {
            send.resend(snapshot.getId(), channel, normalizedMessage, now);
        }
        ProposalSend target = send;
        ProposalInviteLink link = linkRepository.findBySendIdAndStatus(send.getId(), InviteLinkStatus.OPEN).stream()
                .filter(l -> l.getSnapshotId().equals(snapshot.getId())).findFirst()
                .orElseGet(() -> linkRepository.save(ProposalInviteLink.dedicated(newCode(), proposal, snapshot.getId(),
                        target.getId(), handle, normalizedMessage)));
        send.linkToInvite(link.getId());
        return new InviteResult(link.getCode(), inviteUrls.of(link.getCode()), send.getId(), InviteLinkKind.DEDICATED, link, content,
                registeredCreator(market, handle));
    }

    /** 전용 링크 건의 회신 기한(안내문 끝 줄). */
    @Transactional(readOnly = true)
    public LocalDateTime replyDeadlineOf(Long sendId) {
        return sendId == null ? null : sendRepository.findById(sendId).map(ProposalSend::getReplyDeadlineAt).orElse(null);
    }

    /** [공용 링크 닫기](P4) — 이 제안서의 열린 공용 링크 전부. 이미 들어온 신청 건은 그대로. */
    @Transactional
    public void closePublicLinks(Market market, Long proposalId, LocalDateTime now) {
        Proposal proposal = proposalService.getMine(market, proposalId);
        for (ProposalInviteLink link : linkRepository.findByProposalIdAndKindAndStatus(proposal.getId(), InviteLinkKind.PUBLIC,
                InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.PUBLIC_CLOSED, now);
        }
        proposal.closePublicLinks(now);
    }

    /**
     * [새 링크 만들기](68 계획 · AK-52) — 남은 열린 공용 링크를 닫고 「닫음」 표시를 지운 뒤 새 코드의 공용 링크를 만든다. 예전 링크(이미 건넨
     * PDF 의 QR)는 다시 열리지 않는다.
     */
    @Transactional
    public InviteResult renewPublicLink(Market market, Long proposalId, LocalDateTime now) {
        Proposal proposal = proposalService.getMine(market, proposalId);
        for (ProposalInviteLink link : linkRepository.findByProposalIdAndKindAndStatus(proposal.getId(), InviteLinkKind.PUBLIC,
                InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.PUBLIC_CLOSED, now);
        }
        proposal.reopenPublicLinks();
        linkRepository.flush();
        return createInvite(market, proposalId, null, null, null, now);
    }

    /** 브랜드가 자기 링크의 PDF 를 받을 때 — 내 마켓 링크만. */
    @Transactional(readOnly = true)
    public ProposalInviteLink getMyLink(Market market, String rawCode) {
        String code = InviteCodeGenerator.normalize(rawCode);
        return (code == null ? Optional.<ProposalInviteLink>empty() : linkRepository.findByCode(code))
                .filter(l -> Objects.equals(l.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED));
    }

    // ── 공개 조회 · 관심 없어요(로그인 없음) ────────────────────────────────

    /** 공개 조회(6-2) — 닫힌 이유는 나누지 않는다(있는 코드인지도 드러내지 않음). 전용 링크를 처음 열면 LINK_OPENED. */
    @Transactional
    public InviteView view(String rawCode, LocalDateTime now) {
        Resolved r = resolve(rawCode);
        if (r == null) {
            return new InviteView(ViewState.CLOSED, null, null, null, null, false, false, null);
        }
        ProposalSnapshotContent content = snapshotRepository.findById(r.link().getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElse(null);
        if (r.link().isDedicated()) {
            r.link().markOpened(now);
            if (r.send() != null) {
                r.send().markLinkOpened(now);
            }
        }
        boolean claimed = r.link().isDedicated() && r.link().getClaimedUserId() != null;
        ViewState state = claimed ? ViewState.CLAIMED_BY_OTHER : ViewState.OPEN;
        return new InviteView(state, r.market(), content, r.link().getMessage(),
                r.send() == null ? null : r.send().getReplyDeadlineAt(),
                state == ViewState.OPEN && r.link().isDedicated(), state == ViewState.OPEN, r.link().getKind());
    }

    /** [관심 없어요](6-3) — 전용 · 열림 · 이어받기 전 · 기다리는 건만. 되돌릴 수 없다. 브랜드 알림 → 제안 상세. */
    @Transactional
    public void decline(String rawCode, LocalDateTime now) {
        String code = InviteCodeGenerator.normalize(rawCode);
        ProposalInviteLink link = code == null ? null : linkRepository.findByCodeForUpdate(code).orElse(null);
        Resolved r = link == null ? null : resolve(link);
        if (r == null || !link.isDedicated() || link.getClaimedUserId() != null || r.send() == null) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED);
        }
        ProposalSend send = sendService.lockSend(r.send().getId());
        if (!send.isWaiting() || send.isPastDeadline(now)) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED);
        }
        send.reject(now);
        link.close(InviteLinkClosedReason.DECLINED, now);
        String who = "@" + send.getRecipientHandle();
        String title = r.content() == null ? "제안서" : r.content().title();
        notificationPublisher.publish(NotificationCommand.toSeller(send.getMarketId(), NotificationType.PROPOSAL_REJECTED)
                .actorType(NotificationActorType.CREATOR).actorName(who).emphasis(who)
                .title(who + "님이 제안을 거절했어요").body(title)
                .targetType(NotificationTargetType.PROPOSAL).targetId(send.getProposalId())
                .dedupKey("proposal-answered:" + send.getId()).build());
    }

    // ── 로그인 뒤 이어받기 ───────────────────────────────────────────────

    /**
     * 이어받기(6-4) — 갈래는 신청 API 의 판정 순서와 같다(이미 인플루언서 → 심사 중 신청 → 신청 필요). 멱등.
     * 반려된 적이 있어도 링크가 살아 있으면 신청 필요다(AF-25). 심사 반려로 닫힌 제안은 링크도 닫혀 CLOSED 로 끝난다.
     */
    @Transactional
    public ClaimResult claim(String rawCode, Users user, LocalDateTime now) {
        String code = InviteCodeGenerator.normalize(rawCode);
        ProposalInviteLink link = code == null ? null : linkRepository.findByCodeForUpdate(code).orElse(null);
        Resolved r = link == null ? null : resolve(link);
        if (r == null) {
            return ClaimResult.of(ClaimOutcome.CLOSED);
        }
        if (link.isDedicated() && link.isClaimedByOther(user.getId())) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLAIMED);
        }

        Creator creator = user.getRoleType() == RoleType.CREATOR ? creatorRepository.findByUser_Id(user.getId()).orElse(null) : null;
        if (creator != null && !creator.isWithdrawn()) {
            link.claim(user.getId(), now);
            return deliverToCreator(r, creator, now);
        }
        Optional<CreatorApplication> pending = applicationRepository.findTopByUser_IdAndStatusOrderByCreatedAtDesc(user.getId(),
                CreatorApplicationStatus.PENDING);
        if (pending.isPresent()) {
            link.claim(user.getId(), now);
            bindToApplication(r, pending.get(), user.getId(), now);
            return ClaimResult.of(ClaimOutcome.APPLICATION_PENDING);
        }
        link.claim(user.getId(), now);
        return new ClaimResult(ClaimOutcome.NEED_APPLICATION, null, null, null, link.isDedicated() ? link.getRecipientHandle() : null);
    }

    // ── 신청 · 승인 · 반려 훅 ────────────────────────────────────────────

    /** 신청서에 초대 코드가 실려 옴(6-5) — 코드가 닫혔거나 남이 이어받았으면 신청은 그대로 받고 초대만 무시한다. */
    @Transactional
    public void onApplicationSubmitted(CreatorApplication application, String rawCode, LocalDateTime now) {
        String code = InviteCodeGenerator.normalize(rawCode);
        if (code == null) {
            return;
        }
        ProposalInviteLink link = linkRepository.findByCodeForUpdate(code).orElse(null);
        Resolved r = link == null ? null : resolve(link);
        Long userId = application.getUser().getId();
        if (r == null || (link.isDedicated() && link.isClaimedByOther(userId))) {
            return;
        }
        link.claim(userId, now);
        bindToApplication(r, application, userId, now);
    }

    /**
     * 승인(6-5) — 묶인 건마다: 브랜드가 정지 · 탈퇴면 기한 지남(BRAND_UNAVAILABLE) · 아니면 인플루언서로 묶고 기한을 늘려
     * 연결 요청을 만든다(같은 브랜드의 둘째 건은 요청이 수락된 뒤 대화방 카드로). 승인 메일에 넣을 브랜드명을 돌려준다.
     */
    @Transactional
    public List<String> onApplicationApproved(CreatorApplication application, Creator creator, LocalDateTime now) {
        Set<String> brands = new LinkedHashSet<>();
        List<ProposalSend> bound = new ArrayList<>(sendRepository.findByCreatorApplicationId(application.getId()));
        bound.sort(Comparator.comparing(ProposalSend::getId));
        LocalDateTime floor = KstDates.endOfDay(KstDates.today(now).plusDays(MIN_DAYS_AFTER_APPROVAL));
        for (ProposalSend pre : bound) {
            ProposalSend send = sendService.lockSend(pre.getId());
            if (send.getStatus() != ProposalSendStatus.APPLIED) {
                continue;
            }
            Market market = marketRepository.findById(send.getMarketId()).orElse(null);
            Proposal proposal = proposalRepository.findById(send.getProposalId()).orElse(null);
            if (market == null || market.isSuspended() || market.isWithdrawn() || proposal == null || proposal.isDeleted()) {
                send.expire(ProposalExpireReason.BRAND_UNAVAILABLE, now);
                closeLinksOf(send, now);
                continue;
            }
            LocalDateTime deadline = send.getReplyDeadlineAt() == null || send.getReplyDeadlineAt().isBefore(floor)
                    ? floor : send.getReplyDeadlineAt();
            send.bindCreator(creator.getId(), deadline);
            deliver(send, market, creator, messageOf(send), now);
            brands.add(market.getMarketName());
        }
        return new ArrayList<>(brands);
    }

    /** 반려(6-5) — 묶인 건 기한 지남(APPLICATION_REJECTED) · 링크 닫음. 브랜드에 알리지 않는다. */
    @Transactional
    public void onApplicationRejected(CreatorApplication application, LocalDateTime now) {
        for (ProposalSend pre : sendRepository.findByCreatorApplicationId(application.getId())) {
            ProposalSend send = sendService.lockSend(pre.getId());
            if (send.isWaiting()) {
                send.expire(ProposalExpireReason.APPLICATION_REJECTED, now);
                closeLinksOf(send, now);
            }
        }
    }

    // ── 내부 ───────────────────────────────────────────────────────────

    private record Resolved(ProposalInviteLink link, Market market, Proposal proposal, ProposalSend send,
                            ProposalSnapshotContent content) {
    }

    private Resolved resolve(String rawCode) {
        String code = InviteCodeGenerator.normalize(rawCode);
        return code == null ? null : linkRepository.findByCode(code).map(this::resolve).orElse(null);
    }

    /** 열린 링크인가 — 링크 닫힘 · 제안서 삭제 · 브랜드 정지 · 탈퇴 · (전용) 건 끝 · 기한 지남이면 null. 정지는 링크를 닫지 않고 조회 때 판정한다(Q6). */
    private Resolved resolve(ProposalInviteLink link) {
        if (!link.isOpen()) {
            return null;
        }
        Market market = marketRepository.findById(link.getMarketId()).orElse(null);
        if (market == null || market.isSuspended() || market.isWithdrawn()) {
            return null;
        }
        Proposal proposal = proposalRepository.findById(link.getProposalId()).orElse(null);
        if (proposal == null || proposal.isDeleted()) {
            return null;
        }
        ProposalSend send = null;
        if (link.isDedicated()) {
            send = link.getSendId() == null ? null : sendRepository.findById(link.getSendId()).orElse(null);
            if (send == null || !send.isWaiting() || send.isPastDeadline(LocalDateTime.now())) {
                return null;
            }
        }
        ProposalSnapshotContent content = snapshotRepository.findById(link.getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElse(null);
        return new Resolved(link, market, proposal, send, content);
    }

    /** 이미 인플루언서인 사람이 이어받음(I5 · I5a) — 같은 제안서가 그 사람에게 기다리는 중이면 그 건으로 답한다. */
    private ClaimResult deliverToCreator(Resolved r, Creator creator, LocalDateTime now) {
        String key = ProposalSend.creatorKey(creator.getId());
        Optional<ProposalSend> existing = sendRepository.findFirstByProposalIdAndRecipientKeyAndStatusInOrderByIdDesc(
                r.proposal().getId(), key, ProposalSendStatus.WAITING);
        ProposalSend send;
        if (existing.isPresent()) {
            send = existing.get();
        } else if (r.link().isDedicated()) {
            send = sendService.lockSend(r.send().getId());
            if (!send.isWaiting()) {
                return ClaimResult.of(ClaimOutcome.CLOSED);
            }
            send.bindCreator(creator.getId(), null);
        } else {
            send = sendRepository.save(ProposalSend.toCreator(r.proposal(), r.link().getSnapshotId(), creator.getId(),
                    ProposalSendChannel.PUBLIC_LINK, ProposalSendabilityPolicy.replyDeadline(r.proposal().getReplyDays(), now), now));
            send.linkToInvite(r.link().getId());
        }
        return deliver(send, r.market(), creator, r.link().getMessage(), now);
    }

    /** 건을 인플루언서에게 전한다 — 연결됨이면 대화방 카드, 요청이 기다리는 중이면 그대로(수락 뒤 카드로), 아니면 연결 요청을 만든다. */
    private ClaimResult deliver(ProposalSend send, Market market, Creator creator, String message, LocalDateTime now) {
        if (send.getConnectionRequestId() != null) {
            return new ClaimResult(ClaimOutcome.REQUEST_CREATED, send.getConnectionRequestId(), null, null, null);
        }
        if (send.getThreadId() != null) {
            return new ClaimResult(ClaimOutcome.THREAD_CARD, null, send.getThreadId(), send.getThreadMessageId(), null);
        }
        Connection pair = connectionRepository.findPairForUpdate(market.getId(), creator.getId()).orElse(null);
        if (pair != null && pair.getStatus() == ConnectionStatus.CONNECTED) {
            MessageThread thread = threadRepository.findByConnectionAndKind(pair, ThreadKind.CONNECTION).orElse(null);
            if (thread != null) {
                Long messageId = sendService.postProposalCard(thread, send, market.getId());
                return new ClaimResult(ClaimOutcome.THREAD_CARD, null, thread.getId(), messageId, null);
            }
        }
        if (pair != null && pair.getStatus() == ConnectionStatus.REQUESTED) {
            // 쌍당 기다리는 요청 1건 · 요청에는 제안서 하나(Q18) — 그 요청이 수락되면 대화방 카드로 옮긴다.
            Long requestId = connectionRequestRepository.findPendingByConnectionId(pair.getId()).map(ConnectionRequest::getId)
                    .orElse(null);
            return new ClaimResult(ClaimOutcome.REQUEST_CREATED, requestId, null, null, null);
        }
        LocalDateTime deadline = send.getReplyDeadlineAt();
        ConnectionRequest request = connectionRequestService.request(market, creator, message, List.of(),
                ConnectionRequestOrigin.INVITE, r -> {
                    send.linkToRequest(r.getId());
                    r.attachProposal(send.getId(), deadline);
                }, now);
        return new ClaimResult(ClaimOutcome.REQUEST_CREATED, request.getId(), null, null, null);
    }

    /** 신청에 묶는다 — 전용은 그 건, 공용은 신청자 건(없으면 새로 · 기한 = 신청 시각 + N일). */
    private void bindToApplication(Resolved r, CreatorApplication application, Long userId, LocalDateTime now) {
        ProposalSend send;
        if (r.link().isDedicated()) {
            send = sendService.lockSend(r.send().getId());
            if (!send.isWaiting()) {
                return;
            }
        } else {
            send = sendRepository.findFirstByProposalIdAndRecipientKeyAndStatusInOrderByIdDesc(r.proposal().getId(),
                    ProposalSend.userKey(userId), ProposalSendStatus.WAITING).orElse(null);
            if (send == null) {
                send = sendRepository.save(ProposalSend.toPublicApplicant(r.proposal(), r.link().getSnapshotId(), userId, null,
                        ProposalSendabilityPolicy.replyDeadline(r.proposal().getReplyDays(), now), now));
                send.linkToInvite(r.link().getId());
            }
        }
        if (send.getStatus() == ProposalSendStatus.APPLIED && Objects.equals(send.getCreatorApplicationId(), application.getId())) {
            return;
        }
        send.markApplied(application.getId(), userId, r.link().getSnapshotId(), now);
    }

    private String messageOf(ProposalSend send) {
        if (send.getInviteLinkId() == null) {
            return send.getMessage();
        }
        return linkRepository.findById(send.getInviteLinkId()).map(ProposalInviteLink::getMessage).orElse(send.getMessage());
    }

    private void closeLinksOf(ProposalSend send, LocalDateTime now) {
        for (ProposalInviteLink link : linkRepository.findBySendIdAndStatus(send.getId(), InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.SEND_ENDED, now);
        }
    }

    private RegisteredCreator registeredCreator(Market market, String handle) {
        return creatorRepository.findByAccountIdIgnoreCase(handle).stream().filter(c -> !c.isWithdrawn()).findFirst()
                .map(c -> {
                    String relation = connectionRepository.findByTypeAndMarketAndCreator(
                                    showroomz.domain.connection.type.ConnectionType.PAIR, market, c)
                            .map(p -> p.getStatus() == ConnectionStatus.CONNECTED ? "CONNECTED"
                                    : p.getStatus() == ConnectionStatus.REQUESTED ? "REQUESTED" : "NONE")
                            .orElse("NONE");
                    return new RegisteredCreator(c.getId(), c.getShowroomName(), relation);
                }).orElse(null);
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

    static String normalizeHandle(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.strip();
        while (s.startsWith("@")) {
            s = s.substring(1);
        }
        s = s.toLowerCase(java.util.Locale.ROOT);
        if (!HANDLE.matcher(s).matches()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "아이디는 영문 소문자 · 숫자 · . · _ 로 30자까지예요.");
        }
        return s;
    }

    static String normalizeMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.strip();
        if (s.codePointCount(0, s.length()) > ConnectionRequest.MESSAGE_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "메시지는 200자까지 쓸 수 있어요.");
        }
        return s;
    }
}
