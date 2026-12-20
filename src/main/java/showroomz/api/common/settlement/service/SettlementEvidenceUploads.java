package showroomz.api.common.settlement.service;

import org.springframework.web.multipart.MultipartFile;
import showroomz.domain.settlement.port.SettlementTaxDocumentStorage;
import showroomz.domain.settlement.service.SettlementTaxDocumentService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * 사업자 인플루언서 세금계산서 파일 검증(개편정리 2026-12-09 2-1) — PDF · JPG · PNG 1개 · 상한
 * {@code settlement.tax-invoice-attachment-max-bytes}(10MB). 타입 헤더 · 확장자를 믿지 않고 파일 머리로 판정한다. 브랜드 발행본은 PDF 만
 * 받는다({@link SettlementPdfUploads}).
 */
public final class SettlementEvidenceUploads {

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private SettlementEvidenceUploads() {
    }

    /** @return 빈 파일이면 null — 필수 여부는 호출자가 정한다 */
    public static SettlementTaxDocumentService.Attachment read(MultipartFile file, long maxBytes) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > maxBytes) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "파일은 %dMB 까지 올릴 수 있습니다.".formatted(maxBytes / (1024 * 1024)));
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "파일을 읽을 수 없습니다.");
        }
        String contentType = detect(bytes);
        if (contentType == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "PDF · JPG · PNG 파일만 올릴 수 있습니다.");
        }
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()
                ? "tax-invoice." + SettlementTaxDocumentStorage.extensionOf(contentType) : file.getOriginalFilename();
        return new SettlementTaxDocumentService.Attachment(name, bytes, contentType);
    }

    static String detect(byte[] bytes) {
        if (startsWith(bytes, PDF_MAGIC)) {
            return SettlementTaxDocumentStorage.PDF;
        }
        if (startsWith(bytes, JPEG_MAGIC)) {
            return SettlementTaxDocumentStorage.JPEG;
        }
        if (startsWith(bytes, PNG_MAGIC)) {
            return SettlementTaxDocumentStorage.PNG;
        }
        return null;
    }

    private static boolean startsWith(byte[] bytes, byte[] magic) {
        return bytes.length >= magic.length && Arrays.equals(Arrays.copyOf(bytes, magic.length), magic);
    }
}
