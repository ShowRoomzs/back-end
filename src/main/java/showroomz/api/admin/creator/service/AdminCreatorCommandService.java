package showroomz.api.admin.creator.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.creator.dto.AdminCreatorDto.Detail;
import showroomz.api.admin.creator.dto.AdminCreatorDto.RejectTaxTypeRequest;
import showroomz.api.admin.creator.dto.AdminCreatorDto.RejectWithdrawalRequest;
import showroomz.api.admin.creator.dto.AdminCreatorDto.ReleaseRequest;
import showroomz.api.admin.creator.dto.AdminCreatorDto.SuspendRequest;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.common.service.MemberNotifier;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.service.CreatorAdminHistoryRecorder;
import showroomz.domain.member.creator.service.CreatorSanctionService;
import showroomz.domain.member.creator.type.CreatorAdminEventType;
import showroomz.domain.member.creator.type.CreatorTaxTypeStatus;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.domain.member.creator.service.CreatorWithdrawalService;

import java.time.LocalDateTime;

/**
 * 어드민 인플루언서 조치 4종(§51 · 53 설계서 3-9 · 3-10 · 4절) — 정지 · 해제 · 탈퇴 승인 · 반려. 운영자 이름을 확인해(ADMIN 이 아니면
 * 401) 도메인 서비스({@link CreatorSanctionService} · {@link CreatorWithdrawalService})에 넘기고, 같은 트랜잭션에서 갱신된 상세 전체를
 * 조립한다. 규칙 · 순서 · 카드 · 알림은 도메인 서비스가 든다 — 브랜드 {@code AdminBrandCommandService}와 같은 계층 구조다(정합 계획서 R1-6).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminCreatorCommandService {

    private final CreatorSanctionService sanctionService;
    private final CreatorWithdrawalService withdrawalService;
    private final AdminCreatorQueryService queryService;
    private final AdminOperatorResolver operators;
    private final CreatorRepository creatorRepository;
    private final CreatorAdminHistoryRecorder histories;
    private final MemberNotifier notifier;

    public Detail suspend(Long creatorId, Long operatorId, SuspendRequest request) {
        String operatorName = operators.operatorName(operatorId);
        LocalDateTime now = LocalDateTime.now();
        sanctionService.suspend(creatorId, request.reason(), request.reasonDetail(), request.endsOn(), operatorId,
                operatorName, now);
        return queryService.assemble(queryService.load(creatorId), operatorId, now);
    }

    public Detail release(Long creatorId, Long operatorId, ReleaseRequest request) {
        String operatorName = operators.operatorName(operatorId);
        LocalDateTime now = LocalDateTime.now();
        sanctionService.release(creatorId, request == null ? null : request.reason(),
                request == null ? null : request.note(), operatorId, operatorName, now);
        return queryService.assemble(queryService.load(creatorId), operatorId, now);
    }

    public Detail approveWithdrawal(Long creatorId, Long requestId, Long operatorId) {
        String operatorName = operators.operatorName(operatorId);
        LocalDateTime now = LocalDateTime.now();
        Creator creator = withdrawalService.approve(creatorId, requestId, operatorId, operatorName, now);
        return queryService.assemble(creator, operatorId, now);
    }

    /** 온보딩 과세유형 확인(12-10 2-1) — 운영팀이 홈택스로 확인했다. {@code PENDING} 만. */
    public Detail verifyTaxType(Long creatorId, Long operatorId) {
        String operatorName = operators.operatorName(operatorId);
        LocalDateTime now = LocalDateTime.now();
        Creator creator = pendingTaxTypeCreator(creatorId);
        creator.verifyTaxType(now);
        String label = creator.getTaxType().getDescription();
        histories.byOperator(creatorId, CreatorAdminEventType.TAX_TYPE_VERIFIED, operatorId, operatorName, label, null, null, now);
        AfterCommit.run(() -> notifier.taxTypeVerified(creatorId, label));
        return queryService.assemble(creator, operatorId, now);
    }

    /** 온보딩 과세유형 반려(12-10 2-1 · 사유 필수) — 값은 남기고, 인플루언서가 과세유형 변경 요청으로 고친다. */
    public Detail rejectTaxType(Long creatorId, Long operatorId, RejectTaxTypeRequest body) {
        String operatorName = operators.operatorName(operatorId);
        LocalDateTime now = LocalDateTime.now();
        Creator creator = pendingTaxTypeCreator(creatorId);
        String note = body.note().strip();
        creator.rejectTaxType(note);
        histories.byOperator(creatorId, CreatorAdminEventType.TAX_TYPE_REJECTED, operatorId, operatorName,
                creator.getTaxType().getDescription() + " · " + note, null, null, now);
        AfterCommit.run(() -> notifier.taxTypeRejected(creatorId, note));
        return queryService.assemble(creator, operatorId, now);
    }

    private Creator pendingTaxTypeCreator(Long creatorId) {
        Creator creator = creatorRepository.findForUpdate(creatorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
        if (creator.isWithdrawn()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWN);
        }
        if (creator.getTaxType() == null || creator.getTaxTypeStatus() != CreatorTaxTypeStatus.PENDING) {
            throw new BusinessException(ErrorCode.CREATOR_TAX_TYPE_NOT_PENDING);
        }
        return creator;
    }

    public Detail rejectWithdrawal(Long creatorId, Long requestId, Long operatorId, RejectWithdrawalRequest body) {
        String operatorName = operators.operatorName(operatorId);
        LocalDateTime now = LocalDateTime.now();
        Creator creator = withdrawalService.reject(creatorId, requestId, body.reason(), body.note(), operatorId,
                operatorName, now);
        return queryService.assemble(creator, operatorId, now);
    }
}
