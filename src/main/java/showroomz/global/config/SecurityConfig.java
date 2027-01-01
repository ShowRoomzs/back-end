package showroomz.global.config;

import showroomz.api.seller.auth.service.SellerImageUploadAuthorization;
import lombok.RequiredArgsConstructor;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.auth.exception.RestAuthenticationEntryPoint;
import showroomz.api.app.auth.filter.TokenAuthenticationFilter;
import showroomz.api.app.auth.handler.TokenAccessDeniedHandler;
import showroomz.api.app.auth.service.CustomUserDetailsService;
import showroomz.api.app.auth.token.AuthTokenProvider;
import showroomz.global.config.properties.CorsProperties;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

import java.util.Arrays;
import java.util.List;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final CorsProperties corsProperties;
    private final AuthTokenProvider tokenProvider;
    private final CustomUserDetailsService userDetailsService;
    private final TokenAccessDeniedHandler tokenAccessDeniedHandler;
    private final SellerImageUploadAuthorization sellerImageUploadAuthorization;
    
    private static final String[] AUTH_WHITELIST = {
            "/", "/error",  // 기본
            "/v1/webhooks/portone",     // 포트원 웹훅 — 서명 검증이 인증을 대신한다(결제 계획서 5-7 · 6-3)
            "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/api-docs/**", // Swagger

            //auth 관련
            "/v1/user/auth/social/login",
            "/v1/user/auth/social/signup",
            // 본인인증 시작 · 완료(57 설계서 6-2) — 가입 중(GUEST) 은 role 없는 registerToken 이라 필터가 인증을 채우지 않는다.
            // 컨트롤러가 register() 와 같은 식으로 토큰을 직접 검증한다. 토큰 없으면 401.
            "/v1/user/identity-verifications", "/v1/user/identity-verifications/*/complete",
            "/v1/user/auth/refresh",
            "/v1/user/auth/local/signup", "/v1/user/auth/local/login",
            "/v1/creator/auth/social/login",
            "/v1/creator/auth/complete-registration",
            "/v1/creator/auth/registration-info",
            "/v1/creator/auth/check-showroom-name",
            "/v1/seller/auth/signup", "/v1/seller/auth/login",
            "/v1/seller/auth/complete-registration",
            "/v1/seller/auth/refresh",
            "/v1/admin/auth/login",
            "/v1/admin/auth/refresh",

            // 중복 확인 (인증 불필요)
            "/v1/seller/auth/check-email",
            "/v1/seller/auth/check-business-registration-number",
            "/v1/user/check-nickname",
            "/v1/seller/markets/check-name",

            // 공용 공개 이미지 업로드 (비로그인, type whitelist)
            "/v1/common/images",

            // 공용 상품 목록 조회 (비회원 허용)
            "/v1/common/products",
            "/v1/common/products/**",

            // 공용 카테고리 조회 (비회원 허용)
            "/v1/common/categories/**",

            // 공용 필터 조회 (비회원 허용)
            "/v1/common/filters/**",

            // 공용 API 전체 허용
            "/v1/common/**",

            // 쇼룸 조회 API (구 샵 조회 API) — 소비자에게 조회되는 것은 마켓이 아니라 쇼룸뿐이다.
            // 상세는 ID를 숫자로 못 박는다. `{showroomId}`로 두면 로그인이 필요한
            // `/v1/user/showrooms/following`까지 함께 열려 버린다.
            "/v1/user/showrooms",
            "/v1/user/showrooms/{showroomId:[0-9]+}",
            // 쇼룸 링크(/@핸들) 착지 — SNS 링크로 비로그인이 들어오는 첫 화면이다.
            "/v1/user/showrooms/by-address/*",

            // 검색 자동완성 (비로그인 허용)
            "/v1/user/search/autocomplete",

            // C14 쇼룸 검색 — 최근 검색만 로그인이 필요하고, 검색 자체와 추천 목록은 비로그인도 볼 수 있다.
            "/v1/user/search/showrooms",
            "/v1/user/search/showrooms/active",

            // FAQ 조회 API
            "/v1/user/faqs",

            // 쇼룸 게시글 조회 API — 실제 경로는 `showrooms`(복수)다. 단수로 적혀 있던 동안
            // 비로그인 열람이 조용히 막혀 있었다(C4 §비로그인 — 열람은 자유, 팔로우·♥만 로그인).
            "/v1/user/showrooms/*/posts", "/v1/user/showrooms/posts/*",

            // 전체 피드 — C1 추천과 같은 규칙이라 같은 조건으로 연다(공구 게시물 설계 5-1).
            "/v1/user/showrooms/posts",

            // C4 「진행 중인 공구」 고정 섹션 — C4는 SNS 링크로 비로그인이 착지하는 화면이다(공구 게시물 설계 5-3).
            "/v1/user/showrooms/*/group-buy-posts",

            // 쇼룸 방문 기록 (§22-4) — 비로그인 방문도 쇼룸 도달 지표에 포함되므로 인증을 요구하지 않는다.
            // 토큰이 실려 오면 필터가 인증을 채워 주므로, 로그인 방문은 사용자 기준으로 집계된다.
            "/v1/user/showrooms/*/visits",

            // 게시물 노출 적재 (§24-7) — 방문 기록과 같은 이유로 비로그인 조회도 노출에 포함된다.
            // 로그인 조회만 연령·성별 표본이 되고, 비로그인은 "미확인"으로 분류된다.
            "/v1/user/posts/impressions",

            // 상품 상세 조회 적재 (49 성과 관리 원천) — 노출 적재와 같은 이유로 비로그인 조회도 포함된다.
            "/v1/user/products/*/views",

            // C1 추천·발견 피드 — 비로그인도 본다. 팔로우가 없는 상태에서 앱이 그리는 첫 화면이라
            // 로그인을 요구하면 볼 것이 없는 화면만 남는다. 팔로잉 피드(`/feed/following`)는
            // 정의상 내 팔로우 목록이라 그대로 로그인이 필요하다.
            "/v1/user/feed/recommended",

            // 신고 사유 목록 (C4 ⋯ 시트) — 사유 문구는 운영정책일 뿐 개인화된 값이 아니라 누가 물어도
            // 답이 같다. 시트를 열어 사유를 고르는 데까지는 토큰이 필요 없고, 실제 접수
            // (`POST /v1/user/posts/{postId}/reports`)에서만 로그인을 요구한다.
            "/v1/user/posts/report-reasons",
    };
    /*
     * SecurityFilterChain 설정 (Spring Security 3.x 최신 방식)
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .csrf(AbstractHttpConfigurer::disable) // 람다식 간소화
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(new RestAuthenticationEntryPoint())
                .accessDeniedHandler(tokenAccessDeniedHandler)
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(CorsUtils::isPreFlightRequest).permitAll()
                .requestMatchers(AUTH_WHITELIST).permitAll()

                // ADMIN 전용
                .requestMatchers("/v1/admin/**").hasAnyAuthority(RoleType.ADMIN.getCode())
                // 테스트용 상태 강제 전이 — 운영에도 함께 떠 있어 관리자만 부를 수 있다.
                .requestMatchers("/test/**").hasAnyAuthority(RoleType.ADMIN.getCode())

                // SELLER auth - logout, withdraw는 ADMIN과 SELLER, CREATOR 모두 접근 가능
                .requestMatchers("/v1/seller/auth/logout", "/v1/seller/auth/withdraw")
                    .hasAnyAuthority(RoleType.ADMIN.getCode(), RoleType.SELLER.getCode(), RoleType.CREATOR.getCode())

                // 이미지 업로드 — 위 세 권한 + 온보딩 중인 브랜드의 registerToken(1226 AK-20)
                .requestMatchers("/v1/seller/images").access(sellerImageUploadAuthorization)

                // 파트너센터 주문 관리 — 브랜드(SELLER)만. CREATOR 를 통과시키면 판매자 조회에서 404 SELLER_NOT_FOUND 로
                // 떨어져 권한 오류가 「존재하지 않음」으로 포장된다(34 설계서 4-4의 404 는 존재 비노출 용도다).
                .requestMatchers("/v1/seller/orders/**").hasAnyAuthority(RoleType.SELLER.getCode())
                // 파트너센터 반품·교환 관리 — 주문 관리와 같은 이유로 브랜드(SELLER)만(35 설계서 4절).
                .requestMatchers("/v1/seller/claims/**").hasAnyAuthority(RoleType.SELLER.getCode())

                // SELLER 권한
                .requestMatchers("/v1/seller/**").hasAnyAuthority(RoleType.SELLER.getCode(), RoleType.CREATOR.getCode())

                // 크리에이터 권한 신청 (로그인한 일반 유저)
                .requestMatchers("/v1/creator/application").hasAnyAuthority(RoleType.USER.getCode())

                // CREATOR 권한
                .requestMatchers("/v1/creator/**").hasAnyAuthority(RoleType.CREATOR.getCode())

                // USER 권한
                .requestMatchers("/v1/user/**").hasAnyAuthority(RoleType.USER.getCode(), RoleType.CREATOR.getCode())
                
                .anyRequest().authenticated()
            );

        http.addFilterBefore(tokenAuthenticationFilter(), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
    /*
     * AuthenticationManager 설정
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    /*
     * AuthenticationProvider 설정
     */
    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    /*
     * security 설정 시, 사용할 인코더 설정
     */
    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /*
     * 토큰 필터 설정
     */
    @Bean
    public TokenAuthenticationFilter tokenAuthenticationFilter() {
        return new TokenAuthenticationFilter(tokenProvider);
    }

    /*
     * Cors 설정
     */
    /*
     * ✅ CORS 설정 소스 (Spring Security용)
     */
    @Bean
    public UrlBasedCorsConfigurationSource corsConfigurationSource() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        CorsConfiguration config = new CorsConfiguration();

        config.setAllowedHeaders(Arrays.asList(corsProperties.getAllowedHeaders().split(",")));
        config.setAllowedMethods(Arrays.asList(corsProperties.getAllowedMethods().split(",")));
        config.setAllowedOrigins(Arrays.asList(corsProperties.getAllowedOrigins().split(",")));
        // 엑셀 다운로드(발주서·송장 양식·재발송목록)의 서버 파일명 — 노출하지 않으면 브라우저가 이 헤더를 읽지 못한다.
        config.setExposedHeaders(List.of(HttpHeaders.CONTENT_DISPOSITION));
        config.setAllowCredentials(true);
        config.setMaxAge(corsProperties.getMaxAge());

        source.registerCorsConfiguration("/**", config);
        return source;
    }

}
