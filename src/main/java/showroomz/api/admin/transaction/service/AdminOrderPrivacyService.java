package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminPrivacySessions;
import showroomz.api.admin.common.AdminPrivilege;
import showroomz.domain.member.user.type.UserPrivacyAccessReason;
import showroomz.domain.order.entity.OrderPrivacyAccessLog;
import showroomz.domain.order.repository.OrderPrivacyAccessLogRepository;
import showroomz.domain.order.repository.OrderRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/** 주문 상세 받는 사람 정보 [마스킹 해제] · [지금 잠금](68 계획 · AH-21 ④) — 소비자 상세의 해제와 같은 규칙(정형 사유 · 10분 고정 · 운영자 1명). */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminOrderPrivacyService {

    private final OrderPrivacyAccessLogRepository logs;
    private final OrderRepository orders;
    private final AdminPrivacySessions sessions;
    private final AdminPrivilege privilege;

    public void unmask(Long orderId, Long operatorId, UserPrivacyAccessReason reason) {
        requireOrder(orderId);
        if (!privilege.canUnmaskPrivacy(operatorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        LocalDateTime now = LocalDateTime.now();
        if (active(orderId, operatorId, now) == null) {
            logs.save(OrderPrivacyAccessLog.open(orderId, operatorId, reason, now));
        }
    }

    /** 이 운영자의 유효 세션을 닫는다. 없어도 성공(멱등). */
    public void lock(Long orderId, Long operatorId) {
        requireOrder(orderId);
        LocalDateTime now = LocalDateTime.now();
        OrderPrivacyAccessLog active = active(orderId, operatorId, now);
        if (active != null) {
            active.lock(now);
        }
    }

    @Transactional(readOnly = true)
    public AdminPrivacySessions.View view(Long orderId, Long operatorId) {
        LocalDateTime now = LocalDateTime.now();
        return sessions.view(active(orderId, operatorId, now), false, operatorId, now);
    }

    private OrderPrivacyAccessLog active(Long orderId, Long operatorId, LocalDateTime now) {
        return operatorId == null ? null : logs.findFirstByOrderIdAndOperatorIdOrderByAccessedAtDescIdDesc(orderId, operatorId)
                .filter(log -> log.isActive(now)).orElse(null);
    }

    private void requireOrder(Long orderId) {
        if (orders.findById(orderId).filter(order -> order.getPaidAt() != null).isEmpty()) {
            throw new BusinessException(ErrorCode.ORDER_NOT_FOUND);
        }
    }
}
