package showroomz.api.creator.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import showroomz.api.common.settlement.service.SettlementEvidenceUploads;
import showroomz.api.creator.settlement.dto.CreatorSettlementDto;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.service.SettlementTaxDocumentService;
import showroomz.global.config.properties.SettlementProperties;

import java.time.LocalDateTime;

/**
 * 스튜디오 쓰기 — 사업자 세금계산서 파일 제출(44 스튜디오 설계서 3-1 · 개편정리 2026-12-09 2-1 승인번호 입력 폐기). 소유 검사 · 첨부 검증만 하고 도메인 서비스
 * ({@link SettlementTaxDocumentService#submitCreatorInvoice})를 부른다. 조정 요청 · 응답은 이슈 스레드 API 다.
 */
@Service
@RequiredArgsConstructor
public class CreatorSettlementCommandService {

    private final CreatorSettlementQueryService queryService;
    private final SettlementTaxDocumentService taxDocumentService;
    private final CreatorSettlementBlocks blocks;
    private final SettlementProperties properties;

    public CreatorSettlementDto.TaxInvoiceSubmitResponse submitTaxInvoice(String creatorEmail, Long settlementId,
                                                                          MultipartFile attachment) {
        Creator me = queryService.resolveCreator(creatorEmail);
        SettlementTaxDocumentService.Attachment file = SettlementEvidenceUploads.read(attachment,
                properties.getTaxInvoiceAttachmentMaxBytes());
        SettlementTaxDocument submitted = taxDocumentService.submitCreatorInvoice(settlementId, me.getId(), file,
                LocalDateTime.now());
        return new CreatorSettlementDto.TaxInvoiceSubmitResponse(settlementId,
                blocks.taxInvoiceAfterSubmit(settlementId, submitted));
    }

    /**
     * 간이과세자(세금계산서 발급 불가) 현금영수증 파일 제출(개편정리 업데이트 2026-12-10 2-2) — 세금계산서와 같은 업로드 규칙(PDF · JPG · PNG ·
     * 10MB). 브랜드가 확인하고, 제출일 + 2영업일 끝까지 반려가 없으면 자동 확인된다.
     */
    public CreatorSettlementDto.CashReceiptSubmitResponse submitCashReceipt(String creatorEmail, Long settlementId,
                                                                            MultipartFile attachment) {
        Creator me = queryService.resolveCreator(creatorEmail);
        SettlementTaxDocumentService.Attachment file = SettlementEvidenceUploads.read(attachment,
                properties.getTaxInvoiceAttachmentMaxBytes());
        SettlementTaxDocument submitted = taxDocumentService.submitCreatorCashReceipt(settlementId, me.getId(), file,
                LocalDateTime.now());
        return new CreatorSettlementDto.CashReceiptSubmitResponse(settlementId,
                blocks.cashReceiptAfterSubmit(settlementId, submitted));
    }
}
