package showroomz.api.common.performance.report;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import showroomz.api.admin.contract.service.ContractPdfRenderer;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** 성과 보고서 PDF(63 설계서 5절) — 문서 모델 → HTML → 계약서와 같은 Chromium 렌더러. 저장하지 않고 요청할 때마다 만든다. */
@Component
@RequiredArgsConstructor
public class PerformanceReportPdf {

    private final TemplateEngine templates;
    private final ContractPdfRenderer renderer;

    /** 만들 문서와 파일 이름 — 조회 트랜잭션 안에서 만들고, 그리는 일은 밖에서 한다. */
    public record Source(ReportDocument document, String filename) {
    }

    public record PdfFile(String filename, byte[] content) {

        public ResponseEntity<byte[]> toResponse() {
            String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(content);
        }
    }

    public PdfFile render(Source source) {
        byte[] bytes;
        try {
            bytes = renderer.renderDocument(html(source.document()), source.document().footer());
        } catch (BusinessException e) {
            throw new BusinessException(ErrorCode.PERFORMANCE_REPORT_GENERATION_FAILED);
        }
        if (bytes == null) {
            throw new BusinessException(ErrorCode.PERFORMANCE_REPORT_GENERATION_FAILED);
        }
        return new PdfFile(source.filename(), bytes);
    }

    public String html(ReportDocument document) {
        return templates.process("performance/report", new Context(Locale.KOREAN, Map.of("d", document)));
    }
}
