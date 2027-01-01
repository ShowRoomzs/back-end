package showroomz.api.common.proposal.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalSaleMethod;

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
        return content(note, optionPricesDiffer, ProposalSaleMethod.SHOWROOM,
                new ProposalSnapshotContent.Sample("ADVANCE", "수분 크림 60ml 본품 1개", 0));
    }

    static ProposalSnapshotContent content(String note, boolean optionPricesDiffer, ProposalSaleMethod saleMethod,
                                           ProposalSnapshotContent.Sample sample) {
        var options = List.of(new ProposalSnapshotContent.Option(1L, "단품", 0, 28000, 22400, 3360L, true),
                new ProposalSnapshotContent.Option(2L, "2개 세트", 26000, 54000, 43200, 6480L, false),
                new ProposalSnapshotContent.Option(3L, "3개 세트", 52000, 80000, 64000, 9600L, false),
                new ProposalSnapshotContent.Option(4L, "4개 세트", 78000, 106000, 84800, 12720L, false));
        var items = List.of(
                new ProposalSnapshotContent.Item(10L, "수분 크림 60ml", null, 28000, 22400, 20, null, 3360L, 12720L,
                        "세라마이드 5종 보습 크림\n피부 자극 테스트 완료", options, optionPricesDiffer),
                new ProposalSnapshotContent.Item(11L, "클렌징 폼 150ml", null, 16000, 13600, 15, null, 1630L, 1630L,
                        null, List.of(new ProposalSnapshotContent.Option(5L, null, 0, 16000, 13600, 1630L, true)), false));
        return new ProposalSnapshotContent(ProposalSnapshotContent.CURRENT_SCHEMA, 5L, "브랜드만 보는 메모", "수분 크림 60ml 외 1종 공구 제안",
                saleMethod, 14, false,
                new ProposalSnapshotContent.Contact("김민지", "md@purelab.co.kr", "010-1111-2222"),
                new ProposalSnapshotContent.Brand(3L, "퓨어랩", null, "https://purelab.co.kr/", "건성·민감 피부를 위한 보습 브랜드예요.".repeat(30), "누적 판매 12만 개"),
                items, true, "2만원 이상 구매 시 미니 토너 증정",
                new ProposalSnapshotContent.Conditions(1630L, 12720L, 300000,
                        new ProposalSnapshotContent.Period("1월 12일 ~ 1월 18일 (7일)", true), sample),
                new ProposalSnapshotContent.Shipping(0, null, 3000, 3000, 2, 500), note);
    }

    @Test
    @DisplayName("초대판 — 받는 분 · 메시지 · 섹션 6개 · 상품마다 소개 · 진행 조건 · 옵션마다 한 줄 · QR · 끝 두 줄")
    void inviteEdition() {
        String html = template().render(content("수량이 더 필요하면 말씀해 주세요.", true),
                new ProposalPdfTemplate.Edition("@mint.haru", LocalDateTime.of(2026, 12, 15, 1, 0), LocalDateTime.of(2026, 12, 29, 14, 59, 59),
                        "꼭 같이 해요", "https://studio.showroomz.co.kr/invite/7KQ2M9XA", u -> null));
        Document doc = Jsoup.parse(html);
        assertThat(doc.select(".meta").text()).contains("받는 분", "@mint.haru", "2026.12.15", "김민지 · md@purelab.co.kr", "12.29까지");
        assertThat(doc.select(".hi").text()).isEqualTo("꼭 같이 해요");
        assertThat(doc.select("h2").eachText()).containsExactly("01브랜드 소개", "02상품 · 공구가", "03진행 조건", "04배송",
                "05비고", "06회신 방법");
        assertThat(doc.select("h1").text()).isEqualTo("수분 크림 60ml 외 1종 공구 제안");
        assertThat(doc.text()).doesNotContain("브랜드만 보는 메모", "진행 일정", "콘텐츠 가이드");
        assertThat(doc.text()).contains("공구 종료 후 2영업일 이내").doesNotContain("출고");
        // 견본 v0.21 — 리워드율 칸 없음 · 첫 옵션은 상품 줄에, 나머지는 한 줄씩 · 이미지 칸은 줄 수만큼
        assertThat(doc.select(".pt thead th").eachText()).containsExactly("상품", "정가", "공구가", "할인", "1개당 리워드");
        assertThat(doc.select(".pt tbody").get(0).select("tr").eachText()).containsExactly(
                "상품 이미지 수분 크림 60ml단품 28,000 22,400 20% 3,360", "2개 세트 43,200 6,480", "3개 세트 64,000 9,600", "4개 세트 84,800 12,720",
                "세라마이드 5종 보습 크림 피부 자극 테스트 완료");
        assertThat(doc.select(".pt tbody").get(0).select("td.im").attr("rowspan")).isEqualTo("5");
        assertThat(doc.select(".pt tbody").get(1).select("tr")).hasSize(1);
        assertThat(doc.select(".pt tbody").get(1).select("tr").hasClass("one")).isTrue();
        assertThat(doc.select(".pnote")).isEmpty();
        assertThat(doc.text()).doesNotContain("리워드율", "고정 지급비");
        assertThat(doc.select(".kv").text()).contains("판매 리워드 1개당 1,630원 ~ 12,720원", "상품별 금액은 위 표 · 협의할 수 있어요", "원고료(고정 지급) 300,000원", "1월 12일 ~ 1월 18일 (7일)", "제안 수락 후", "수분 크림 60ml 본품 1개",
                "샘플 비용 무료", "쇼룸에서 판매", "제주 · 도서산간 3,000원 추가");
        assertThat(doc.select(".pt .ds")).hasSize(1);
        assertThat(doc.select(".pt .ds").first().wholeText()).isEqualTo("세라마이드 5종 보습 크림\n피부 자극 테스트 완료");
        assertThat(doc.select(".qr svg")).hasSize(1);
        assertThat(doc.select(".tx .u").text()).isEqualTo("studio.showroomz.co.kr/invite/7KQ2M9XA");
        assertThat(doc.select(".tx .ct").text()).contains("010-1111-2222");
        assertThat(doc.select(".nt li")).hasSize(2);
        // 소개는 PDF 에서 앞 300자
        assertThat(doc.select(".kv td").first().text()).endsWith("…");
    }

    @Test
    @DisplayName("스튜디오판 — 담당 칸 · 회신 방법 없음 · 비고가 없으면 번호를 당긴다 · 기한이 없으면 「마감 전까지」")
    void studioEditionAndRenumber() {
        ProposalSnapshotContent c = content(null, false).withoutContact();
        Document doc = Jsoup.parse(template().render(c, new ProposalPdfTemplate.Edition("뷰티 소연", LocalDateTime.now(), null, null, null,
                u -> null)));
        assertThat(doc.select(".meta").text()).doesNotContain("담당자").contains("마감 전까지");
        assertThat(doc.select("h2").eachText()).last().isEqualTo("04배송");
        assertThat(doc.select(".qr")).isEmpty();
        assertThat(doc.select(".pnote")).isEmpty();
        assertThat(doc.select(".hi")).isEmpty();
    }

    @Test
    @DisplayName("유료 샘플은 금액 · 직접 입금 안내 · 샘플이 없으면 비용 줄을 뺀다 · 공구 전용 링크로 판매")
    void sampleFeeAndSaleMethod() {
        Document paid = Jsoup.parse(template().render(content(null, false, ProposalSaleMethod.EXTERNAL_LINK,
                new ProposalSnapshotContent.Sample("ADVANCE", null, 30000)), new ProposalPdfTemplate.Edition(null, LocalDateTime.now(), null,
                null, null, u -> null)));
        assertThat(paid.select(".kv").text()).contains("샘플 비용 30,000원 · 배송비 포함 · 브랜드에 직접 입금", "공구 전용 링크로 판매");
        Document none = Jsoup.parse(template().render(content(null, false, ProposalSaleMethod.SHOWROOM,
                new ProposalSnapshotContent.Sample("NONE", null, null)), new ProposalPdfTemplate.Edition(null, LocalDateTime.now(), null,
                null, null, u -> null)));
        assertThat(none.select(".kv").text()).contains("샘플 제공").doesNotContain("샘플 비용");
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
