package showroomz.domain.product.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 상품 설명 HTML 정리(AF-57) — 브랜드가 쓴 글이라 스크립트가 섞이면 운영팀 · 소비자 화면에서 실행될 수 있다. 허용 태그(글 · 제목 · 목록 ·
 * 링크 · 이미지)만 남기고, 허용하지 않는 태그는 벗기되 글자는 남긴다. {@code script} · {@code style} 은 내용까지 버린다.
 *
 * <p>링크와 이미지는 {@code http} · {@code https} 만 받는다. {@code style} 은 에디터가 만드는 정렬 · 글자색 · 글자 크기만, 값의 모양까지 보고
 * 남긴다 — 위치 · 배경 같은 속성으로 화면을 덮지 못하게. 같은 글을 두 번 걸러도 결과가 같다(저장할 때와 읽을 때 모두 부른다).
 */
public final class ProductDescriptionSanitizer {

    private static final Safelist SAFELIST = new Safelist()
            .addTags("p", "div", "span", "br", "hr", "h1", "h2", "h3", "h4", "h5", "h6", "strong", "b", "em", "i", "u", "s", "strike",
                    "del", "sub", "sup", "blockquote", "pre", "code", "ul", "ol", "li", "a", "img", "figure", "figcaption")
            .addAttributes(":all", "style")
            .addAttributes("ol", "start")
            .addAttributes("a", "href", "target")
            .addAttributes("img", "src", "alt", "title", "width", "height")
            .addProtocols("a", "href", "http", "https")
            .addProtocols("img", "src", "http", "https")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer nofollow");

    private static final Map<String, Pattern> ALLOWED_STYLES = Map.of(
            "text-align", Pattern.compile("left|right|center|justify"),
            "color", Pattern.compile("#[0-9a-f]{3,8}|[a-z]{3,20}|rgba?\\([0-9., %]{5,40}\\)"),
            "font-size", Pattern.compile("[0-9]{1,3}(\\.[0-9]{1,2})?(px|pt|em|rem|%)"));

    private ProductDescriptionSanitizer() {
    }

    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        Document.OutputSettings output = new Document.OutputSettings().prettyPrint(false);
        Document document = Jsoup.parseBodyFragment(Jsoup.clean(raw, "", SAFELIST, output));
        document.outputSettings(output);
        for (Element element : document.body().select("[style]")) {
            String style = allowedStyle(element.attr("style"));
            if (style.isEmpty()) {
                element.removeAttr("style");
            } else {
                element.attr("style", style);
            }
        }
        return document.body().html();
    }

    private static String allowedStyle(String style) {
        List<String> kept = new ArrayList<>();
        for (String declaration : style.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String property = declaration.substring(0, colon).strip().toLowerCase(Locale.ROOT);
            String value = declaration.substring(colon + 1).strip().toLowerCase(Locale.ROOT);
            Pattern allowed = ALLOWED_STYLES.get(property);
            if (allowed != null && allowed.matcher(value).matches()) {
                kept.add(property + ": " + value);
            }
        }
        return String.join("; ", kept);
    }
}
