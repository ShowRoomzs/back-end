package showroomz.domain.notice.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.safety.Safelist;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 공지 본문 HTML 정리(68 계획 · AJ-35 ②) — 소비자 앱이 HTML 로 그리므로 편집기가 만드는 태그만 남긴다: 문단 · 제목 1 ~ 3 · 굵게 · 기울임 · 밑줄 ·
 * 취소선 · 목록 · 링크 · 사진 · 표 · 구분선. 스타일은 지우고, 허용하지 않는 태그는 벗기되 글자는 남긴다. {@code script} · {@code style} 은
 * 내용까지 버린다. 링크와 사진은 {@code http} · {@code https} 만 받는다. 두 번 걸러도 결과가 같다(저장할 때와 읽을 때 모두 부른다).
 */
public final class NoticeContentSanitizer {

    private static final Safelist SAFELIST = new Safelist()
            .addTags("p", "br", "hr", "h1", "h2", "h3", "strong", "b", "em", "i", "u", "s", "strike", "del", "ul", "ol", "li",
                    "a", "img", "table", "colgroup", "col", "thead", "tbody", "tr", "th", "td")
            .addAttributes("ol", "start")
            .addAttributes("a", "href", "target")
            .addAttributes("img", "src", "alt", "width", "height")
            .addAttributes("th", "colspan", "rowspan")
            .addAttributes("td", "colspan", "rowspan")
            .addProtocols("a", "href", "http", "https")
            .addProtocols("img", "src", "http", "https")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer nofollow");

    /** 여는 · 닫는 태그나 주석처럼 보이는 것이 하나라도 있으면 HTML 로 본다. */
    private static final Pattern HTML_TAG = Pattern.compile("<\\s*[a-zA-Z!/]");

    private NoticeContentSanitizer() {
    }

    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String html = HTML_TAG.matcher(raw).find() ? raw : textToHtml(raw);
        return Jsoup.clean(html, "", SAFELIST, new Document.OutputSettings().prettyPrint(false)).trim();
    }

    /** 본문의 글자만 — 태그와 사진 주소를 뺀 검색용 글. */
    public static String text(String html) {
        return html == null ? "" : Jsoup.parseBodyFragment(html).text();
    }

    /** 본문에 넣은 사진 주소. 같은 사진을 두 번 넣으면 두 번 센다. */
    public static List<String> imageUrls(String html) {
        return html == null ? List.of() : Jsoup.parseBodyFragment(html).select("img[src]").stream().map((Element img) -> img.attr("src")).toList();
    }

    private static String textToHtml(String text) {
        return Arrays.stream(text.replace("\r\n", "\n").replace('\r', '\n').split("\n"))
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .map(line -> "<p>" + Entities.escape(line) + "</p>")
                .collect(Collectors.joining());
    }
}
