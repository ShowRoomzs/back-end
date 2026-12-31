package showroomz.api.admin.common;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import showroomz.domain.member.common.entity.WithdrawnMemberArchive;

@Schema(description = "탈퇴 회원의 사업자 · 정산 정보 분리 보관(AF-1) — 값은 내리지 않는다. 탈퇴 전이면 null")
public record AdminMemberRetention(
        @Schema(description = "분리 보관 중 — true 면 사업자 · 정산 칸에 「분리 보관」, false 면 「— 파기됨」") boolean archived,
        @Schema(description = "보관 기한(탈퇴 승인일 + 5년) — 보관 중일 때만", example = "2031-12-30") LocalDate keepUntil) {

    public static AdminMemberRetention of(WithdrawnMemberArchive archive) {
        boolean kept = archive != null && archive.isKept();
        return new AdminMemberRetention(kept, kept ? archive.getPurgeDueDate() : null);
    }
}
