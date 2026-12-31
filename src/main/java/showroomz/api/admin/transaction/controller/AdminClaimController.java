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
import showroomz.api.admin.transaction.docs.AdminClaimControllerDocs;
import showroomz.api.admin.transaction.dto.AdminTransactionDto;
import showroomz.api.admin.transaction.service.AdminClaimService;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimSort;
import showroomz.domain.order.type.ClaimTab;
import showroomz.domain.order.type.ClaimType;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.privacy.PrivacyAccess;
import showroomz.global.privacy.PrivacyTarget;

import java.time.LocalDate;
import java.util.Set;

@RestController
@RequestMapping("/v1/admin/claims")
@RequiredArgsConstructor
@PrivacyAccess(value = PrivacyTarget.CLAIM, id = "claimId")
public class AdminClaimController implements AdminClaimControllerDocs {

    private final AdminClaimService claimService;

    @Override
    @GetMapping
    public ResponseEntity<PageResponse<AdminTransactionDto.ClaimListItem>> getClaims(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "marketId", required = false) Long marketId,
            @RequestParam(value = "tab", defaultValue = "ALL") ClaimTab tab,
            @RequestParam(value = "types", required = false) Set<ClaimType> types,
            @RequestParam(value = "reason", required = false) ClaimReason reason,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "marketName", required = false) String marketName,
            @RequestParam(value = "consumerName", required = false) String consumerName,
            @RequestParam(value = "sort", required = false) ClaimSort sort,
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "openOnly", defaultValue = "false") boolean openOnly,
            @RequestParam(value = "q", required = false) String q,
            @ModelAttribute PagingRequest pagingRequest) {
        return ResponseEntity.ok(claimService.getClaims(marketId, tab, types, reason, from, to, keyword, marketName,
                consumerName, sort, userId, openOnly, q, AdminOrderController.operatorId(principal), pagingRequest));
    }

    @Override
    @GetMapping("/summary")
    public ResponseEntity<AdminTransactionDto.ClaimSummary> getSummary(
            @RequestParam(value = "marketId", required = false) Long marketId,
            @RequestParam(value = "types", required = false) Set<ClaimType> types,
            @RequestParam(value = "reason", required = false) ClaimReason reason,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(claimService.getSummary(marketId, types, reason, from, to));
    }

    @Override
    @GetMapping("/todo")
    public ResponseEntity<PageResponse<AdminTransactionDto.ClaimTodo>> getTodos(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "sort", required = false) ClaimSort sort,
            @ModelAttribute PagingRequest pagingRequest) {
        return ResponseEntity.ok(claimService.getTodos(sort, AdminOrderController.operatorId(principal), pagingRequest));
    }

    @Override
    @GetMapping("/{claimId}")
    public ResponseEntity<AdminTransactionDto.ClaimDetail> getClaim(@PathVariable Long claimId) {
        return ResponseEntity.ok(claimService.getClaim(claimId));
    }

    @Override
    @PostMapping("/{claimId}/refund-tasks")
    public ResponseEntity<AdminTransactionDto.DisputeAcceptResponse> refundUnanswered(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long claimId,
            @Valid @RequestBody AdminTransactionDto.ClaimRefundRequest request) {
        return ResponseEntity.ok(claimService.refundUnanswered(AdminOrderController.operatorId(principal), claimId, request));
    }

    @Override
    @PostMapping("/{claimId}/dispute-acceptance")
    public ResponseEntity<AdminTransactionDto.DisputeAcceptResponse> acceptDispute(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long claimId,
            @Valid @RequestBody AdminTransactionDto.DisputeAcceptRequest request) {
        return ResponseEntity.ok(claimService.acceptDispute(AdminOrderController.operatorId(principal), claimId, request));
    }

    @Override
    @PostMapping("/{claimId}/inspection/pass")
    public ResponseEntity<AdminTransactionDto.ClaimDetail> passForWithdrawnBrand(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long claimId,
            @RequestParam(value = "faultToSeller", defaultValue = "false") boolean faultToSeller) {
        claimService.passForWithdrawnBrand(AdminOrderController.operatorId(principal), claimId, faultToSeller);
        return ResponseEntity.ok(claimService.getClaim(claimId));
    }

    @Override
    @PostMapping("/{claimId}/inspection/reject")
    public ResponseEntity<AdminTransactionDto.ClaimDetail> rejectForWithdrawnBrand(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long claimId,
            @RequestBody showroomz.api.seller.claim.dto.SellerClaimRejectRequest request) {
        claimService.rejectForWithdrawnBrand(AdminOrderController.operatorId(principal), claimId, request);
        return ResponseEntity.ok(claimService.getClaim(claimId));
    }

    @Override
    @PostMapping("/{claimId}/dispute-rejection")
    public ResponseEntity<AdminTransactionDto.DisputeKeepResponse> keepDispute(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long claimId,
            @Valid @RequestBody AdminTransactionDto.DisputeKeepRequest request) {
        return ResponseEntity.ok(claimService.keepDispute(AdminOrderController.operatorId(principal), claimId, request));
    }
}
