package showroomz.api.seller.auth.service;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.auth.token.AuthToken;
import showroomz.api.app.auth.token.AuthTokenProvider;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.global.utils.HeaderUtil;

import java.util.Set;
import java.util.function.Supplier;

/**
 * {@code /v1/seller/images} 접근 판정 — 로그인한 ADMIN · SELLER · CREATOR 에 더해, 온보딩 중인 브랜드의 registerToken 도
 * 통과시킨다(1226 AK-20). registerToken 은 role 클레임이 없어 인증 정보가 비어 있으므로 여기서 토큰을 직접 읽는다.
 * 이때 올릴 수 있는 유형을 MARKET 으로 좁히는 것은 {@code SellerImageController} 다.
 */
@Component
@RequiredArgsConstructor
public class SellerImageUploadAuthorization implements AuthorizationManager<RequestAuthorizationContext> {

    private static final Set<String> ROLES =
            Set.of(RoleType.ADMIN.getCode(), RoleType.SELLER.getCode(), RoleType.CREATOR.getCode());

    private final AuthTokenProvider tokenProvider;
    private final SellerRepository sellerRepository;

    @Override
    public AuthorizationDecision check(Supplier<Authentication> authentication, RequestAuthorizationContext context) {
        return new AuthorizationDecision(hasRole(authentication.get())
                || isOnboardingSeller(HeaderUtil.getAccessToken(context.getRequest())));
    }

    /** 로그인 권한으로 들어온 요청인가 — 아니면 registerToken 이다. */
    public static boolean hasRole(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ROLES.contains(authority.getAuthority()));
    }

    private boolean isOnboardingSeller(String tokenValue) {
        if (tokenValue == null || tokenValue.isEmpty()) {
            return false;
        }
        AuthToken token = tokenProvider.convertAuthToken(tokenValue);
        if (!token.validate()) {
            return false;
        }
        Claims claims = token.getTokenClaims();
        // role 이 있는 토큰(소비자 등)은 위의 권한 판정으로만 본다. 온보딩을 마치면 registerToken 도 통하지 않는다.
        if (claims == null || claims.get("role") != null) {
            return false;
        }
        return sellerRepository.findByEmail(claims.getSubject())
                .filter(seller -> seller.getStatus() == SellerStatus.APPROVED && seller.getRoleType() == RoleType.SELLER)
                .filter(seller -> Boolean.TRUE.equals(seller.getIsNewMember()))
                .isPresent();
    }
}
