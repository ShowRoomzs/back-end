package showroomz.api.admin.settlement.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import showroomz.api.admin.settlement.docs.AdminSettlementControllerDocs;
import showroomz.api.admin.settlement.dto.AdminSettlementBoardDto;
import showroomz.api.admin.settlement.dto.AdminSettlementDto;
import showroomz.api.admin.settlement.service.AdminSettlementBoardService;
import showroomz.api.admin.settlement.service.AdminSettlementCommandService;
import showroomz.api.admin.settlement.service.AdminSettlementPrivacyService;
import showroomz.api.admin.settlement.service.AdminSettlementQueryService;
import showroomz.api.admin.settlement.service.AdminSettlementTodoReader;
import showroomz.api.admin.settlement.type.AdminSettlementSort;
import showroomz.api.admin.settlement.type.AdminSettlementTab;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.domain.settlement.service.SettlementStatementExcel;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.privacy.PrivacyAccess;
import showroomz.global.privacy.PrivacyTarget;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;

@RestController
@RequestMapping("/v1/admin/settlements")
@RequiredArgsConstructor
@PrivacyAccess(value = PrivacyTarget.SETTLEMENT, id = "settlementId")
public class AdminSettlementController implements AdminSettlementControllerDocs {

    private final AdminSettlementQueryService queries;
    private final AdminSettlementCommandService commands;
    private final AdminSettlementPrivacyService privacy;
    private final AdminSettlementBoardService board;

