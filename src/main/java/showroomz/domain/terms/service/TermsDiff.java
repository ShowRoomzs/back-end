package showroomz.domain.terms.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import showroomz.domain.terms.type.TermsContentFormat;
import showroomz.domain.terms.type.TermsType;
import showroomz.domain.terms.vo.TermsChanges;
import showroomz.domain.terms.vo.TermsChanges.Part;
import showroomz.domain.terms.vo.TermsChanges.PartType;
import showroomz.domain.terms.vo.TermsChanges.Section;
import showroomz.domain.terms.vo.TermsChanges.Sentence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 약관 두 버전 비교(68 계획 3-16 · AJ-42) — 어드민 10 화면의 {@code diff} 함수를 옮긴 것이다. 본문을 줄(문단 · 표의 행)로 나눠 줄 단위 LCS 로
 * 바뀐 줄을 찾고, 지운 줄과 더한 줄이 낱말의 40% 넘게 같으면 한 문장으로 묶어 바뀐 말만 표시한다. 같은 입력에 화면과 같은 결과가 나와야
 * 한다(기대값: {@code src/test/resources/terms/terms-diff-cases.json}).
 */
public final class TermsDiff {

    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern ARTICLE = Pattern.compile("^제\\d+조");
    private static final Pattern CHAPTER = Pattern.compile("^제\\d+장");
    private static final Pattern NUMBERED_HEADING = Pattern.compile("^\\d+\\. [^\\t]{1,40}$");
    private static final Pattern NUMBERED = Pattern.compile("^\\d+\\. ");
    private static final double SIMILAR = 0.4;
    private static final String BLOCKS = "p,h1,h2,h3,h4,li,table,ul";

    private TermsDiff() {
    }

    public static TermsChanges compare(String before, TermsContentFormat beforeFormat, String after, TermsContentFormat afterFormat,
                                       TermsType type) {
        return compare(lines(before, beforeFormat), lines(after, afterFormat), type);
    }

    // ------------------------------------------------------------------ 줄 비교

    static TermsChanges compare(List<String> before, List<String> after, TermsType type) {
        String[] a = before.stream().map(TermsDiff::norm).toArray(String[]::new);
        String[] b = after.stream().map(TermsDiff::norm).toArray(String[]::new);
        List<int[]> ops = lcs(a, b);
        Collector out = new Collector();
        String heading = "";
        int i = 0;
        while (i < ops.size()) {
            int[] op = ops.get(i);
            if (op[0] == 0) {
                if (isHeading(b[op[2]], type)) {
                    heading = b[op[2]];
                }
                i++;
                continue;
            }
            List<String> removed = new ArrayList<>();
            List<String> added = new ArrayList<>();
            while (i < ops.size() && ops.get(i)[0] != 0) {
                int[] x = ops.get(i++);
                if (x[0] < 0) {
                    removed.add(before.get(x[1]));
                } else {
                    added.add(after.get(x[2]));
                }
            }
            heading = changed(removed, added, heading, type, out);
        }
        return new TermsChanges(out.count, out.sections);
    }

    /** 이어진 변경 한 덩어리 — 더한 줄마다 가장 비슷한 지운 줄을 짝짓는다. 짝이 없는 줄은 통째로 지운 말 · 더한 말이다. */
    private static String changed(List<String> removed, List<String> added, String heading, TermsType type, Collector out) {
        while (!removed.isEmpty() || !added.isEmpty()) {
            if (added.isEmpty()) {
                out.add(heading, single(PartType.REMOVED, removed.remove(0)));
                continue;
            }
            String line = added.get(0);
            if (isHeading(line, type)) {
                heading = norm(line);
            }
            int best = -1;
            Words matched = null;
            for (int k = 0; k < removed.size(); k++) {
                Words words = words(show(removed.get(k)), show(line));
                if (words.similarity() > SIMILAR && (matched == null || words.similarity() > matched.similarity())) {
                    matched = words;
                    best = k;
                }
            }
            for (int k = 0; k < best; k++) {
                out.add(heading, single(PartType.REMOVED, removed.remove(0)));
            }
            if (matched == null && !removed.isEmpty() && removed.size() >= added.size()) {
                out.add(heading, single(PartType.REMOVED, removed.remove(0)));
            }
            added.remove(0);
            if (matched != null) {
                removed.remove(0);
                out.add(heading, matched.parts());
            } else {
                out.add(heading, single(PartType.ADDED, line));
            }
        }
        return heading;
    }

    private static final class Collector {
        private final List<Section> sections = new ArrayList<>();
        private String last;
        private int count;

        void add(String heading, List<Part> parts) {
            if (sections.isEmpty() || !heading.equals(last)) {
                sections.add(new Section(heading.isEmpty() ? null : heading, new ArrayList<>()));
                last = heading;
            }
            sections.get(sections.size() - 1).sentences().add(new Sentence(parts));
            count++;
        }
    }

    private static List<Part> single(PartType type, String line) {
        return List.of(new Part(type, show(line)));
    }

    /** 조 · 부칙, 처리방침과 동의서는 「1. 제목」도. 장 제목은 조를 묶는 자리라 세지 않는다. */
    private static boolean isHeading(String line, TermsType type) {
        return ARTICLE.matcher(line).find() || line.equals("부칙")
                || ((type == TermsType.PRIVACY_POLICY || type == TermsType.MARKETING_CONSENT || type == TermsType.ADVERTISING_CONSENT)
                && NUMBERED_HEADING.matcher(line).find() && !CHAPTER.matcher(line).find());
    }

    // ------------------------------------------------------------------ 낱말 비교

