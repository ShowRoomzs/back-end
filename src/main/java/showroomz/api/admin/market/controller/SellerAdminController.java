package showroomz.api.admin.market.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import showroomz.api.admin.market.DTO.AdminMarketDto;
import showroomz.api.admin.market.DTO.AdminSellerDetailResponse;
import showroomz.api.admin.market.DTO.UpdateReviewMemoRequest;
import showroomz.api.admin.market.docs.AdminMarketControllerDocs;
import showroomz.api.admin.market.service.AdminSellerService;
import showroomz.api.admin.market.service.AdminService;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.seller.auth.DTO.SellerDto;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.privacy.PrivacyAccess;
import showroomz.global.privacy.PrivacyTarget;

@RestController
@RequestMapping("/v1/admin")
@RequiredArgsConstructor
@PrivacyAccess(value = PrivacyTarget.SELLER_APPLICATION, id = "applicationId")
public class SellerAdminController implements AdminMarketControllerDocs {

    private final AdminService adminService;
    private final AdminSellerService adminSellerService;

    @Override
    @GetMapping("/sellers/applications")
    public ResponseEntity<AdminMarketDto.ApplicationListResponse> getMarketApplications(
            @ModelAttribute PagingRequest pagingRequest,
            @ModelAttribute AdminMarketDto.SearchCondition searchCondition) {
        
        // 정렬 기준: 신청서 생성일 최신순
        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt");
        Pageable pageable = pagingRequest.toPageable(sort);
        
        AdminMarketDto.ApplicationListResponse response = 
                adminService.getMarketApplications(searchCondition, pageable);
        
        return ResponseEntity.ok(response);
    }

    @Override
    @GetMapping("/sellers/applications/{applicationId}")
    public ResponseEntity<AdminSellerDetailResponse> getMarketDetail(
            @PathVariable("applicationId") Long applicationId) {

        AdminSellerDetailResponse response = adminSellerService.getApplicationDetail(applicationId);
        return ResponseEntity.ok(response);
    }

    @Override
    @PatchMapping("/sellers/{sellerId}/status")
    public ResponseEntity<Void> updateSellerStatus(
            @PathVariable("sellerId") Long sellerId,
            @RequestBody SellerDto.UpdateStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        SellerStatus status;
        try {
            status = SellerStatus.valueOf(request.getStatus().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }

        if (principal == null || principal.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }

        adminService.updateAdminStatus(
                sellerId,
                status,
                request.getRejectionReasonType(),
                request.getRejectionReasonDetail(),
                principal.getUserId()
        );
        
        return ResponseEntity.noContent().build();
    }

    @Override
    @PatchMapping("/sellers/{sellerId}/review-memo")
    public ResponseEntity<Void> updateReviewMemo(
            @PathVariable("sellerId") Long sellerId,
            @Valid @RequestBody UpdateReviewMemoRequest request) {

        adminService.updateReviewMemo(sellerId, request.getReviewMemo());
        return ResponseEntity.noContent().build();
    }
}