    @Override
    @GetMapping
    public AdminSettlementDto.ListResponse<?> list(@RequestParam(required = false) AdminSettlementTab tab,
                                                   @RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) Long marketId,
                                                   @RequestParam(required = false) Long creatorId,
                                                   @RequestParam(required = false) AdminSettlementSort sort,
                                                   @ModelAttribute PagingRequest paging) {
        return queries.list(tab, keyword, marketId, creatorId, sort, paging);
    }

    @Override
    @GetMapping("/summary")
    public AdminSettlementDto.Summary summary(@RequestParam(required = false) Long marketId) {
        return queries.summary(marketId);
    }

    @Override
    @GetMapping("/todo")
    public PageResponse<AdminSettlementBoardDto.Todo> todos(@RequestParam(required = false) AdminSettlementTodoReader.Kind kind,
                                                            @RequestParam(required = false) Long marketId,
                                                            @ModelAttribute PagingRequest paging,
                                                            @AuthenticationPrincipal UserPrincipal principal) {
        return board.todos(kind, marketId, operator(principal), paging);
    }

    @Override
    @GetMapping("/upcoming")
    public AdminSettlementBoardDto.Upcoming upcoming(@RequestParam(required = false) Long marketId) {
        return board.upcoming(marketId);
    }

    @Override
    @GetMapping("/paid")
    public AdminSettlementBoardDto.PaidResponse paid(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                                     @RequestParam(required = false) Long marketId,
                                                     @RequestParam(required = false) Long creatorId,
                                                     @ModelAttribute PagingRequest paging) {
        return board.paid(month, marketId, creatorId, paging);
    }

    @Override
    @GetMapping("/search")
    public PageResponse<AdminSettlementDto.ListItem> search(@RequestParam String q, @ModelAttribute PagingRequest paging) {
        return queries.search(q, paging);
    }

    @Override
    @GetMapping("/by-thread/{threadId}")
    public AdminSettlementDto.ByThread byThread(@PathVariable Long threadId) {
        return queries.byThread(threadId);
    }

    @Override
    @GetMapping("/{settlementId}")
    public AdminSettlementDto.Detail detail(@PathVariable Long settlementId,
                                            @AuthenticationPrincipal UserPrincipal principal) {
        return queries.detail(settlementId, operator(principal));
    }

    @Override
    @PostMapping("/{settlementId}/privacy-unmask")
    public AdminSettlementDto.Detail unmask(@PathVariable Long settlementId,
                                            @Valid @RequestBody AdminSettlementDto.UnmaskRequest request,
                                            @AuthenticationPrincipal UserPrincipal principal) {
        privacy.unmask(settlementId, operator(principal), request.reason());
        return queries.detail(settlementId, operator(principal));
    }

    @Override
    @PostMapping("/{settlementId}/privacy-lock")
    public ResponseEntity<Void> lock(@PathVariable Long settlementId, @AuthenticationPrincipal UserPrincipal principal) {
        privacy.lock(settlementId, operator(principal));
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/{settlementId}/items")
    public PageResponse<AdminSettlementDto.Item> items(@PathVariable Long settlementId,
                                                       @ModelAttribute PagingRequest paging) {
        return queries.items(settlementId, paging);
    }

    @Override
    @GetMapping("/{settlementId}/tax-documents/{documentId}/download")
    public ResponseEntity<byte[]> downloadTaxDocument(@PathVariable Long settlementId, @PathVariable Long documentId) {
        return queries.downloadTaxDocument(settlementId, documentId).toResponse();
    }

    @Override
    @GetMapping("/{settlementId}/statement.xlsx")
    public ResponseEntity<byte[]> statement(@PathVariable Long settlementId) {
        SettlementStatementExcel.File file = queries.statement(settlementId);
        String encoded = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.parseMediaType(SettlementStatementExcel.CONTENT_TYPE))
                .body(file.content());
    }

    @Override
    @PostMapping("/{settlementId}/payouts/{payoutId}/redistribute")
    public AdminSettlementDto.Detail redistribute(@PathVariable Long settlementId, @PathVariable Long payoutId,
                                                  @Valid @RequestBody AdminSettlementDto.RedistributeRequest request,
                                                  @AuthenticationPrincipal UserPrincipal principal) {
        commands.redistribute(settlementId, payoutId, request.accountSource(), operator(principal));
        return queries.detail(settlementId, operator(principal));
    }

    @Override
    @PostMapping("/{settlementId}/payouts/{payoutId}/manual-complete")
    public AdminSettlementDto.Detail completePayoutManually(@PathVariable Long settlementId, @PathVariable Long payoutId,
                                                            @Valid @RequestBody AdminSettlementDto.ManualPayoutRequest request,
                                                            @AuthenticationPrincipal UserPrincipal principal) {
        commands.completePayoutManually(settlementId, payoutId, request, operator(principal));
        return queries.detail(settlementId, operator(principal));
    }

    @Override
    @PostMapping("/clawbacks/{clawbackNumber}/claim")
    public ResponseEntity<Void> claimClawback(@PathVariable String clawbackNumber,
                                              @Valid @RequestBody AdminSettlementDto.ClawbackClaimRequest request,
                                              @AuthenticationPrincipal UserPrincipal principal) {
        commands.claimClawback(clawbackNumber, request, operator(principal));
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/clawbacks/{clawbackNumber}/recovered")
    public ResponseEntity<Void> recoverClawback(@PathVariable String clawbackNumber,
                                                @Valid @RequestBody AdminSettlementDto.ClawbackRecoveredRequest request,
                                                @AuthenticationPrincipal UserPrincipal principal) {
        commands.recoverClawback(clawbackNumber, request, operator(principal));
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/{settlementId}/tax-documents/{documentId}/verify")
    public AdminSettlementDto.Detail verifyTaxInvoice(@PathVariable Long settlementId, @PathVariable Long documentId,
                                                      @Valid @RequestBody AdminSettlementDto.VerifyRequest request,
                                                      @AuthenticationPrincipal UserPrincipal principal) {
        commands.verifyTaxInvoice(settlementId, documentId, request, operator(principal));
        return queries.detail(settlementId, operator(principal));
    }

    @Override
    @PostMapping("/{settlementId}/tax-documents/{documentId}/cash-receipt-request")
    public AdminSettlementDto.Detail requestCashReceipt(@PathVariable Long settlementId, @PathVariable Long documentId,
                                                        @Valid @RequestBody AdminSettlementBoardDto.CashReceiptRequest request,
                                                        @AuthenticationPrincipal UserPrincipal principal) {
        commands.requestCashReceipt(settlementId, documentId, request.message(), operator(principal));
        return queries.detail(settlementId, operator(principal));
    }

    @Override
    @PostMapping(value = "/{settlementId}/tax-documents/{documentId}/issue",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AdminSettlementDto.Detail issueBrandInvoice(@PathVariable Long settlementId, @PathVariable Long documentId,
                                                       @RequestPart(value = "file", required = false) MultipartFile file,
                                                       @RequestParam(value = "approvalNumber", required = false)
                                                       String approvalNumber,
                                                       @RequestParam(value = "issuedDate", required = false)
                                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issuedDate,
                                                       @AuthenticationPrincipal UserPrincipal principal) {
        commands.issueBrandInvoice(settlementId, documentId, file, approvalNumber, issuedDate, operator(principal));
        return queries.detail(settlementId, operator(principal));
    }

    private Long operator(UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        return principal.getUserId();
    }
}
