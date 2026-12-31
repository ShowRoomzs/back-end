package showroomz.api.app.terms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.type.TermsContentFormat;

import java.time.LocalDate;

/** 시행 예정 버전(68 계획 · AJ-10) — 개정 알림을 누르면 바뀔 본문을 미리 읽게 한다. 동의 기록은 여전히 시행 중 버전 기준이다. */
@Schema(description = "시행 예정 버전 — 개정 알림에서 연다")
public record UpcomingTermsResponse(
        @Schema(description = "문서 ID", example = "3") Long documentId,
        @Schema(description = "문서명", example = "소비자 이용약관") String name,
        @Schema(description = "바뀔 버전", example = "v2.0") String version,
        @Schema(description = "시행일", example = "2027-02-01") LocalDate effectiveDate,
        @Schema(description = "개정 사유 — 소비자 이용약관 · 서비스 운영정책만 · 없으면 null", nullable = true,
                example = "공동구매 취소 기준을 바꿨어요.") String revisionReason,
        @Schema(description = "지금 시행 중인 버전 — 비교용 · 없으면 null", nullable = true, example = "v1.0") String currentVersion,
        @Schema(description = "본문") String content,
        @Schema(description = "본문 형식", example = "HTML") TermsContentFormat contentFormat,
        @Schema(description = "지금 시행 중인 버전과 바뀐 곳(AJ-42) — 시행 중 버전이 없으면 null", nullable = true)
        showroomz.domain.terms.vo.TermsChanges changes) {

    public static UpcomingTermsResponse of(TermsVersion upcoming, TermsVersion current,
                                           showroomz.domain.terms.vo.TermsChanges changes) {
        return new UpcomingTermsResponse(upcoming.getDocument().getId(), upcoming.getDocument().getName(),
                upcoming.getDisplayVersion(), upcoming.getEffectiveDate(), upcoming.getRevisionReason(),
                current == null ? null : current.getDisplayVersion(), upcoming.getContent(), upcoming.getContentFormat(), changes);
    }
}
