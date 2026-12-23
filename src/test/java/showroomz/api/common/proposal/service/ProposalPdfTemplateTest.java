package showroomz.api.common.proposal.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import showroomz.domain.proposal.service.ProposalSnapshotContent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProposalPdfTemplateTest {

    static ProposalPdfTemplate template() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        TemplateEngine engine = new org.thymeleaf.spring6.SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return new ProposalPdfTemplate(engine);
    }

    static ProposalSnapshotContent content(String note, boolean optionPricesDiffer) {
        var options = List.of(new ProposalSnapshotContent.Option(1L, "단품", 0, 28000, 22400, 3360L, true),
                new ProposalSnapshotContent.Option(2L, "2개 세트", 26000, 54000, 43200, 6480L, false),
                new ProposalSnapshotContent.Option(3L, "3개 세트", 52000, 80000, 64000, 9600L, false),
                new ProposalSnapshotContent.Option(4L, "4개 세트", 78000, 106000, 84800, 12720L, false));
        var items = List.of(
                new ProposalSnapshotContent.Item(10L, "수분 크림 60ml", null, 28000, 22400, 20, new BigDecimal("15"), 3360L,
                        List.of("세라마이드 5종 보습 크림", "피부 자극 테스트 완료"), options, optionPricesDiffer),
                new ProposalSnapshotContent.Item(11L, "클렌징 폼 150ml", null, 16000, 13600, 15, new BigDecimal("12.0"), 1632L,
                        List.of(), List.of(), false));
        return new ProposalSnapshotContent(1, 5L, "겨울 보습 라인 공구 제안", 14,
                new ProposalSnapshotContent.Contact("김민지", "md@purelab.co.kr", "010-1111-2222"),
                new ProposalSnapshotContent.Brand(3L, "퓨어랩", null, "https://purelab.co.kr/", "건성·민감 피부를 위한 보습 브랜드예요.".repeat(30), "누적 판매 12만 개"),
                items, true, "2만원 이상 구매 시 미니 토너 증정",
                new ProposalSnapshotContent.Conditions(new BigDecimal("12"), new BigDecimal("15"), 300000,
                        new ProposalSnapshotContent.Period("DATES", LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 18), null, true),
                        new ProposalSnapshotContent.Sample("ADVANCE", "수분 크림 60ml 본품 1개")),
                new ProposalSnapshotContent.Schedule(3, 4, 3, false, false, false),
                new ProposalSnapshotContent.Content(0, 1, 2, "OPEN_DAY", "TWO_DAYS_BEFORE", 30, "세안 직후 루틴", "@purelab 태그", true, 1,
                        "「아토피 개선」", "ALLOWED", true, 6),
                new ProposalSnapshotContent.Shipping(0, null, 3000, 3000, 2, 500), note);
    }

    @Test
    @DisplayName("초대판 — 받는 분 · 메시지 · 섹션 번호 · 발송 기한 문구 · 옵션 별표 · QR · 끝 두 줄")
    void inviteEdition() {
        String html = template().render(content("수량이 더 필요하면 말씀해 주세요.", true),
                new ProposalPdfTemplate.Edition("@mint.haru", LocalDateTime.of(2026, 12, 15, 1, 0), LocalDateTime.of(2026, 12, 29, 14, 59, 59),
                        "꼭 같이 해요", "https://studio.showroomz.co.kr/invite/7KQ2M9XA", u -> null));
        Document doc = Jsoup.parse(html);
        assertThat(doc.select(".meta").text()).contains("받는 분", "@mint.haru", "2026.12.15", "김민지 · md@purelab.co.kr", "12.29까지");
        assertThat(doc.select(".hi").text()).isEqualTo("꼭 같이 해요");
        assertThat(doc.select("h2").eachText()).containsExactly("01브랜드 소개", "02상품 소개", "03상품 · 공구가", "04진행 조건",
                "05진행 일정(예정)", "06콘텐츠 가이드", "07배송", "08비고", "09회신 방법");
        assertThat(doc.text()).contains("공구 마감 후 2영업일 이내 (주말 · 공휴일 빼고)").doesNotContain("출고");
        assertThat(doc.select(".pt sup")).hasSize(1);
        assertThat(doc.select(".pnote").text()).contains("옵션마다 가격이 달라요");
        assertThat(doc.select(".pt .op").first().text()).isEqualTo("구성 단품 · 2개 세트 · 3개 세트 외 1개");
        assertThat(doc.select(".kv").text()).contains("공구가의 12~15%", "300,000원", "2027.01.12 ~ 01.18 (7일)", "제주 · 도서산간 3,000원 추가");
        assertThat(doc.select(".sc").text()).contains("12.29까지", "회신 뒤 3일 안", "01.08까지", "01.09까지", "01.12 오픈 당일", "예고 스토리 01.10");
        assertThat(doc.select(".qr svg")).hasSize(1);
        assertThat(doc.select(".tx .u").text()).isEqualTo("studio.showroomz.co.kr/invite/7KQ2M9XA");
        assertThat(doc.select(".tx .ct").text()).contains("010-1111-2222");
        assertThat(doc.select(".nt li")).hasSize(2);
        // 소개는 PDF 에서 앞 300자
        assertThat(doc.select(".kv td").first().text()).endsWith("…");
    }

    @Test
    @DisplayName("스튜디오판 — 담당 칸 · 회신 방법 없음 · 비고가 없으면 번호를 당긴다 · 공용 링크면 「받은 날부터 N일」")
    void studioEditionAndRenumber() {
        ProposalSnapshotContent c = ProposalSendViews.withoutContact(content(null, false));
        Document doc = Jsoup.parse(template().render(c, new ProposalPdfTemplate.Edition("뷰티 소연", LocalDateTime.now(), null, null, null,
                u -> null)));
        assertThat(doc.select(".meta").text()).doesNotContain("담당").contains("받은 날부터 14일");
        assertThat(doc.select("h2").eachText()).last().isEqualTo("07배송");
        assertThat(doc.select(".qr")).isEmpty();
        assertThat(doc.select(".pnote")).isEmpty();
        assertThat(doc.select(".hi")).isEmpty();
    }

    @Test
    @DisplayName("파일 이름 — 못 쓰는 글자는 _ · 80자 자름")
    void filename() {
        assertThat(ProposalPdfService.filename("퓨어랩", "겨울/보습: \"라인\"")).isEqualTo("퓨어랩_겨울_보습_ _라인__제안서.pdf");
        String longName = ProposalPdfService.filename("브랜드", "가".repeat(200));
        assertThat(longName).endsWith("_제안서.pdf");
        assertThat(longName.codePointCount(0, longName.length())).isEqualTo(ProposalPdfService.FILENAME_MAX);
    }
}
