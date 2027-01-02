package showroomz.api.admin.contract.service;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import showroomz.domain.contract.entity.*;
import showroomz.domain.contract.type.*;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class ContractPdfTemplateTest {
    static ContractPdfTemplate template() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/"); resolver.setSuffix(".html"); resolver.setCharacterEncoding("UTF-8");
        TemplateEngine engine = new org.thymeleaf.spring6.SpringTemplateEngine(); engine.setTemplateResolver(resolver);
        return new ContractPdfTemplate(engine);
    }

    static Contract fixture(int items, int fee, boolean review, boolean note, boolean secondary, boolean fixed, boolean business) {
        Seller seller = new Seller("brand@test.local", "", "김담당", "010-1234-5678", LocalDateTime.now());
        seller.setCompanyName("브랜드 회사"); seller.setRepresentativeName("김대표"); seller.setBusinessRegistrationNumber("123-45-67890");
        seller.setBusinessAddress("서울특별시 강남구"); seller.setDetailAddress("123호");
        Creator creator = Creator.builder().realName("김서명").showroomName("인플루언서 쇼룸").showroomAddress("not-a-postal-address")
                .businessType(business ? CreatorBusinessType.BUSINESS : CreatorBusinessType.INDIVIDUAL)
                .businessRegistrationNumber("987-65-43210").businessEmail("creator@test.local").instagramUrl("https://instagram.com/test").build();
        Contract c = Contract.builder().market(new Market(seller, "브랜드", "02-1234-5678")).creator(creator)
                .title("가을 공동구매").contractNumber("CTR-20260923-001").reviewRequestedAt(LocalDateTime.of(2026,9,23,10,0))
                .groupBuyStartAt(LocalDateTime.of(2026,10,1,10,0)).groupBuyEndAt(LocalDateTime.of(2026,10,14,23,59))
                .fixedFeeAmount(fee).fixedFeeTrigger(FixedFeeTrigger.GROUP_BUY_ENDED)
                .contentFeedCount(2).contentReelsCount(1).contentStoryCount(3)
                .brandPreReview(review).note(note ? "첫째 줄 <script>alert(1)</script>\n" + "계약 비고 ".repeat(75) : null)
                .secondaryUseAllowed(secondary).secondaryUsePeriodType(fixed ? SecondaryUsePeriodType.FIXED : SecondaryUsePeriodType.UNLIMITED)
                .secondaryUseMonths(fixed ? 12 : null).build();
        List<ContractItem> rows = new ArrayList<>();
        for (int i = 0; i < items; i++) {
            ContractItem row = ContractItem.builder().productName("계약 상품 " + (i + 1)).regularPrice(32000)
                    .groupBuyPrice(28010).build();
            // 첫 상품은 옵션 둘(단품 200 · 2개 세트 100 = 합계 300), 나머지는 옵션 없는 상품(이름 없는 1행 300).
            row.replaceOptions(i == 0
                    ? List.of(option("단품", 32000, 200), option("2개 세트", 60000, 100))
                    : List.of(option(null, 32000, 300)));
            rows.add(row);
        }
        c.replaceItems(rows);
        c.updateAgreementTerms(false, null, null, null);
        return c;
    }

    private static ContractItemOption option(String name, int regularPrice, int minQuantity) {
        return ContractItemOption.builder().variantName(name).regularPrice(regularPrice).minQuantity(minQuantity).unitReward(4_340).sortOrder(0).build();
    }

    @ParameterizedTest
    @CsvSource({"true,true,true,true,true", "false,false,false,false,false", "true,false,true,false,false", "false,true,true,false,true"})
    void rendersConditionsWithoutSamplesOrUnsafeMarkup(boolean fee, boolean preReview, boolean secondary, boolean fixed, boolean business) {
        String html = template().render(fixture(10, fee ? 1500000 : 0, preReview, true, secondary, fixed, business));
        var doc = Jsoup.parse(html);
        assertThat(doc.select("script")).isEmpty();
        assertThat(doc.text()).contains("CTR-20260923-001", "양식 v1.9", "전자서명 요청에 적힌 기한까지",
                        "관계 법령에서 정한 세율에 따라 원천징수한 세액", "연결 · 소통 스레드로 한다", "공동구매 종료일부터 30일 동안", "지출증빙용 현금영수증", "4,340")
                .doesNotContain("미확정", "미입력", "자문대기", "not-a-postal-address", "CTR-20260813-017", "글로우랩",
                        "3.3%", "대화방", "리워드율", "고정 지급비", "게시 완료 기한");
        // 제5조 옵션 행(양식 v1.6) — 첫 상품 2행 + 나머지 9상품 1행씩. 옵션 없는 상품은 「단품」으로 적는다.
        assertThat(doc.select("tr.opt").size()).isEqualTo(11);
        assertThat(doc.select("tr.opt").get(1).text()).contains("2개 세트", "100");
        assertThat(doc.select("tr.opt").get(2).text()).contains("계약 상품 2", "단품", "300");
        assertThat(doc.select(".ack").size()).isEqualTo(fee ? 1 : 0);
        assertThat(doc.text().contains("일백오십만")).isEqualTo(fee);
        assertThat(doc.select("td.c").eachText()).contains(preReview ? "있음" : "없음", secondary ? "허용" : "불허");
        assertThat(doc.select("td.c").eachText().contains("12개월")).isEqualTo(secondary && fixed);
        assertThat(doc.select("td.c").eachText().contains("무기한")).isEqualTo(secondary && !fixed);
        assertThat(doc.text().contains("해당 없음 (개인)")).isEqualTo(!business);
        assertThat(doc.select("td.c").eachText()).contains("제공 안 함", "—");
        assertThat(doc.text().contains("제28조 비고에 적은 대로")).isEqualTo(secondary);
        assertThat(doc.select(".signpage").text()).contains("서 명 란");
    }

    @Test void zeroFeeAndBlankNoteRemoveCorrespondingClauses() {
        var doc = Jsoup.parse(template().render(fixture(1, 0, false, false, false, true, false)));
        assertThat(doc.text()).contains("제7조 (원고료(고정 지급)) 본 계약에는 원고료(고정 지급)가 없다. 제8조", "불허").doesNotContain("일백오십만");
        assertThat(doc.select(".ack")).isEmpty();
    }

    @Test void printsAgreementTermsAndContractSignedTrigger() {
        Contract c = fixture(1, 1500000, false, false, true, true, false);
        c.updateAgreementTerms(true, "본품 1개 · 미니 1개", 30000, "자사 상세페이지 · 인스타 광고");
        var doc = Jsoup.parse(template().render(c));
        assertThat(doc.select("td.c").eachText()).contains("제공", "30,000원");
        assertThat(doc.text()).contains("본품 1개 · 미니 1개", "따로 정하지 않음",
                FixedFeeTrigger.GROUP_BUY_ENDED.getPrintText());
    }

    /** 제12조 비용(결정 7-111) — 무료 · 값이 없는 예전 계약 · 제공 안 함. */
    @Test void printsSampleFee() {
        Contract c = fixture(1, 0, false, false, false, true, false);
        for (Integer fee : new Integer[]{0, null}) {
            c.updateAgreementTerms(true, "본품 1개", fee, null);
            assertThat(Jsoup.parse(template().render(c)).select("td.c").eachText()).contains("무료");
        }
        c.updateAgreementTerms(false, "본품 1개", 30000, null);
        assertThat(c.getSampleFee()).isNull();
        assertThat(Jsoup.parse(template().render(c)).select("td.c").eachText()).contains("—").doesNotContain("무료", "30,000원");
    }

    /** AG-14 ④ — 새 칸이 생기기 전 계약은 만들지 않고, 무엇이 비었는지 알린다. */
    @Test void refusesToRenderIncompleteContract() {
        Contract c = fixture(1, 0, false, false, false, true, false);
        c.updateAgreementTerms(null, null, null, null);
        assertThatThrownBy(() -> template().render(c)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("샘플 제공").hasMessageNotContaining("원고료(고정 지급)")
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.CONTRACT_PDF_INCOMPLETE);
    }

    /** 비고에 적힌 작업용 글자도 계약서로 나가지 않는다. */
    @Test void refusesWorkingMarksInOutput() {
        Contract c = fixture(1, 0, false, false, false, true, false);
        org.springframework.test.util.ReflectionTestUtils.setField(c, "note", "샘플 [미확정] 협의");
        assertThatThrownBy(() -> template().render(c)).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.CONTRACT_PDF_INCOMPLETE);
    }

    @Test void spellsAmountsWithoutRounding() {
        assertThat(ContractPdfTemplate.koreanAmount(0)).isEqualTo("영");
        assertThat(ContractPdfTemplate.koreanAmount(1500000)).isEqualTo("일백오십만");
        assertThat(ContractPdfTemplate.koreanAmount(10000000)).isEqualTo("일천만");
        assertThat(ContractPdfTemplate.koreanAmount(10001)).isEqualTo("일만일");
    }
}
