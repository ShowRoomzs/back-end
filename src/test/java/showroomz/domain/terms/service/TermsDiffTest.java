package showroomz.domain.terms.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import showroomz.domain.terms.type.TermsContentFormat;
import showroomz.domain.terms.type.TermsType;
import showroomz.domain.terms.vo.TermsChanges;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** 약관 버전 비교(68 AJ-42) — 기대값은 기획 화면(어드민 10)의 비교 함수가 실제 약관 본문에서 낸 결과다. */
class TermsDiffTest {

    @TestFactory
    @DisplayName("화면의 비교 결과와 같다")
    Stream<DynamicTest> sameAsScreen() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/terms/terms-diff-cases.json")) {
            JsonNode cases = new ObjectMapper().readTree(in);
            assertThat(cases).isNotEmpty();
            return StreamSupport.stream(cases.spliterator(), false).map(c -> DynamicTest.dynamicTest(c.get("name").asText(), () -> {
                TermsChanges changes = TermsDiff.compare(strings(c.get("before")), strings(c.get("after")), type(c.get("type").asText()));
                assertThat(html(changes)).isEqualTo(c.get("html").asText());
                assertThat(changes.count()).isEqualTo(c.get("count").asInt());
            })).toList().stream();
        }
    }

    @Test
    @DisplayName("HTML 본문 — 문단 하나 · 표의 행 하나가 한 줄 · 옛 일반 글과도 견준다 · 같으면 0")
    void htmlLines() {
        String html = "<h2>제1조(목적)</h2><p>첫 줄<br>둘째 줄</p><ul><li>하나</li></ul>"
                + "<table><tr><th>항목</th><th>기간</th></tr><tr><td>이메일</td><td>탈퇴 때까지</td></tr></table>";
        assertThat(TermsDiff.lines(html, TermsContentFormat.HTML))
                .containsExactly("제1조(목적)", "첫 줄", "둘째 줄", "  하나", "항목\t기간", "이메일\t탈퇴 때까지");
        assertThat(TermsDiff.compare("제1조(목적)\n첫 줄\n둘째 줄\n하나\n항목 기간\n이메일 탈퇴 때까지", TermsContentFormat.TEXT, html,
                TermsContentFormat.HTML, TermsType.TERMS_OF_SERVICE).count()).isZero();
        assertThat(TermsDiff.compare(html, TermsContentFormat.HTML, html, TermsContentFormat.HTML, TermsType.TERMS_OF_SERVICE).count()).isZero();
    }

    private static TermsType type(String key) {
        return switch (key) {
            case "p" -> TermsType.PRIVACY_POLICY;
            case "m" -> TermsType.MARKETING_CONSENT;
            case "o" -> TermsType.OPERATION_POLICY;
            default -> TermsType.TERMS_OF_SERVICE;
        };
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    private static String html(TermsChanges changes) {
        StringBuilder html = new StringBuilder();
        for (TermsChanges.Section section : changes.sections()) {
            html.append("<div class=\"df\"><h4>").append(section.heading() == null ? "머리말" : esc(section.heading())).append("</h4>");
            for (TermsChanges.Sentence sentence : section.sentences()) {
                html.append("<p>").append(String.join(" ", sentence.parts().stream().map(part -> switch (part.type()) {
                    case SAME -> esc(part.text());
                    case REMOVED -> "<del>" + esc(part.text()) + "</del>";
                    case ADDED -> "<ins>" + esc(part.text()) + "</ins>";
                }).toList())).append("</p>");
            }
            html.append("</div>");
        }
        return html.toString();
    }

    private static String esc(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
