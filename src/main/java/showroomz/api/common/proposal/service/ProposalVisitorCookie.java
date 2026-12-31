package showroomz.api.common.proposal.service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import showroomz.domain.proposal.service.ProposalLinkVisitors;
import showroomz.global.config.properties.ProposalProperties;

import java.time.Duration;

/**
 * 제안 링크를 연 브라우저를 구분하는 쿠키(69 계획 3-6) — 서버가 만든 임의 값뿐이다(httpOnly). FE 는 링크 화면의 요청에
 * {@code credentials: 'include'} 를 넣어야 한다.
 */
@Component
@RequiredArgsConstructor
public class ProposalVisitorCookie {

    private static final int MAX_LENGTH = 100;

    private final ProposalProperties properties;

    /** 없으면 null. */
    public String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            String value = cookie.getValue();
            if (properties.getVisitorCookie().getName().equals(cookie.getName()) && value != null && !value.isBlank()
                    && value.length() <= MAX_LENGTH) {
                return value;
            }
        }
        return null;
    }

    /** 있으면 그 값, 없으면 만들어 응답에 싣는다. */
    public String readOrIssue(HttpServletRequest request, HttpServletResponse response) {
        String existing = read(request);
        if (existing != null) {
            return existing;
        }
        ProposalProperties.VisitorCookie config = properties.getVisitorCookie();
        String token = ProposalLinkVisitors.newToken();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(config.getName(), token)
                .httpOnly(true).secure(config.isSecure()).sameSite(config.getSameSite()).path(config.getPath())
                .maxAge(Duration.ofDays(config.getMaxAgeDays())).build().toString());
        return token;
    }
}
