package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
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
import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.entity.ProposalLinkApplication;
import showroomz.domain.proposal.entity.ProposalLinkVisitor;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalLinkApplicationRepository;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.type.InviteLinkClosedReason;
import showroomz.domain.proposal.type.InviteLinkStatus;
import showroomz.domain.proposal.type.ProposalExpireReason;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 제안 링크(61 설계서 4-3 · 6절 · 69 계획 3-5 ~ 3-10) — 복사 · 닫기 · 공개 조회 · 거절 · 로그인 뒤 수락 · 가입 신청 · 승인 훅.
 *
 * <p>답하기는 {@code READ_COMMITTED} 다 — 제안서를 잠근 뒤에 읽는 값이 먼저 끝난 요청의 결과여야 한다(기본 격리 수준은 트랜잭션 처음의 값을 읽는다).
 *
 * <p>승인 훅은 예상할 수 있는 「수락할 수 없는」 경우(브랜드 정지 · 탈퇴 · 제안서 삭제)를 미리 판정해 건너뛴다 — 예외를 삼키지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ProposalInviteService {

    private final ProposalRepository proposalRepository;
    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ProposalInviteLinkRepository linkRepository;
    private final ProposalLinkApplicationRepository linkApplicationRepository;
    private final ProposalService proposalService;
    private final ProposalSendService sendService;
    private final ProposalSnapshotFactory snapshotFactory;
    private final ProposalPublicLinks publicLinks;
    private final ProposalLinkResolver linkResolver;
    private final ProposalLinkAcceptService linkAcceptService;
    private final ProposalLinkVisitors visitors;
    private final ProposalContactService contactService;
    private final ProposalInviteUrls inviteUrls;
    private final MarketRepository marketRepository;
    private final CreatorRepository creatorRepository;
    private final CreatorApplicationRepository applicationRepository;
    private final ConnectionRepository connectionRepository;
    private final ConnectionRequestService connectionRequestService;
    private final MessageThreadRepository threadRepository;
    private final BrandSanctionGuard brandSanctionGuard;

    /** 이 제안에 내가 한 답 — 로그인했으면 계정, 아니면 브라우저로 본다. */
    public enum ViewerState { NONE, DECLINED, CONTACT_LEFT, APPLICATION_PENDING, ACCEPTED }

    public enum ClaimOutcome { ACCEPTED, APPLICATION_PENDING, NEED_APPLICATION, CLOSED }

    /** @param guideDeadline 안내문에 적을 회신 기한 — 새로 만들고 아직 복사하지 않은 링크면 오늘 복사한 때의 기한 */
    public record InviteResult(String code, String url, ProposalInviteLink link, ProposalSnapshotContent content,
                               LocalDateTime guideDeadline) {
    }

    /**
     * @param content    사본 — NOT_FOUND 면 null. CLOSED 면 화면에는 이름만 쓴다
     * @param answeredAt 답한 때 — 거절한 날 · 연락처를 남긴 날 · 수락한 날
     * @param threadId   [ACCEPTED] 스레드
     * @param contactPhoneMasked [CONTACT_LEFT] 이 브라우저에서 남긴 번호 — 가린 값
     */
    public record InviteView(ProposalLinkResolver.Resolved resolved, ProposalSnapshotContent content, ViewerState viewerState,
                             LocalDateTime answeredAt, Long threadId, String contactPhoneMasked) {

        InviteView(ProposalLinkResolver.Resolved resolved, ProposalSnapshotContent content, ViewerState viewerState,
                   LocalDateTime answeredAt, Long threadId) {
            this(resolved, content, viewerState, answeredAt, threadId, null);
        }
    }

    public record ClaimResult(ClaimOutcome outcome, Long sendId, Long threadId, Long messageId) {

        static ClaimResult of(ClaimOutcome outcome) {
            return new ClaimResult(outcome, null, null, null);
        }
    }

    // ── 링크 복사 · 닫기(브랜드) ──────────────────────────────────────────

    /** [링크 복사] · [안내문 복사] — 제안서마다 링크는 하나. 다시 복사하면 코드는 그대로고 내용과 회신 기한만 지금 것이 된다. */
    @Transactional
    public InviteResult copyPublicLink(Market market, Long proposalId, LocalDateTime now) {
        return copy(market, proposalId, false, now);
    }

    /** [새 링크 만들기](AK-52) — 닫은 제안서를 새 코드로 다시 연다. 열린 링크가 있으면 그 링크를 돌려준다. 닫은 링크는 다시 열리지 않는다. 회신 기한은 처음 복사할 때 정한다. */
    @Transactional
    public InviteResult renewPublicLink(Market market, Long proposalId, LocalDateTime now) {
        return copy(market, proposalId, true, now);
    }

    private InviteResult copy(Market market, Long proposalId, boolean reopen, LocalDateTime now) {
        brandSanctionGuard.requireNotSuspended(market, BrandBlockedAction.PROPOSAL_SEND);
        Proposal proposal = proposalService.lockMine(market, proposalId);
        Map<Long, Product> products = proposalService.productsOf(proposal);
        ProposalSendabilityPolicy.require(proposal, products, now);
        ProposalSnapshot snapshot = snapshotFactory.obtain(proposal, market, products, now);
        ProposalInviteLink link = reopen ? publicLinks.renew(proposal, snapshot.getId()) : publicLinks.copy(proposal, snapshot.getId(), now);
        return new InviteResult(link.getCode(), inviteUrls.of(link.getCode()), link, ProposalSnapshotFactory.read(snapshot),
                link.getReplyDeadlineAt() != null ? link.getReplyDeadlineAt() : ProposalSendabilityPolicy.replyDeadline(proposal, now));
    }

    /**
     * [공용 링크 닫기](P4) — 열린 링크 전부(옛 전용 링크도) · 「링크를 닫을 때까지」로 보낸 기다리는 건도 함께 마감한다.
     * 건(쌍 → 건)을 먼저 정리하고 제안서를 잠근 뒤, 그 사이에 새로 보낸 건을 한 번 더 훑는다.
     */
    @Transactional
    public void closePublicLinks(Market market, Long proposalId, LocalDateTime now) {
        proposalService.getMine(market, proposalId);
        sendService.expireUntilClosed(proposalId, now);
        Proposal proposal = proposalService.lockMine(market, proposalId);
        for (ProposalInviteLink link : linkRepository.findByProposalIdAndStatus(proposalId, InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.PUBLIC_CLOSED, now);
        }
        proposal.closePublicLinks(now);
        sendService.expireUntilClosed(proposalId, now);
    }

    // ── 공개 조회 · 거절(로그인 없음) ─────────────────────────────────────

    /**
     * 공개 조회 — 세지 않는다(세기는 부른 쪽이 {@link ProposalLinkVisitors#open}). 이미 답한 사람은 링크가 닫혀도 자기 결과를 본다.
     *
     * @param user         로그인한 회원 — 없으면 null
     * @param visitorToken 브라우저 쿠키 — 없으면 null
     */
    @Transactional(readOnly = true)
    public InviteView view(String rawCode, Users user, String visitorToken, LocalDateTime now) {
        ProposalLinkResolver.Resolved r = linkResolver.resolve(rawCode, now);
        if (r.link() == null) {
            return new InviteView(r, null, ViewerState.NONE, null, null);
        }
        Long proposalId = r.proposal().getId();
        ProposalSnapshotContent content = snapshotRepository.findById(r.link().getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElse(null);
        if (user != null) {
            Creator creator = activeCreator(user);
            if (creator != null) {
                Optional<ProposalSend> accepted = linkAcceptService.findAccepted(proposalId, r.market().getId(), creator);
                if (accepted.isPresent()) {
                    return new InviteView(r, content, ViewerState.ACCEPTED, accepted.get().getRespondedAt(), accepted.get().getThreadId());
                }
            } else {
                Optional<CreatorApplication> pending = pendingApplication(user);
                if (pending.isPresent()
                        && linkApplicationRepository.existsByCreatorApplicationIdAndProposalId(pending.get().getId(), proposalId)) {
                    return new InviteView(r, content, ViewerState.APPLICATION_PENDING, null, null);
                }
            }
        }
        ProposalLinkVisitor visitor = visitors.find(proposalId, visitorToken).orElse(null);
        if (visitor != null && visitor.getContactLeftAt() != null) {
            return new InviteView(r, content, ViewerState.CONTACT_LEFT, visitor.getContactLeftAt(), null,
                    contactService.maskedPhoneOf(visitor));
        }
        if (visitor != null && visitor.getDeclinedAt() != null) {
            return new InviteView(r, content, ViewerState.DECLINED, visitor.getDeclinedAt(), null);
        }
        return new InviteView(r, content, ViewerState.NONE, null, null);
    }

    /** [거절] — 이름을 묻지 않으므로 브라우저마다 한 번만 세고, 브랜드에 알리지 않는다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void decline(String rawCode, String visitorToken, LocalDateTime now) {
        ProposalLinkResolver.Resolved r = linkResolver.resolve(rawCode, now);
        if (!r.isOpen()) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED);
        }
        visitors.decline(r.proposal().getId(), visitorToken, now);
    }

    // ── 로그인 뒤 수락 ───────────────────────────────────────────────────

    /**
     * [수락] 뒤 로그인을 마침 — 이미 입점한 사람은 여기서 연결과 수락이 끝난다. 심사 중이면 그 신청에 묶어 승인된 때 수락하고, 신청한 적이
     * 없으면(반려된 신청만 있어도) 신청이 필요하다고 답한다. 여러 번 불러도 같다.
     *
     * @param seenSnapshotId 화면에서 본 사본 — 그 사이 브랜드가 고쳤으면 409 {@code PROPOSAL_CONTENT_CHANGED}. null 이면 보지 않는다
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClaimResult claim(String rawCode, Users user, Long seenSnapshotId, String visitorToken, LocalDateTime now) {
        ProposalLinkResolver.Resolved r = linkResolver.resolve(rawCode, now);
        if (r.link() == null) {
            return ClaimResult.of(ClaimOutcome.CLOSED);
        }
        Long proposalId = r.proposal().getId();
        Creator creator = activeCreator(user);
        ClaimResult result;
        if (creator != null) {
            if (!r.isOpen()) {
                return linkAcceptService.findAccepted(proposalId, r.market().getId(), creator)
                        .map(s -> new ClaimResult(ClaimOutcome.ACCEPTED, s.getId(), s.getThreadId(), s.getThreadMessageId()))
                        .orElseGet(() -> ClaimResult.of(ClaimOutcome.CLOSED));
            }
            ProposalLinkAcceptService.Accepted a = linkAcceptService.accept(new ProposalLinkAcceptService.Target(r.proposal(), r.market(),
                    r.link().getSnapshotId(), r.link().getId(), true, seenSnapshotId), creator, now);
            result = new ClaimResult(ClaimOutcome.ACCEPTED, a.sendId(), a.threadId(), a.messageId());
        } else {
            CreatorApplication pending = pendingApplication(user).orElse(null);
            if (pending != null && linkApplicationRepository.existsByCreatorApplicationIdAndProposalId(pending.getId(), proposalId)) {
                result = ClaimResult.of(ClaimOutcome.APPLICATION_PENDING);
            } else if (!r.isOpen()) {
                return ClaimResult.of(ClaimOutcome.CLOSED);
            } else if (pending != null) {
                bindToApplication(r, pending, seenSnapshotId, now);
                result = ClaimResult.of(ClaimOutcome.APPLICATION_PENDING);
            } else {
                result = ClaimResult.of(ClaimOutcome.NEED_APPLICATION);
            }
        }
        visitors.clearDeclined(proposalId, visitorToken);
        return result;
    }

    // ── 신청 · 승인 · 반려 훅 ────────────────────────────────────────────

    /** 신청서에 초대 코드가 실려 옴 — 링크가 닫혔으면 신청은 그대로 받고 초대만 무시한다. */
    @Transactional
    public void onApplicationSubmitted(CreatorApplication application, String rawCode, LocalDateTime now) {
        ProposalLinkResolver.Resolved r = linkResolver.resolve(rawCode, now);
        if (r.isOpen()) {
            bindToApplication(r, application, null, now);
        }
    }

    /**
     * 승인 — 묶인 제안마다 연결과 수락을 한 번에 한다. 링크가 닫혔거나 회신 기한이 지났어도 한다(신청한 때 이미 수락했다). 브랜드가 정지 ·
     * 탈퇴했거나 제안서가 지워졌으면 그 제안만 건너뛴다.
     *
     * @return 수락한 브랜드명 — 승인 메일에 넣는다
     */
    @Transactional
    public List<String> onApplicationApproved(CreatorApplication application, Creator creator, LocalDateTime now) {
        Set<Long> askedBefore = deliverLegacyApplied(application, creator, now);
        Set<String> brands = new LinkedHashSet<>();
        for (ProposalLinkApplication applied : linkApplicationRepository.findByCreatorApplicationIdOrderByIdAsc(application.getId())) {
            Market market = marketRepository.findById(applied.getMarketId()).orElse(null);
            Proposal proposal = proposalRepository.findById(applied.getProposalId()).orElse(null);
            if (askedBefore.contains(applied.getProposalId()) || !ProposalLinkResolver.isAvailable(market, proposal)) {
                continue;
            }
            linkAcceptService.accept(new ProposalLinkAcceptService.Target(proposal, market, applied.getSnapshotId(), applied.getLinkId(),
                    false, null), creator, now);
            brands.add(market.getMarketName());
        }
        return new ArrayList<>(brands);
    }

    /** 반려 — 신청 줄은 두고(가입 신청 인원에 남는다) 수락하지 않는다. 링크는 여러 사람이 쓰므로 닫지 않는다. */
    @Transactional
    public void onApplicationRejected(CreatorApplication application, LocalDateTime now) {
        for (ProposalSend pre : sendRepository.findByCreatorApplicationId(application.getId())) {
            ProposalSend send = sendService.lockSend(pre.getId());
            if (send.isWaiting()) {
                send.expire(ProposalExpireReason.APPLICATION_REJECTED, now);
            }
        }
    }

    // ── 내부 ───────────────────────────────────────────────────────────

    private Creator activeCreator(Users user) {
        return user.getRoleType() != RoleType.CREATOR ? null
                : creatorRepository.findByUser_Id(user.getId()).filter(c -> !c.isWithdrawn()).orElse(null);
    }

    private Optional<CreatorApplication> pendingApplication(Users user) {
        return applicationRepository.findTopByUser_IdAndStatusOrderByCreatedAtDesc(user.getId(), CreatorApplicationStatus.PENDING);
    }

    /** 신청에 묶는다 — 신청 하나에 제안서마다 한 줄. 같은 요청이 겹쳐도 하나만 남게 제안서를 잠근다. */
    private void bindToApplication(ProposalLinkResolver.Resolved r, CreatorApplication application, Long seenSnapshotId,
                                   LocalDateTime now) {
        ProposalInviteLink link = linkResolver.lockOpen(r.link().getId(), now).link();
        if (!linkApplicationRepository.existsByCreatorApplicationIdAndProposalId(application.getId(), link.getProposalId())) {
            ProposalSendService.requireSeen(seenSnapshotId, link.getSnapshotId());
            linkApplicationRepository.save(ProposalLinkApplication.of(link, application.getUser().getId(), application.getId(), now));
        }
    }

    /**
     * [옛 신청 건] 1230 이전 화면에서 신청한 사람은 「수락」을 누른 적이 없다 — 승인되면 예전처럼 연결 요청(이미 연결됐으면 스레드 카드)만 보내
     * 스스로 답하게 한다(69 계획 Q3). 심사 중에 지난 회신 기한은 비운다.
     *
     * @return 이렇게 보낸 제안서 — 새 방식으로 다시 수락하지 않는다
     */
    private Set<Long> deliverLegacyApplied(CreatorApplication application, Creator creator, LocalDateTime now) {
        List<ProposalSend> applied = sendRepository.findByCreatorApplicationId(application.getId()).stream()
                .filter(s -> s.getStatus() == ProposalSendStatus.APPLIED).toList();
        for (ProposalSend pre : applied) {
            ProposalSend send = sendService.lockSend(pre.getId());
            Market market = marketRepository.findById(send.getMarketId()).orElse(null);
            if (!ProposalLinkResolver.isAvailable(market, proposalRepository.findById(send.getProposalId()).orElse(null))) {
                send.expire(ProposalExpireReason.BRAND_UNAVAILABLE, now);
                continue;
            }
            LocalDateTime deadline = send.getReplyDeadlineAt() == null || send.getReplyDeadlineAt().isBefore(now) ? null
                    : send.getReplyDeadlineAt();
            send.bindCreator(creator.getId(), deadline);
            Connection pair = connectionRepository.findPairForUpdate(market.getId(), creator.getId()).orElse(null);
            if (pair == null) {
                connectionRequestService.request(market, creator, send.getMessage(), List.of(), ConnectionRequestOrigin.INVITE, request -> {
                    send.linkToRequest(request.getId());
                    request.attachProposal(send.getId(), deadline);
                }, now);
            } else if (pair.getStatus() == ConnectionStatus.CONNECTED) {
                MessageThread thread = threadRepository.findByConnectionAndKind(pair, ThreadKind.CONNECTION).orElseThrow();
                sendService.postProposalCard(thread, send, market.getId());
            }
            // 같은 브랜드의 요청이 이미 기다리면 그대로 둔다 — 그 요청이 수락될 때 스레드 카드로 옮겨진다.
        }
        return applied.stream().map(ProposalSend::getProposalId).collect(Collectors.toSet());
    }
}
