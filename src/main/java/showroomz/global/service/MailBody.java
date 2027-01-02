package showroomz.global.service;

import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

/** 메일 본문 조립기 — 같은 줄에서 글({@link #plain()})과 HTML({@link #html()})을 함께 만든다. 들어온 값은 모두 이스케이프한다. */
final class MailBody {

    /** 브랜드 · 인플루언서 메일의 버튼 색(인디고). */
    static final String BUSINESS_BUTTON = "#3B5BDB";
    /** 소비자 메일의 버튼 색(로즈). */
    static final String CONSUMER_BUTTON = "#F2456E";

    /** 문단 사이 빈 줄 — p 의 기본 여백을 없애는 메일 앱이 있어 여백을 직접 적는다. */
    private static final String PARAGRAPH = "<p style=\"margin:0 0 16px;\">";
    private static final String SIGNATURE = "SHOWROOMZ 운영팀 드림";

    private final List<String> plain = new ArrayList<>();
    private final StringBuilder html = new StringBuilder(
            "<html><body style=\"font-family: sans-serif; line-height: 1.6; color: #222;\">");

    MailBody paragraph(String... lines) {
        plain.add(String.join("\n", lines));
        html.append(PARAGRAPH).append(escapedLines(List.of(lines))).append("</p>");
        return this;
    }

    /** 굵은 제목 + 줄. 빈 줄은 넣지 않는다. */
    MailBody titled(String title, String... lines) {
        List<String> present = new ArrayList<>();
        for (String line : lines) {
            if (line != null && !line.isBlank()) {
                present.add(line.strip());
            }
        }
        plain.add(title + "\n" + String.join("\n", present));
        html.append(PARAGRAPH).append("<strong>").append(escape(title)).append("</strong><br/>").append(escapedLines(present)).append("</p>");
        return this;
    }

    MailBody button(String label, String url, String color) {
        plain.add("[" + label + "]");
        html.append(PARAGRAPH).append("<a href=\"").append(escape(url))
                .append("\" style=\"display:inline-block;padding:10px 18px;background:").append(color)
                .append(";color:#ffffff;text-decoration:none;border-radius:4px;\">").append(escape(label)).append("</a></p>");
        return this;
    }

    /** 서명으로 끝낸다 — 모든 메일이 같다. */
    MailBody sign() {
        return paragraph(SIGNATURE);
    }

    String plain() {
        return String.join("\n\n", plain);
    }

    String html() {
        return html + "</body></html>";
    }

    /** 이름 · 브랜드명은 사용자가 적은 값이다 — 제목에 줄바꿈이 섞이면 메일 헤더가 깨진다. */
    static String subject(String subject) {
        return subject.replaceAll("[\\r\\n]+", " ");
    }

    private static String escapedLines(List<String> lines) {
        return String.join("<br/>", lines.stream().map(line -> escape(line).replace("\n", "<br/>")).toList());
    }

    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text);
    }
}
