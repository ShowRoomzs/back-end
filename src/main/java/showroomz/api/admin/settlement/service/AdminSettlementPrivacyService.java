package showroomz.api.admin.settlement.service;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminPrivacySessions;
import showroomz.api.admin.common.AdminPrivilege;
import showroomz.domain.member.creator.type.CreatorPrivacyAccessReason;
import showroomz.domain.settlement.entity.SettlementPrivacyAccessLog;
import showroomz.domain.settlement.repository.SettlementPrivacyAccessLogRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

/** 정산 상세 계좌번호 [마스킹 해제] · [지금 잠금](AF-2) — 회원 상세의 해제와 같은 규칙(정형 사유 · 10분 고정 · 운영자 1명). */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminSettlementPrivacyService {

    private final SettlementPrivacyAccessLogRepository logs;
    private final SettlementRepository settlements;
    private final AdminPrivacySessions sessions;
    private final AdminPrivilege privilege;

    public void unmask(Long settlementId, Long operatorId, CreatorPrivacyAccessReason reason) {
        requireSettlement(settlementId);
        if (!privilege.canUnmaskPrivacy(operatorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        LocalDateTime now = LocalDateTime.now();
        if (latest(settlementId, operatorId, now) == null) {
            logs.save(SettlementPrivacyAccessLog.open(settlementId, operatorId, reason, now));
        }
    }

    /** 이 운영자의 유효 세션을 닫는다. 없어도 성공(멱등). */
    public void lock(Long settlementId, Long operatorId) {
        requireSettlement(settlementId);
        LocalDateTime now = LocalDateTime.now();
        SettlementPrivacyAccessLog active = latest(settlementId, operatorId, now);
        if (active != null) {
            active.lock(now);
        }
    }

    @Transactional(readOnly = true)
    public AdminPrivacySessions.View view(Long settlementId, Long operatorId) {
        LocalDateTime now = LocalDateTime.now();
        return sessions.view(latest(settlementId, operatorId, now), false, operatorId, now);
    }

    private SettlementPrivacyAccessLog latest(Long settlementId, Long operatorId, LocalDateTime now) {
        return logs.findFirstBySettlementIdAndOperatorIdOrderByAccessedAtDescIdDesc(settlementId, operatorId)
                .filter(log -> log.isActive(now)).orElse(null);
    }

    private void requireSettlement(Long settlementId) {
        if (!settlements.existsById(settlementId)) {
            throw new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND);
        }
    }
}
