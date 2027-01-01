package showroomz.api.common.performance;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.admin.contract.service.ContractPdfRenderer;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.repository.ContractItemRepository;
import showroomz.domain.groupbuy.type.GroupBuyPostReviewStatus;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.post.entity.PostImpression;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.product.entity.ProductDetailView;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.product.repository.ProductDetailViewRepository;
import showroomz.domain.product.type.ProductDetailViewSource;
import showroomz.domain.showroom.entity.ShowroomVisit;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;
import showroomz.domain.showroom.type.ShowroomVisitSource;

import javax.imageio.ImageIO;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 개발전달 1220 6단계 — 성과 보고서 PDF · 콘텐츠 성과(날짜 · 시간대) · 옵션별 판매(63 성과보고서 설계서).
 *
 * <p>크림 27,200 × 4건(그중 2건은 두 번째 옵션) · 세럼 24,000 × 2건 · 공구 3일. 렌더러는 목이라 넘겨받은 HTML 로 내용을 본다.
 * 실제 Chromium 렌더는 {@code contract-pdf} 태그 테스트가 본다(산출물 {@code build/performance-report}).
 */
@DisplayName("[통합] 1220 6단계 — 성과 보고서 · 일자별 · 옵션별")
class PerformanceReportIntegrationTest extends SettlementTestSupport {

    private static final byte[] PDF = "%PDF-1.4 report".getBytes(StandardCharsets.US_ASCII);

    @Autowired private PostImpressionRepository impressions;
    @Autowired private ShowroomVisitRepository visits;
    @Autowired private ProductDetailViewRepository productViews;
    @Autowired private ContractItemRepository contractItems;

    // ------------------------------------------------------------------ 시드

    private Long secondOption;

    private void sell() {
        Long postId = seedPost(groupBuy.getId(), GroupBuyPostReviewStatus.APPROVED, false).getPostId();
        LocalDateTime start = LocalDateTime.now().minusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusDays(1).withHour(23);
        secondOption = inTransaction(() -> productVariantRepository.save(new ProductVariant(cream, "대용량 100ml",
                cream.getRegularPrice(), cream.getRegularPrice(), 10, false)).getVariantId());
        List<OrderDeliveryGroup> groups = new ArrayList<>();
        for (ProductVariant v : List.of(creamVariant, creamVariant, creamVariant, creamVariant, serumVariant, serumVariant)) {
            groups.add(confirmedGroup(v, 1));
        }
        for (int i = 0; i < groups.size(); i++) {
            Long id = groups.get(i).getId();
            jdbc.update("UPDATE orders SET paid_at = ? WHERE order_id = "
                            + "(SELECT order_id FROM order_delivery_group WHERE delivery_group_id = ?)",
                    i < 4 ? start.plusHours(1).plusMinutes(i) : start.plusDays(1).plusHours(11), id);
            if (i < 3) {
                jdbc.update("UPDATE order_delivery_group SET attributed_post_id = ? WHERE delivery_group_id = ?", postId, id);
            }
            if (i < 2) {
                jdbc.update("UPDATE order_product SET variant_id = ?, option_name = '대용량 100ml' WHERE delivery_group_id = ?",
                        secondOption, id);
            }
        }
        endGroupBuy();
        jdbc.update("UPDATE group_buy SET start_at = ?, end_at = ?, ended_at = ? WHERE group_buy_id = ?", start, end, end,
                groupBuy.getId());
        inTransaction(() -> {
            var creatorRef = creatorRepository.findById(creator.getId()).orElseThrow();
            var post = postRepository.findById(postId).orElseThrow();
            for (int i = 0; i < 5; i++) {
                LocalDateTime at = i < 3 ? start.plusHours(2) : start.plusDays(1).plusHours(3);
                impressions.save(new PostImpression(post, creator.getId(), null, "d:v" + i, at));
                visits.save(new ShowroomVisit(creatorRef, null, "d:v" + i, ShowroomVisitSource.DIRECT, at));
                productViews.save(new ProductDetailView(cream.getProductId(), groupBuy.getId(), creator.getId(), null,
                        "d:v" + i, ProductDetailViewSource.POST, postId, at));
            }
            return null;
        });
    }

    private void settleAll() {
        var s = generate(LocalDateTime.now().withNano(0));
        confirm(s);
    }

