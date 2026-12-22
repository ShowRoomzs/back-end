package showroomz.domain.product.type;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** 고시 양식 22종의 칸 규칙 · V254 카테고리 목록이 양식 코드와 맞는지(H2 테스트는 마이그레이션을 돌리지 않는다). */
class ProductNoticeTypeTest {

    @Test
    @DisplayName("22종 · 양식 안에서 키가 겹치지 않는다 · 화장품은 예전 11칸 키 그대로")
    void forms() {
        assertThat(ProductNoticeType.values()).hasSize(22);
        for (ProductNoticeType type : ProductNoticeType.values()) {
            assertThat(type.displayFields()).extracting(ProductNoticeField::key).doesNotHaveDuplicates();
            assertThat(type.getFields()).extracting(ProductNoticeField::label).doesNotHaveDuplicates();
        }
        assertThat(ProductNoticeType.COSMETICS.getFields()).extracting(ProductNoticeField::key).containsExactly(
                "capacityWeight", "mainSpecs", "expirationPeriod", "usageMethod", "manufacturerSeller", "origin",
                "ingredients", "functionalCosmeticApproval", "precautions", "qualityAssurance", "customerServicePhone");
        assertThat(ProductNoticeType.COSMETICS.getFields()).allMatch(ProductNoticeField::required);
    }

    @Test
    @DisplayName("의류 → 패션잡화에서 남는 칸은 제조자 · 제조국 · 품질보증기준 · A/S 책임자(시안 C3)")
    void keptFields() {
        List<String> fashion = ProductNoticeType.FASHION_GOODS.getFields().stream().map(ProductNoticeField::key).toList();
        assertThat(ProductNoticeType.CLOTHING.getFields().stream().filter(f -> fashion.contains(f.key())))
                .extracting(ProductNoticeField::key)
                .containsExactly("manufacturer", "origin", "qualityAssurance", "afterService");
    }

    @Test
    @DisplayName("추가 칸 규칙 — 아동 의류는 KC 필수 · 의약외품은 허가번호 필수 · 사료는 5칸 추가 · 다른 양식에는 영향 없음")
    void extraRules() {
        assertThat(ProductNoticeType.CLOTHING.fieldsFor(ProductNoticeExtraRule.KC_REQUIRED))
                .hasSize(10).anyMatch(f -> f.key().equals("kcCertification") && f.required());
        assertThat(ProductNoticeType.ETC_GOODS.fieldsFor(ProductNoticeExtraRule.PERMIT_REQUIRED))
                .hasSize(5).allMatch(ProductNoticeField::required);
        assertThat(ProductNoticeType.COSMETICS.fieldsFor(ProductNoticeExtraRule.PERMIT_REQUIRED)).hasSize(11);
        assertThat(ProductNoticeType.ETC_GOODS.fieldsFor(ProductNoticeExtraRule.FEED)).hasSize(10);
    }

    @Test
    @DisplayName("V254 — 대 10 · 중 56 · 소 283 · 양식 · 규칙 코드가 모두 enum 에 있고 22종 중 의료기기만 기본값으로 쓰이지 않는다")
    void migrationMatchesEnum() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V254__category_catalog_and_notice_types.sql"));
        assertThat(Pattern.compile("^ {4}\\(\\d+, NULL, '", Pattern.MULTILINE).matcher(sql).results().count()).isEqualTo(10);

        String quoted = "(?:NULL|'[^']*')(?: AS \\w+)?";
        Matcher leaf = Pattern.compile("SELECT (\\d+)(?: AS code)?, (\\d+)(?: AS parent_code)?, '[^']+'(?: AS name)?, \\d+(?: AS ord)?, "
                + "'(\\w+)'(?: AS notice_type)?, (" + quoted + "), " + quoted + ", (" + quoted + ")").matcher(sql);
        int leaves = 0;
        java.util.Set<ProductNoticeType> used = java.util.EnumSet.noneOf(ProductNoticeType.class);
        while (leaf.find()) {
            leaves++;
            assertThat(Integer.parseInt(leaf.group(1)) / 100 * 100).isEqualTo(Integer.parseInt(leaf.group(2)));
            used.add(ProductNoticeType.valueOf(leaf.group(3)));
            code(leaf.group(4)).ifPresent(ProductNoticeType::valueOf);
            code(leaf.group(5)).ifPresent(ProductNoticeExtraRule::valueOf);
        }
        assertThat(leaves).isEqualTo(283);
        assertThat(java.util.EnumSet.complementOf(java.util.EnumSet.copyOf(used)))
                .containsExactly(ProductNoticeType.MEDICAL_DEVICE);
        long middles = Pattern.compile("SELECT \\d+(?: AS code)?, \\d+0000(?: AS parent_code)?, '[^']+'(?: AS name)?, \\d+(?: AS ord)?$",
                Pattern.MULTILINE).matcher(sql).results().count();
        assertThat(middles).isEqualTo(56);
    }

    private static java.util.Optional<String> code(String literal) {
        return literal.startsWith("'") ? java.util.Optional.of(literal.replaceAll("^'([^']*)'.*$", "$1")) : java.util.Optional.empty();
    }
}
