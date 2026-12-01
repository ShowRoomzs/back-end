package showroomz.api.admin.me.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 운영자 내 정보(어-16) — 탑바 이름 · 권한 표시. 운영자 권한은 지금 ADMIN 하나다(세부 권한 체계 없음). */
@Schema(description = "운영자 내 정보")
public record AdminMeResponse(
        @Schema(description = "운영자 id(seller 행)", example = "1") Long adminId,
        @Schema(description = "이름 — 처리자 표기(suspendedByName · verifiedByName 등)와 같은 값. 비어 있으면 「운영자」", example = "김운영")
        String name,
        @Schema(description = "로그인 이메일", example = "ops@showroomz.co.kr") String email,
        @Schema(description = "권한 코드 — ADMIN", example = "ADMIN") String role,
        @Schema(description = "권한 이름", example = "관리자 권한") String roleLabel) {
}
