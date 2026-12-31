package showroomz.api.app.terms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.type.TermsContentFormat;

import java.time.LocalDate;

/** 지난 개인정보 처리방침(68 계획 · AJ-43 · 처리방침 13장 ②). 목록에는 본문을 싣지 않는다. */
public final class PastPrivacyPolicyResponse {

    private PastPrivacyPolicyResponse() {
    }

    @Schema(name = "PastPrivacyPolicyItem", description = "지난 개인정보 처리방침 한 줄")
    public record Item(
            @Schema(description = "버전 ID — 본문 조회에 쓴다", example = "11") Long versionId,
            @Schema(example = "v1.0") String version,
            @Schema(description = "시행한 날", example = "2026-12-13") LocalDate effectiveFrom,
            @Schema(description = "마지막 시행일 — 다음 버전 시행일의 하루 전", example = "2027-02-28") LocalDate effectiveTo) {
    }

    @Schema(name = "PastPrivacyPolicyDetail", description = "지난 개인정보 처리방침 본문")
    public record Detail(Long versionId, String name, String version, LocalDate effectiveFrom, LocalDate effectiveTo, String content,
                         TermsContentFormat contentFormat) {

        public static Detail of(TermsVersion version, Item item) {
            return new Detail(item.versionId(), version.getDocument().getName(), item.version(), item.effectiveFrom(), item.effectiveTo(),
                    version.getContent(), version.getContentFormat());
        }
    }
}
