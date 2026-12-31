package showroomz.domain.terms.vo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 앞 버전과 바뀐 곳(68 계획 · AJ-42) — 어드민 · 파트너센터 · 쇼룸 스튜디오 · 소비자 앱이 같은 결과를 쓴다. */
@Schema(name = "TermsChanges", description = "앞 버전과 바뀐 곳 — 조(처리방침은 장)마다 묶고 바뀐 문장만")
public record TermsChanges(
        @Schema(description = "바뀐 문장 수 — 「바뀐 곳 N」. 0이면 앞 버전과 같다", example = "14") int count,
        @Schema(description = "조(장)별 — 본문 순서") List<Section> sections) {

    @Schema(name = "TermsChangeSection")
    public record Section(
            @Schema(description = "조(장) 제목 — 첫 조보다 앞이면 null(화면은 「머리말」)", nullable = true, example = "제4조(약관의 명시·효력 및 변경)")
            String heading,
            List<Sentence> sentences) {
    }

    @Schema(name = "TermsChangeSentence", description = "바뀐 문장 하나 — 조각을 띄어쓰기 한 칸으로 이어 그린다")
    public record Sentence(List<Part> parts) {
    }

    @Schema(name = "TermsChangePart")
    public record Part(
            @Schema(description = "SAME(그대로) · REMOVED(지운 말) · ADDED(더한 말)", example = "ADDED") PartType type,
            @Schema(example = "알림, 전자우편 등을") String text) {
    }

    public enum PartType {
        SAME, REMOVED, ADDED
    }
}
