package showroomz.api.seller.auth.DTO;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;

/** 비밀번호 다시 확인(68 계획 3-3 · AI-32 ② · AI-35). */
public final class SellerPasswordConfirmDto {

    private SellerPasswordConfirmDto() {
    }

    @Schema(name = "SellerPasswordConfirmRequest")
    public record Request(@Schema(description = "로그인 비밀번호", example = "password123!") @NotBlank String password) {
    }

    @Schema(name = "SellerPasswordConfirmResponse")
    public record Response(
            @Schema(description = "확인 토큰 — 주민등록번호가 든 파일을 받을 때 `X-Password-Confirm-Token` 헤더로 보낸다. 5분 동안 쓸 수 있고, "
                    + "다시 확인하면 앞의 토큰은 못 쓴다") String token,
            @Schema(description = "토큰이 끝나는 시각(UTC)") LocalDateTime expiresAt) {
    }
}
