package showroomz.api.admin.transaction.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.admin.transaction.docs.AdminRefundControllerDocs;
import showroomz.api.admin.transaction.dto.AdminTransactionDto;
import showroomz.api.admin.transaction.service.AdminRefundService;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.privacy.PrivacyAccess;
import showroomz.global.privacy.PrivacyTarget;

import java.time.LocalDate;

@RestController
@RequestMapping("/v1/admin/refunds")
@RequiredArgsConstructor
@PrivacyAccess(value = PrivacyTarget.REFUND, id = "refundTaskId")
public class AdminRefundController implements AdminRefundControllerDocs {

    private final AdminRefundService refundService;

    @Override
    @GetMapping
    public ResponseEntity<PageResponse<AdminTransactionDto.RefundItem>> getRefunds(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "view", required = false) AdminTransactionDto.RefundView view,
            @RequestParam(value = "tab", required = false) AdminTransactionDto.RefundTab tab,
            @RequestParam(value = "route", required = false) AdminTransactionDto.RefundRoute route,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "sort", required = false) AdminTransactionDto.RefundSort sort,
            @RequestParam(value = "days", required = false) Integer days,
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "marketId", required = false) Long marketId,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "delayedOnly", defaultValue = "false") boolean delayedOnly,
            @ModelAttribute PagingRequest pagingRequest) {
        if (view != null || (q != null && !q.isBlank())) {
            return ResponseEntity.ok(refundService.getRefundsByView(view == null ? AdminTransactionDto.RefundView.ALL : view,
                    new AdminRefundService.RefundFilter(route, marketId, from, to, q, userId, delayedOnly), sort,
                    AdminOrderController.operatorId(principal), pagingRequest));
        }
        return ResponseEntity.ok(refundService.getRefunds(tab, route, keyword, sort, days, userId, delayedOnly, pagingRequest));
    }

    @Override
    @GetMapping("/summary")
    public ResponseEntity<AdminTransactionDto.RefundSummary> getSummary(
            @RequestParam(value = "days", required = false) Integer days,
            @RequestParam(value = "route", required = false) AdminTransactionDto.RefundRoute route,
            @RequestParam(value = "marketId", required = false) Long marketId,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "delayedOnly", defaultValue = "false") boolean delayedOnly) {
        return ResponseEntity.ok(refundService.getSummary(days, new AdminRefundService.RefundFilter(route, marketId, from, to, q,
                userId, delayedOnly)));
    }

    @Override
    @GetMapping("/{refundTaskId}")
    public ResponseEntity<AdminTransactionDto.RefundDetail> getRefund(@PathVariable Long refundTaskId) {
        return ResponseEntity.ok(refundService.getRefund(refundTaskId));
    }

    @Override
    @PostMapping("/{refundTaskId}/void")
    public ResponseEntity<AdminTransactionDto.RefundItem> voidRefund(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long refundTaskId,
            @Valid @RequestBody AdminTransactionDto.RefundVoidRequest request) {
        return ResponseEntity.ok(refundService.voidRefund(AdminOrderController.operatorId(principal), refundTaskId, request));
    }

    @Override
    @PostMapping("/{refundTaskId}/manual-complete")
    public ResponseEntity<AdminTransactionDto.RefundItem> recordManual(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long refundTaskId,
            @Valid @RequestBody AdminTransactionDto.RefundManualCompleteRequest request) {
        return ResponseEntity.ok(refundService.recordManual(AdminOrderController.operatorId(principal), refundTaskId, request));
    }

    @Override
    @PostMapping("/{refundTaskId}/transfer-complete")
    public ResponseEntity<AdminTransactionDto.RefundItem> completeTransfer(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long refundTaskId,
            @Valid @RequestBody AdminTransactionDto.RefundTransferCompleteRequest request) {
        return ResponseEntity.ok(refundService.completeTransfer(AdminOrderController.operatorId(principal), refundTaskId,
                request));
    }

    @Override
    @PostMapping("/{refundTaskId}/account-request")
    public ResponseEntity<AdminTransactionDto.RefundDetail> rerequestAccount(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long refundTaskId,
            @Valid @RequestBody AdminTransactionDto.RefundAccountRerequest request) {
        return ResponseEntity.ok(refundService.rerequestAccount(AdminOrderController.operatorId(principal), refundTaskId, request));
    }

    @Override
    @PostMapping("/{refundTaskId}/execute")
    public ResponseEntity<AdminTransactionDto.RefundExecuteResponse> execute(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long refundTaskId) {
        return ResponseEntity.ok(refundService.execute(AdminOrderController.operatorId(principal), refundTaskId));
    }
}
