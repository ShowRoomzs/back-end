package showroomz.api.delivery1226;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.product.service.ProductDescriptionSanitizer;
import showroomz.domain.product.type.ProductNoticeField;
import showroomz.domain.product.type.ProductNoticeType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("개발전달 1226 1단계 — 상품 설명 정리 · 고시 칸 · 표준 조항 1.6 마이그레이션")
class Delivery1226Stage1UnitTest {

    @Test
    @DisplayName("AF-57 — 스크립트 · 이벤트 속성 · javascript 링크 · data 이미지 · 화면을 덮는 스타일은 사라지고 두 번 걸러도 같다")
    void sanitizerRemovesActiveContent() {
        String cleaned = ProductDescriptionSanitizer.sanitize("<style>p{}</style><p style=\"position:fixed;top:0;text-align:center\">글</p>"
                + "<a href=\"javascript:alert(1)\">링크</a><img src=\"data:text/html,x\" onerror=\"x()\"><iframe src=\"https://a.b\">속</iframe>"
                + "<span style=\"color:#ff0000;background:url(x)\">빨강</span>");

        assertThat(cleaned).contains("<p style=\"text-align: center\">글</p>", ">링크</a>", "<span style=\"color: #ff0000\">빨강</span>")
                .doesNotContain("javascript", "data:", "onerror", "iframe", "position", "url(", "p{}");
        assertThat(ProductDescriptionSanitizer.sanitize(cleaned)).isEqualTo(cleaned);
    }

    @Test
    @DisplayName("AF-57 — 에디터가 만드는 글 · 제목 · 목록 · https 이미지와 링크는 그대로 남는다")
    void sanitizerKeepsEditorOutput() {
        String cleaned = ProductDescriptionSanitizer.sanitize("<h2>제목</h2><ul><li><strong>굵게</strong></li></ul>"
                + "<img src=\"https://cdn.showroomz.test/a.jpg\" alt=\"사진\"><a href=\"https://showroomz.co.kr\" target=\"_blank\">보기</a>");

        assertThat(cleaned).contains("<h2>제목</h2>", "<li><strong>굵게</strong></li>", "src=\"https://cdn.showroomz.test/a.jpg\"",
                "href=\"https://showroomz.co.kr\"", "noopener");
        assertThat(ProductDescriptionSanitizer.sanitize(null)).isNull();
    }

    @Test
    @DisplayName("AK-15 — 건강기능식품 13칸 · 식품 유형 없음 · 안전 주의 필수 / 살생물제품 11칸은 생활화학제품과 다른 자기 칸")
    void noticeForms() {
        List<ProductNoticeField> health = ProductNoticeType.HEALTH_FOOD.getFields();
        assertThat(health).hasSize(13).extracting(ProductNoticeField::key).contains("expiryStorage").doesNotContain("foodType");
        assertThat(health).filteredOn(f -> f.key().equals("safetyPrecautions")).singleElement().matches(ProductNoticeField::required);
        assertThat(ProductNoticeType.BIOCIDE.getFields()).hasSize(11).extracting(ProductNoticeField::key)
                .contains("biocidalSubstances", "hazardLabel", "biocideApprovalNumber");
    }

    @Test
    @DisplayName("AG-22 · AK-132 — 지금 적용하는 조항(V293 · 1.9)은 28개 조(요약 18줄)를 넣고, 조 제목은 모두 계약서 양식에 있다 · 지난 조항은 지우지 않는다")
    void clauseMigration() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V293__contract_clause_v1_9.sql"));
        String form = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/contracts/draft.html"))).text().replaceAll("\\s", "");

        List<String> summaries = Pattern.compile("^\\(@v, '\\w+', \\d+, (NULL|')", Pattern.MULTILINE).matcher(sql).results()
                .map(m -> m.group(1)).toList();
        assertThat(summaries).hasSize(28);
        assertThat(summaries).filteredOn("'"::equals).hasSize(18);
        List<String> titles = Pattern.compile("^ '(제\\d+조 \\([^']+\\))',$", Pattern.MULTILINE).matcher(sql).results()
                .map(m -> m.group(1)).toList();
        assertThat(titles).hasSize(28).allSatisfy(title -> assertThat(form).contains(title.replaceAll("\\s", "")));
        assertThat(sql).doesNotContainPattern("(?i)delete\\s+from").contains("`status` = 'REVIEW_PENDING'");
    }
}
