package showroomz.api.app.auth.DTO;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TokenResponse {
    private String tokenType = "Bearer";
    private String accessToken;
    private String refreshToken;
    private Long accessTokenExpiresIn;
    private Long refreshTokenExpiresIn;
    private Boolean isNewMember;
    private String registerToken; // 신규 회원(GUEST)일 때만 제공 — 소비자 5분 · 브랜드와 인플루언서 온보딩 30분 유효(1226 AK-20)
    @Schema(description = "가입할 때 적은 브랜드명 — 브랜드 승인 뒤 첫 로그인(registerToken 응답)에서만", example = "코코브라운", nullable = true)
    private String brandName;
    private String role; // 권한 정보 (예: "SELLER", "CREATOR", "ADMIN", "GUEST", "USER")

    @Schema(description = "크리에이터 로그인 시 크리에이터 권한이 아닌 경우의 사유 코드 (예: ACCOUNT_ROLE_MISMATCH, ACCOUNT_REJECTED)")
    private String code;

    @Schema(description = "크리에이터 로그인 시 크리에이터 권한이 아닌 경우의 사유 메시지")
    private String message;

    @Schema(description = "크리에이터 신청 반려 사유 유형 (반려 계정 로그인 시)", example = "SUSPECTED_FAKE_FOLLOWERS")
    private String rejectReasonType;

    @Schema(description = "**폐지** — 상세 사유는 내부 기록이라 내리지 않는다(1021 기-36). 항상 null", nullable = true, deprecated = true)
    private String rejectReasonDetail;

    @Schema(description = "크리에이터 신청 반려 사유 — 신청자 통지 라벨(반려 계정 로그인 시 · 화면 표시는 이 값). "
            + "「허위 팔로워 의심」은 「채널 운영 기준 미충족」으로, 「기타」는 운영자가 신청자에게 보내려고 적은 글로 내린다", example = "채널 운영 기준 미충족")
    private String rejectReasonLabel;

    @Schema(description = "크리에이터 신청 반려일시 (반려 계정 로그인 시)")
    private LocalDateTime rejectedAt;

    // 기존 회원용 생성자
    public TokenResponse(String accessToken, String refreshToken, long accessTokenExpiresIn, long refreshTokenExpiresIn, boolean isNewMember, String role) {
        this.tokenType = "Bearer";
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.accessTokenExpiresIn = accessTokenExpiresIn;
        this.refreshTokenExpiresIn = refreshTokenExpiresIn;
        this.isNewMember = isNewMember;
        this.registerToken = null;
        this.role = role;
    }

    // 신규 회원용 생성자
    public TokenResponse(String registerToken) {
        this(registerToken, "GUEST");
    }

    // 신규 회원용 생성자 (권한 지정)
    public TokenResponse(String registerToken, String role) {
        this.isNewMember = true;
        this.registerToken = registerToken;
        this.tokenType = null;
        this.accessToken = null;
        this.refreshToken = null;
        this.accessTokenExpiresIn = null;
        this.refreshTokenExpiresIn = null;
        this.role = role;
    }
}