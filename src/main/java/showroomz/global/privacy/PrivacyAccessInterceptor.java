package showroomz.global.privacy;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.global.utils.ClientUtils;

/**
 * 개인정보 접근 기록(AF-42) — {@link PrivacyAccess} 가 붙은 컨트롤러의 성공한 요청마다 한 줄. 기록에 실패해도 응답은 이미 나갔으므로 오류 로그만
 * 남긴다(기록 누락은 로그 알림으로 잡는다).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PrivacyAccessInterceptor implements HandlerInterceptor {

    private final AdminPrivacyAccessLogRepository repository;

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (ex != null || response.getStatus() >= 400 || !(handler instanceof HandlerMethod method)) {
            return;
        }
        PrivacyAccess access = PrivacyAccessTargets.find(method.getReturnType());
        if (access == null) {
            return;
        }
        try {
            String ids = targetIds(request, access);
            if (ids.isEmpty() && !access.always()) {
                return;
            }
            Long operatorId = operatorId();
            if (operatorId == null) {
                return;
            }
            repository.save(AdminPrivacyAccessLog.of(operatorId, LocalDateTime.now(), ClientUtils.getRemoteIP(request),
                    action(request), access.value(), ids.isEmpty() ? null : ids, request.getMethod(), request.getRequestURI()));
        } catch (RuntimeException e) {
            log.error("개인정보 접근 기록 실패 - {} {}", request.getMethod(), request.getRequestURI(), e);
        }
    }

    private static PrivacyAction action(HttpServletRequest request) {
        if (request.getAttribute(PrivacyAccessTargets.FILE) != null) {
            return PrivacyAction.DOWNLOAD;
        }
        return HttpMethod.GET.matches(request.getMethod()) ? PrivacyAction.VIEW : PrivacyAction.UPDATE;
    }

    @SuppressWarnings("unchecked")
    private static String targetIds(HttpServletRequest request, PrivacyAccess access) {
        Map<String, String> path = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (path != null && !path.isEmpty()) {
            // 하위주문처럼 다른 이름의 id 만 있는 경로는 그 값을 적는다 — 무엇인지는 요청 경로가 말한다.
            return path.containsKey(access.id()) ? path.get(access.id()) : path.values().iterator().next();
        }
        Object ids = request.getAttribute(PrivacyAccessTargets.LIST_IDS);
        return ids == null ? "" : ids.toString();
    }

    private static Long operatorId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal
                ? principal.getUserId() : null;
    }
}
