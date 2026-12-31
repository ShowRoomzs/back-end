package showroomz.domain.member.creator.service;

import showroomz.domain.message.service.ThreadEventPublisher;
import showroomz.domain.message.type.ThreadEventCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.member.common.service.MemberNotifier;
import showroomz.domain.member.common.service.MemberSanctionRules;
import showroomz.domain.member.common.service.SuspendedWithdrawalPolicy;
import showroomz.domain.member.common.type.MemberType;
import showroomz.domain.member.common.type.MemberWithdrawalStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.entity.CreatorWithdrawalRequest;
import showroomz.domain.member.creator.repository.CreatorMemberQueryRepository;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.repository.CreatorWithdrawalRequestRepository;
import showroomz.domain.member.creator.type.CreatorAdminEventType;
import showroomz.domain.member.creator.type.CreatorWithdrawalCondition;
import showroomz.domain.member.creator.type.CreatorWithdrawalRejectReason;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ThreadKind;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;

/**
 * 인플루언서 탈퇴 — 신청 · 승인제의 <b>도메인 서비스</b>(§51-5 · 53 설계서 0-3 · 4-4). 신청 · 취소 · 반려 확인은 스튜디오(50 설계서 4절)가,
 * 승인 · 반려는 어드민이 부른다 — 조건 판정 · 열린 신청 1건 · 이력 기록이 같은 규칙에 묶이게 여기 둔다. 브랜드
 * {@code BrandWithdrawalService}와 같은 골격이다(정합 계획서 R1-6).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreatorWithdrawalService {

    /** 승인 기한 안내 — 스튜디오 「영업일 3일 이내」(1226 AF-3 · 무응답 자동 승인은 없다 · §55 B-7). */
    public static final int APPROVAL_DUE_BUSINESS_DAYS = showroomz.domain.common.AdminDuePolicy.REVIEW_BUSINESS_DAYS;
    private static final int REASON_MAX = 500;

    private final CreatorRepository creators;
    private final CreatorWithdrawalRequestRepository requests;
    private final CreatorWithdrawalEligibility eligibility;
    private final CreatorAdminHistoryRecorder history;
    private final showroomz.domain.common.AdminDuePolicy duePolicy;
    private final CreatorSanctionService sanctionService;
    private final CreatorMemberQueryRepository queries;
    private final MessageThreadRepository threads;
    private final MemberNotifier notifier;
    private final ThreadEventPublisher threadEvents;
    private final SuspendedWithdrawalPolicy suspendedWithdrawal;
    private final showroomz.domain.connection.service.ConnectionRequestService connectionRequestService;
    private final showroomz.domain.proposal.service.ProposalSendService proposalSendService;
    private final showroomz.domain.member.common.service.WithdrawnMemberArchiver archiver;
    private final showroomz.domain.member.creator.repository.CreatorApplicationRepository applications;
    private final showroomz.domain.post.repository.PostRepository posts;
    private final showroomz.global.service.StoredFileRemover fileRemover;

    @Transactional
    public CreatorWithdrawalRequest request(Long creatorId, String reasonText, LocalDateTime now) {
        Creator creator = creators.findForUpdate(creatorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
        if (creator.isWithdrawn()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWN);
        }
        // 정지 중 신청은 설정(member.sanction.allow-withdrawal-while-suspended)에 따라 — 기본 허용(1021 기-03 【잠정】 · 1017 8-2 의 차단을
        // 되돌렸다) · 끄면 409 CREATOR_SUSPENDED(55 계획서 S11 · 1021 7-3). 남은 정산 · 계약 조건은 정지와 무관하게 그대로 막는다.
        suspendedWithdrawal.requireCanRequest(MemberType.CREATOR, creator.isSuspended());
        String reason = reasonText == null ? "" : reasonText.strip();
        if (reason.isEmpty()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWAL_REASON_REQUIRED);
        }
        if (reason.length() > REASON_MAX) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "탈퇴 사유는 500자 이내로 입력해 주세요.");
        }
        if (requests.existsByCreatorIdAndStatus(creatorId, MemberWithdrawalStatus.PENDING)) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWAL_ALREADY_PENDING);
        }
        CreatorWithdrawalEligibility.Result result = eligibility.evaluate(creatorId);
        result.requireEligible(null);
        // 반려 안내를 닫지 않고 다시 신청했다 — 새 신청 자체가 반려를 읽었다는 뜻이다(50 설계서 4-3).
        requests.findFirstByCreatorIdOrderByRequestedAtDescIdDesc(creatorId)
                .filter(CreatorWithdrawalRequest::isUnacknowledgedRejection)
                .ifPresent(rejected -> rejected.acknowledgeResult(now));
        CreatorWithdrawalRequest saved = requests.save(CreatorWithdrawalRequest.request(creatorId, reason, now,
                KstDates.toKstDate(duePolicy.reviewDueAt(now))));
        history.byCreator(creatorId, CreatorAdminEventType.WITHDRAWAL_REQUESTED, reason,
                CreatorAdminHistoryRecorder.REF_WITHDRAWAL_REQUEST, saved.getId(), now);
        return saved;
    }

    /** 운영자 처리 전까지 인플루언서가 직접 취소한다 — 대기 중 제약도 함께 풀린다(열린 신청 행의 유무로 판정하므로). */
    @Transactional
    public void cancel(Long creatorId, Long requestId, LocalDateTime now) {
        CreatorWithdrawalRequest request = lockPending(creatorId, requestId);
        request.cancel(now);
        history.byCreator(creatorId, CreatorAdminEventType.WITHDRAWAL_CANCELED, null,
                CreatorAdminHistoryRecorder.REF_WITHDRAWAL_REQUEST, requestId, now);
    }

    /** 스튜디오 S8 반려 안내 [확인](50 설계서 4-5) — 표시 플래그만. 이미 확인했으면 그대로. */
    @Transactional
    public void acknowledgeRejection(Long creatorId, Long requestId, LocalDateTime now) {
        CreatorWithdrawalRequest request = requests.findForUpdate(requestId)
                .filter(r -> r.getCreatorId().equals(creatorId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_WITHDRAWAL_NOT_FOUND));
        if (!request.isRejected()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWAL_NOT_REJECTED);
        }
        request.acknowledgeResult(now);
    }

    /**
     * 승인(어드민 M2 · 53 설계서 4-4) — 순서가 곧 규칙이다: 잠금 → 신청 상태 → <b>조건 재검증</b>(미충족이면 전체 롤백 · 409) → 신청 승인 →
     * 열린 정지 종결 → 연결 일괄 종료 → 게시물 비공개(AF-16) → 사업자 · 정산 정보 분리 보관(AF-1) → 즉시 파기 → 스튜디오 자격 해지(소비자 계정 유지) → 이력. 알림 수신처는 파기 전에 읽는다.
     */
    @Transactional
    public Creator approve(Long creatorId, Long requestId, Long operatorId, String operatorName, LocalDateTime now) {
        Creator creator = sanctionService.lockCreator(creatorId);
        CreatorWithdrawalRequest request = lockPending(creatorId, requestId);
        if (creator.isWithdrawn()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWN);
        }
        CreatorWithdrawalEligibility.Result result = eligibility.evaluate(creatorId);
        result.requireEligible(". 반려로 처리해 주세요.");
        request.approve(operatorId, operatorName,
                (int) result.count(CreatorWithdrawalCondition.UNFINISHED_GROUP_BUYS),
                (int) result.count(CreatorWithdrawalCondition.UNFINISHED_CONTRACTS),
                (int) result.count(CreatorWithdrawalCondition.UNSETTLED), now);
        sanctionService.closeByWithdrawal(creatorId, now);

        // 기다리는 연결 요청은 기한 지남으로 끝낸다(61 설계서 6-7). 쌍은 아래에서 다른 열린 쌍과 함께 해제된다.
        proposalSendService.closeAllForWithdrawnCreator(creatorId, now);
        connectionRequestService.expireAllForWithdrawnCreator(creatorId, now);
        int ended = 0;
        for (Connection connection : queries.findOpenPairConnections(creatorId)) {
            connection.markDisconnected();
            threads.findByConnectionAndKind(connection, ThreadKind.CONNECTION).ifPresent(MessageThread::dormant);
            ended++;
        }
        if (ended > 0) {
            history.bySystem(creatorId, CreatorAdminEventType.CONNECTIONS_ENDED, "탈퇴 승인 · 연결 " + ended + "건 일괄 종료",
                    null, null, now);
        }

        String businessEmail = creator.getBusinessEmail();
        String showroomName = creator.getShowroomName();
        String profileImageUrl = creator.getProfileImageUrl();
        posts.hideAllOfWithdrawnCreator(creatorId);
        archiver.archiveCreator(creator, now);
        creator.purgeOnWithdrawal(operatorId, now);
        // 승인된 신청서에도 실명 · 연락처 · 업무 이메일이 남아 있다.
        applications.findByUser_IdOrderByCreatedAtAscIdAsc(creator.getUser().getId()).stream()
                .filter(a -> a.getStatus() == showroomz.domain.member.creator.type.CreatorApplicationStatus.APPROVED
                        && !a.isPersonalDataPurged())
                .forEach(a -> a.purgePersonalData(null, now));
        // 스튜디오 자격만 해지 — 소비자 계정(users.status)은 그대로다(§51-5). 쇼룸 노출 · 스튜디오 로그인이 이 값과 creator.status 를 본다.
        if (creator.getUser().getRoleType() == RoleType.CREATOR) {
            creator.getUser().updateRoleType(RoleType.USER);
        }
        history.byOperator(creatorId, CreatorAdminEventType.WITHDRAWAL_APPROVED, operatorId, operatorName,
                request.getReasonText(), CreatorAdminHistoryRecorder.REF_WITHDRAWAL_REQUEST, requestId, now);
        AfterCommit.run(() -> notifier.withdrawalApproved(MemberType.CREATOR, creatorId, businessEmail, showroomName,
                now));
        if (profileImageUrl != null) {
            AfterCommit.run(() -> fileRemover.removeAll(java.util.List.of(profileImageUrl)));
        }
        log.info("인플루언서 탈퇴 승인 - creatorId: {}, requestId: {}, connectionsEnded: {}", creatorId, requestId, ended);
        return creator;
    }

    /** 반려(어드민 M3) — 신청만 종결한다. 회원 상태는 원래 활성(또는 정지) 그대로다(§51-0). 인플루언서는 즉시 재신청할 수 있다(새 행). */
    @Transactional
    public Creator reject(Long creatorId, Long requestId, CreatorWithdrawalRejectReason reason, String note,
                          Long operatorId, String operatorName, LocalDateTime now) {
        String normalized = MemberSanctionRules.requireDetail(reason, note,
                ErrorCode.CREATOR_WITHDRAWAL_REJECT_DETAIL_REQUIRED);
        Creator creator = sanctionService.lockCreator(creatorId);
        CreatorWithdrawalRequest request = lockPending(creatorId, requestId);
        request.reject(reason, normalized, operatorId, operatorName, now);
        history.byOperator(creatorId, CreatorAdminEventType.WITHDRAWAL_REJECTED, operatorId, operatorName,
                MemberSanctionRules.reasonText(reason, normalized), CreatorAdminHistoryRecorder.REF_WITHDRAWAL_REQUEST,
                requestId, now);
        String reasonLabel = reason.getLabel();
        String businessEmail = creator.getBusinessEmail();
        String showroomName = creator.getShowroomName();
        AfterCommit.run(() -> notifier.withdrawalRejected(MemberType.CREATOR, creatorId, businessEmail, showroomName,
                reasonLabel, normalized, now));
        threadEvents.publishOperator(creatorId, ThreadEventCode.WITHDRAWAL_REJECTED, requestId, String.valueOf(requestId));
        return creator;
    }

    private CreatorWithdrawalRequest lockPending(Long creatorId, Long requestId) {
        CreatorWithdrawalRequest request = requests.findForUpdate(requestId)
                .filter(r -> r.getCreatorId().equals(creatorId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_WITHDRAWAL_NOT_FOUND));
        if (!request.isPending()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWAL_NOT_PENDING);
        }
        return request;
    }
}
