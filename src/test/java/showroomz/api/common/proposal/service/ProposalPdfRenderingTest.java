package showroomz.api.common.proposal.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import showroomz.api.admin.contract.service.ContractPdfRenderer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 Chromium 으로 제안서 PDF 렌더(61 설계서 8-2) — contractPdfTest 태스크에서 돈다. */
@Tag("contract-pdf")
class ProposalPdfRenderingTest {

    @Test
    void rendersInviteEditionWithFooter() throws Exception {
        var c = ProposalPdfTemplateTest.content("수량이 더 필요하면 말씀해 주세요.", true);
        String html = ProposalPdfTemplateTest.template().render(c, new ProposalPdfTemplate.Edition("@mint.haru", LocalDateTime.now(),
                LocalDateTime.now().plusDays(14), "꼭 같이 해요", "https://studio.showroomz.co.kr/invite/7KQ2M9XA", u -> null));
        byte[] bytes = new ContractPdfRenderer("").renderDocument(html, "퓨어랩 · " + c.name());
        Path artifact = Path.of("build", "contract-pdf", "proposal-invite.pdf");
        Files.createDirectories(artifact.getParent());
        Files.write(artifact, bytes);
        try (var pdf = Loader.loadPDF(bytes)) {
            String text = new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
            int total = pdf.getNumberOfPages();
            assertThat(text).contains("수분 크림 60ml 외 1종 공구 제안", "회신 방법", "퓨어랩 · 수분 크림 60ml 외 1종 공구 제안", "1 / " + total);
        }
    }
}