    private void saveCosts(Long creamCost, Long serumCost) throws Exception {
        List<ContractItem> items = contractItems.findWithProductByContractIds(List.of(groupBuy.getContract().getId()));
        List<Map<String, Object>> lines = new ArrayList<>();
        for (ContractItem item : items) {
            Map<String, Object> line = new HashMap<>();
            line.put("contractItemId", item.getId());
            line.put("unitCost", item.getProduct().getProductId().equals(cream.getProductId()) ? creamCost : serumCost);
            lines.add(line);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("items", lines);
        body.put("packagingCost", 2_000L);
        body.put("shippingCost", 6_000L);
        mockMvc.perform(put(sellerDetail() + "/cost").header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body))).andExpect(status().isOk());
    }

    private String sellerDetail() {
        return "/v1/seller/performance/group-buys/" + groupBuy.getId();
    }

    private String creatorDetail() {
        return "/v1/creator/performance/" + groupBuy.getId();
    }

    private ResultActions sellerReport(boolean profitability) throws Exception {
        return mockMvc.perform(get(sellerDetail() + "/report").param("includeProfitability", String.valueOf(profitability))
                .header(HttpHeaders.AUTHORIZATION, brandToken));
    }

    private String capturedHtml() {
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(renderer, atLeastOnce()).renderDocument(html.capture(), anyString());
        return html.getValue();
    }

    private static long sum(JsonNode rows, String field) {
        long total = 0;
        for (JsonNode row : rows) {
            total += row.path(field).asLong();
        }
        return total;
    }

    private JsonNode creamRow(JsonNode detail, String path) {
        for (JsonNode row : detail.at(path)) {
            if (row.path("productId").asLong() == cream.getProductId()) {
                return row;
            }
        }
        throw new AssertionError("크림 행 없음");
    }

    // ------------------------------------------------------------------ 상세 — 날짜 · 옵션

    @Test
    @DisplayName("날짜별 · 시간대별 합 = 전체 값 · 옵션 합 = 상품 값 · 양쪽 화면이 같은 숫자")
    void dailyAndOptionsAddUp() throws Exception {
        sell();
        settleAll();
        JsonNode seller = json(sellerGet(sellerDetail()).andExpect(status().isOk()));
        JsonNode mine = json(creatorGet(creatorDetail()).andExpect(status().isOk()));
        assertThat(mine.at("/daily")).isEqualTo(seller.at("/daily"));

        JsonNode days = seller.at("/daily/days");
        assertThat(days).hasSize(2);
        assertThat(sum(days, "orders")).isEqualTo(6);
        assertThat(sum(days, "postOrders")).isEqualTo(3);
        assertThat(sum(days, "postImpressions")).isEqualTo(5);
        assertThat(sum(days, "confirmedSales")).isEqualTo(4 * 27_200 + 2 * 24_000);
        for (JsonNode day : days) {
            assertThat(day.at("/hours")).hasSize(24);
            assertThat(sum(day.at("/hours"), "orders")).isEqualTo(day.at("/orders").asLong());
            assertThat(sum(day.at("/hours"), "postImpressions")).isEqualTo(day.at("/postImpressions").asLong());
        }
        assertThat(seller.at("/traffic/post/info/title").asText()).isNotBlank();
        assertThat(seller.at("/report/available").asBoolean()).isTrue();
        assertThat(seller.at("/report/profitabilityAvailable").asBoolean()).isFalse();

        JsonNode row = creamRow(mine, "/sales/products");
        assertThat(row.at("/options")).hasSize(2);
        assertThat(sum(row.at("/options"), "confirmedQuantity")).isEqualTo(4);
        assertThat(sum(row.at("/options"), "confirmedAmount")).isEqualTo(row.at("/confirmedAmount").asLong());
        assertThat(sum(row.at("/options"), "rewardAmount")).isEqualTo(row.at("/rewardAmount").asLong());
    }

    // ------------------------------------------------------------------ 보고서

    @Test
    @DisplayName("정산 완료 전에는 양쪽 다 409 · 남의 공구는 404")
    void notReady() throws Exception {
        sell();
        generate(LocalDateTime.now().withNano(0));                      // 정산 확인 중
        sellerReport(false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERFORMANCE_REPORT_NOT_READY"));
        creatorGet(creatorDetail() + "/report").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERFORMANCE_REPORT_NOT_READY"));
        sellerGet("/v1/seller/performance/group-buys/9999999/report").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("파트너판 — 원가 미입력이면 수익성 409 · 입력하면 수익성 쪽 포함 · 파일명 · 저장 안 함 · 렌더 실패 503")
    void sellerReportContent() throws Exception {
        sell();
        settleAll();
        doReturn(PDF).when(renderer).renderDocument(anyString(), anyString());

        sellerReport(true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERFORMANCE_REPORT_COST_REQUIRED"));
        sellerReport(false).andExpect(status().isOk()).andExpect(content().bytes(PDF))
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.endsWith("_" + groupBuy.getGroupBuyNumber() + ".pdf")));
        assertThat(capturedHtml()).contains("공구 개요", "전환 단계", "일자별 추이", "대용량 100ml", "156,800")
                .doesNotContain("부자재비");

        // 일부 상품만 원가를 넣어도 된다 — 빠진 상품을 적는다(12-26 요청 3-12)
        saveCosts(10_000L, null);
        assertThat(json(sellerGet(sellerDetail())).at("/report/profitabilityAvailable").asBoolean()).isTrue();
        sellerReport(true).andExpect(status().isOk());
        assertThat(capturedHtml()).contains("부자재비", "원가를 입력하지 않은 상품");

        saveCosts(10_000L, 9_000L);
        sellerReport(true).andExpect(status().isOk());
        assertThat(capturedHtml()).contains("부자재비").doesNotContain("원가를 입력하지 않은 상품");

        doThrow(new showroomz.global.error.exception.BusinessException(
                showroomz.global.error.exception.ErrorCode.CONTRACT_PDF_GENERATION_FAILED))
                .when(renderer).renderDocument(anyString(), anyString());
        sellerReport(false).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PERFORMANCE_REPORT_GENERATION_FAILED"));
    }

    @Test
    @DisplayName("스튜디오판 — 리워드 · 제16조 고지가 있고 원가 · ROAS · 배송 품질은 없다 · 30명 미만은 분포 비공개")
    void creatorReportContent() throws Exception {
        sell();
        saveCostsAfterSettle();
        doReturn(PDF).when(renderer).renderDocument(anyString(), anyString());
        creatorGet(creatorDetail() + "/report").andExpect(status().isOk()).andExpect(content().bytes(PDF));
        assertThat(capturedHtml()).contains("리워드", "제16조", "30명")
                .doesNotContain("ROAS", "부자재비", "발송 지연", "취소 사유");
    }

    private void saveCostsAfterSettle() throws Exception {
        settleAll();
        saveCosts(10_000L, 9_000L);
    }

    @Test
    @Tag("contract-pdf")
    @DisplayName("실제 Chromium 렌더 — A4 · 쪽마다 꼬리말 · 글꼴 포함")
    void rendersWithChromium() throws Exception {
        sell();
        saveCostsAfterSettle();
        doReturn(PDF).when(renderer).renderDocument(anyString(), anyString());
        sellerReport(true).andExpect(status().isOk());
        renderPdf("partner", capturedHtml());
        creatorGet(creatorDetail() + "/report").andExpect(status().isOk());
        renderPdf("studio", capturedHtml());
    }

    private static void renderPdf(String name, String html) throws Exception {
        Path dir = Files.createDirectories(Path.of("build", "performance-report"));
        Files.writeString(dir.resolve(name + ".html"), html);
        byte[] bytes = new ContractPdfRenderer("").renderDocument(html, "SHOWROOMZ · 테스트 · 대외비");
        Files.write(dir.resolve(name + ".pdf"), bytes);
        try (var pdf = Loader.loadPDF(bytes)) {
            int total = pdf.getNumberOfPages();
            assertThat(total).isBetween(2, 8);
            PDFRenderer image = new PDFRenderer(pdf);
            for (int i = 0; i < total; i++) {
                PDFTextStripper text = new PDFTextStripper();
                text.setStartPage(i + 1);
                text.setEndPage(i + 1);
                assertThat(text.getText(pdf).replaceAll("\\s+", " ")).contains("대외비", (i + 1) + " / " + total);
                assertThat(pdf.getPage(i).getMediaBox().getWidth()).isBetween(594f, 597f);
                for (var font : pdf.getPage(i).getResources().getFontNames()) {
                    assertThat(pdf.getPage(i).getResources().getFont(font).isEmbedded()).isTrue();
                }
                ImageIO.write(image.renderImageWithDPI(i, 90), "png", dir.resolve(name + "-p" + (i + 1) + ".png").toFile());
            }
        }
    }
}