    private record Words(List<Part> parts, double similarity) {
    }

    private static Words words(String before, String after) {
        String[] a = before.split(" ");
        String[] b = after.split(" ");
        List<Part> parts = new ArrayList<>();
        List<String> buffer = new ArrayList<>();
        int kind = 0;
        int same = 0;
        for (int[] op : lcs(a, b)) {
            if (op[0] != kind) {
                flush(parts, buffer, kind);
                kind = op[0];
            }
            buffer.add(op[0] > 0 ? b[op[2]] : a[op[1]]);
            if (op[0] == 0) {
                same++;
            }
        }
        flush(parts, buffer, kind);
        return new Words(parts, (double) same / Math.max(a.length, b.length));
    }

    private static void flush(List<Part> parts, List<String> buffer, int kind) {
        if (!buffer.isEmpty()) {
            parts.add(new Part(kind < 0 ? PartType.REMOVED : kind > 0 ? PartType.ADDED : PartType.SAME, String.join(" ", buffer)));
            buffer.clear();
        }
    }

    /** @return {@code {종류, 앞 위치, 뒤 위치}} — 종류 0 그대로 · -1 지움 · 1 더함. 지움이 더함보다 먼저 온다. */
    private static List<int[]> lcs(String[] a, String[] b) {
        int n = a.length;
        int m = b.length;
        int start = 0;
        int end = 0;
        while (start < n && start < m && a[start].equals(b[start])) {
            start++;
        }
        while (end < n - start && end < m - start && a[n - 1 - end].equals(b[m - 1 - end])) {
            end++;
        }
        int rows = n - end - start;
        int cols = m - end - start;
        int[][] table = new int[rows + 1][cols + 1];
        for (int i = rows - 1; i >= 0; i--) {
            for (int j = cols - 1; j >= 0; j--) {
                table[i][j] = a[start + i].equals(b[start + j]) ? table[i + 1][j + 1] + 1 : Math.max(table[i + 1][j], table[i][j + 1]);
            }
        }
        List<int[]> ops = new ArrayList<>();
        for (int i = 0; i < start; i++) {
            ops.add(new int[]{0, i, i});
        }
        int i = 0;
        int j = 0;
        while (i < rows || j < cols) {
            if (i < rows && j < cols && a[start + i].equals(b[start + j])) {
                ops.add(new int[]{0, start + i++, start + j++});
            } else if (i < rows && (j >= cols || table[i + 1][j] >= table[i][j + 1])) {
                ops.add(new int[]{-1, start + i++, start + j});
            } else {
                ops.add(new int[]{1, start + i, start + j++});
            }
        }
        for (int k = 0; k < end; k++) {
            ops.add(new int[]{0, n - end + k, m - end + k});
        }
        return ops;
    }

    // ------------------------------------------------------------------ 본문 → 줄

    /** 문단 · 제목 · 목록 하나가 한 줄, 표는 행 하나가 한 줄(칸은 탭). {@code <br>} 은 줄을 나눈다. */
    static List<String> lines(String content, TermsContentFormat format) {
        if (content == null) {
            return List.of();
        }
        if (format != TermsContentFormat.HTML) {
            return Arrays.stream(content.split("\\r?\\n")).filter(line -> !line.isBlank()).toList();
        }
        List<String> lines = new ArrayList<>();
        walk(Jsoup.parseBodyFragment(content).body(), lines);
        return lines.stream().map(line -> NUMBERED.matcher(line).find() && line.length() > 40 ? "  " + line : line).toList();
    }

    private static void walk(Element parent, List<String> lines) {
        StringBuilder loose = new StringBuilder();
        for (Node child : parent.childNodes()) {
            if (child instanceof TextNode text) {
                loose.append(SPACES.matcher(text.getWholeText()).replaceAll(" "));
                continue;
            }
            if (!(child instanceof Element element)) {
                continue;
            }
            String tag = element.normalName();
            if (tag.equals("br")) {
                loose.append('\n');
            } else if (tag.equals("tr")) {
                flush(loose, lines, "");
                lines.add(String.join("\t", element.children().stream().map(cell -> norm(text(cell))).toList()));
            } else if (tag.matches("p|h[1-4]|li") && element.children().select(BLOCKS).isEmpty()) {
                flush(loose, lines, "");
                flush(new StringBuilder(text(element)), lines, tag.equals("li") ? "  " : "");
            } else if (tag.matches("p|h[1-4]|li|ul|table|tbody") || !element.children().select(BLOCKS).isEmpty()) {
                flush(loose, lines, "");
                walk(element, lines);
            } else {
                loose.append(text(element));
            }
        }
        flush(loose, lines, "");
    }

    private static void flush(StringBuilder buffer, List<String> lines, String indent) {
        for (String line : buffer.toString().split("\n")) {
            String text = norm(line);
            if (!text.isEmpty()) {
                lines.add(indent + text);
            }
        }
        buffer.setLength(0);
    }

    private static String text(Element element) {
        StringBuilder text = new StringBuilder();
        for (Node child : element.childNodes()) {
            if (child instanceof TextNode node) {
                text.append(SPACES.matcher(node.getWholeText()).replaceAll(" "));
            } else if (child instanceof Element inner) {
                text.append(inner.normalName().equals("br") ? "\n" : text(inner));
            }
        }
        return text.toString();
    }

    private static String norm(String text) {
        return SPACES.matcher(text).replaceAll(" ").trim();
    }

    /** 화면에 그리는 모양 — 표의 칸은 가운뎃점으로 잇는다. */
    private static String show(String line) {
        return norm(line.replace("\t", " · "));
    }
}
