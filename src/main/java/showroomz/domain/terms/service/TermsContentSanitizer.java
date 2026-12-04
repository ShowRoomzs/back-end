package showroomz.domain.terms.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Entities;
import org.jsoup.safety.Safelist;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 약관 본문 HTML 정리(12-03 수정요청 D-1) — 저장 전에 허용 태그만 남긴다. 허용 태그는
 * {@code h1 h2 h3 h4 p ul li table tr th td br strong} 이고 <b>속성은 하나도 받지 않는다</b>(style · class · 이벤트 속성 · 링크 없음).
 * 허용하지 않는 태그는 태그만 벗기고 글자는 남긴다({@code <a>} 의 글자 · {@code <tbody>} 안의 행). {@code script} · {@code style} 은 내용까지 버린다.
 *
 * <p>태그가 하나도 없는 일반 텍스트를 붙여 넣으면 줄마다 {@code <p>} 로 감싼다 — 같은 화면이 두 형식을 모두 그리지 않아도 되게.
 * 등록 전 미리보기(D-3)도 이 결과를 그대로 보여 준다 — 저장될 모양과 미리보기가 어긋나지 않게.
 */
public final class TermsContentSanitizer {

    private static final Safelist SAFELIST = new Safelist()
            .addTags("h1", "h2", "h3", "h4", "p", "ul", "li", "table", "tr", "th", "td", "br", "strong");

    /** 여는 · 닫는 태그나 주석처럼 보이는 것이 하나라도 있으면 HTML 로 본다. */
    private static final Pattern HTML_TAG = Pattern.compile("<\\s*[a-zA-Z!/]");

    private TermsContentSanitizer() {
    }

    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String html = HTML_TAG.matcher(raw).find() ? raw : textToHtml(raw);
        Document.OutputSettings output = new Document.OutputSettings().prettyPrint(false);
        return Jsoup.clean(html, "", SAFELIST, output).trim();
    }

    /** 정리 뒤 보이는 글자가 없는지 — 태그만 남은 본문은 등록하지 않는다. */
    public static boolean isBlank(String sanitizedHtml) {
        return sanitizedHtml == null || Jsoup.parseBodyFragment(sanitizedHtml).text().isBlank();
    }

    private static String textToHtml(String text) {
        return Arrays.stream(text.replace("\r\n", "\n").replace('\r', '\n').split("\n"))
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .map(line -> "<p>" + Entities.escape(line) + "</p>")
                .collect(Collectors.joining());
    }
}
