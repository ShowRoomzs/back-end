package showroomz.api.common.performance.report;

import java.util.List;

/**
 * 성과 보고서 한 부(63 성과보고서 설계서 5절) — 파트너판 · 스튜디오판이 같은 블록을 쓴다. 값 · 문구는 빌더가 다 만들어 넘기고 템플릿은 그리기만 한다.
 *
 * @param rows 위에서 아래로 놓는 줄 — 한 줄에 섹션 1개 또는 2개
 */
public record ReportDocument(String recipient, String title, String subtitle, List<Kv> metas, List<Row> rows) {

    /** 꼬리말 왼쪽 글 — 모든 쪽(수정요청 AD-I). */
    public String footer() {
        return "SHOWROOMZ · " + recipient + " · " + title + " · 대외비";
    }

    public record Kv(String label, String value) {
    }

    /** @param newPage 새 쪽에서 시작 — 수익성 쪽 */
    public record Row(List<Section> sections, String layout, boolean newPage) {
    }

    /**
     * @param number 섹션 번호 — 제목 없는 묶음(핵심 지표)은 null
     */
    public record Section(String number, String title, String aside, List<Block> blocks) {
    }

    /** 문장 조각 — 강조(파랑) · 굵게 · 보통 · 흐리게. */
    public record Span(String text, String style) {

        public static Span of(String text) {
            return new Span(text, "");
        }

        public static Span strong(String text) {
            return new Span(text, "s");
        }

        public static Span accent(String text) {
            return new Span(text, "a");
        }

        public static Span muted(String text) {
            return new Span(text, "m");
        }
    }

    public interface Block {

        String kind();
    }

    /** 이름 | 내용 줄. */
    public record Facts(List<FactLine> lines) implements Block {
        public String kind() {
            return "FACTS";
        }
    }

    public record FactLine(String label, List<Span> value) {
    }

    /** 번호 붙은 요약 문장. */
    public record Sentences(List<List<Span>> lines) implements Block {
        public String kind() {
            return "SENTENCES";
        }
    }

    public record Kpis(List<Kpi> items, int columns) implements Block {
        public String kind() {
            return "KPIS";
        }
    }

    public record Kpi(String label, String value, String unit, String basis, boolean accent) {
    }

    /** 전환 단계 — 막대 길이는 단계 구분용이다. */
    public record Steps(List<Step> items) implements Block {
        public String kind() {
            return "STEPS";
        }
    }

    public record Step(String label, String value, int width, String color, String ink, String ratio, String basis) {
    }

    /** 도넛 — svg 는 {@link ReportCharts} 가 만든다. */
    public record Donut(String svg, List<Legend> legends, String extraLabel, String extraValue, boolean vertical) implements Block {
        public String kind() {
            return "DONUT";
        }
    }

    public record Legend(String color, String label, String value) {
    }

    public record Headline(List<Span> spans) implements Block {
        public String kind() {
            return "HEADLINE";
        }
    }

    /** 가로로 나눈 막대 하나 + 범례. */
    public record Stack(List<Segment> segments, List<Legend> legends) implements Block {
        public String kind() {
            return "STACK";
        }
    }

    public record Segment(String color, String width) {
    }

    public record Table(List<Column> columns, List<TableRow> rows) implements Block {
        public String kind() {
            return "TABLE";
        }
    }

    /** @param align l · r · c */
    public record Column(String label, String align, String width) {
    }

    /** @param style "" · opt(옵션 줄) · sum(합계) · hi(강조) */
    public record TableRow(String style, List<Cell> cells) {
    }

    /** @param style "" · b(굵게) · a(강조) · m(흐리게) */
    public record Cell(String text, String sub, String style) {

        public static Cell of(String text) {
            return new Cell(text, null, "");
        }

        public static Cell of(String text, String style) {
            return new Cell(text, null, style);
        }
    }

    public record Bars(List<Bar> items, List<Legend> legends, String note) implements Block {
        public String kind() {
            return "BARS";
        }
    }

    public record Bar(String label, List<Segment> segments, String value, String sub) {
    }

    public record Gauges(List<Gauge> items) implements Block {
        public String kind() {
            return "GAUGES";
        }
    }

    public record Gauge(String svg, String label, String basis) {
    }

    public record PostFlow(String title, String meta, String badge, List<FlowBox> boxes, List<String> arrows) implements Block {
        public String kind() {
            return "POST";
        }
    }

    public record FlowBox(String label, String value, String basis, boolean last) {
    }

    public record Chart(String svg, List<Legend> legends) implements Block {
        public String kind() {
            return "CHART";
        }
    }

    /** 왼쪽 넓게 · 오른쪽 좁게. */
    public record Side(List<Block> left, List<Block> right) implements Block {
        public String kind() {
            return "SIDE";
        }
    }

    public record Definitions(List<Kv> lines) implements Block {
        public String kind() {
            return "DEFS";
        }
    }

    public record Notes(List<String> lines) implements Block {
        public String kind() {
            return "NOTES";
        }
    }

    public record Confidential(String text) implements Block {
        public String kind() {
            return "CONFIDENTIAL";
        }
    }
}
