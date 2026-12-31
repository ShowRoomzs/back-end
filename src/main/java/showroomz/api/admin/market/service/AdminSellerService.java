package showroomz.api.admin.market.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import showroomz.api.admin.common.PreviousRejection;
import showroomz.api.admin.market.DTO.AdminSellerDetailResponse;
import showroomz.api.admin.market.DTO.AdminSellerDetailResponse.ProcessingHistoryItem;
import showroomz.api.admin.market.type.RejectionReasonType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.history.entity.SellerApplicationHistory;
import showroomz.domain.history.repository.SellerApplicationHistoryRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.seller.entity.SellerApplication;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.BusinessRegistrationNumberHasher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminSellerService {

    private final showroomz.domain.common.AdminDuePolicy duePolicy;
    private final SellerRepository sellerRepository;
    private final SellerApplicationRepository sellerApplicationRepository;
    private final SellerApplicationHistoryRepository sellerApplicationHistoryRepository;

    public AdminSellerDetailResponse getApplicationDetail(Long applicationId) {
        SellerApplication application = sellerApplicationRepository.findById(applicationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));

        Seller seller = application.getSeller();
        if (seller.getRoleType() != RoleType.SELLER) {
            throw new BusinessException(ErrorCode.ACCOUNT_ROLE_MISMATCH);
        }

        boolean rejected = application.getStatus() == SellerStatus.REJECTED;

        return AdminSellerDetailResponse.builder()
                .applicationId(application.getId())
                .sellerId(seller.getId())
                .email(rejected ? null : seller.getEmail())
                .marketName(application.getMarketName())
                .csNumber(application.getCsNumber())
                .sellerName(application.getSellerName())
                .status(application.getStatus().name())
                .rejectionReason(application.getRejectReason())
                .rejectionReasonDetail(application.getRejectReasonDetail())
                .noticeSent(application.noticeSent())
                .businessType(application.getBusinessType())
                .representativeName(application.getRepresentativeName())
                .representativeContact(application.getRepresentativeContact())
                .businessCompanyName(application.getCompanyName())
                .businessRegistrationNumber(rejected ? null : application.getBusinessRegistrationNumber())
                .previousRejections(previousRejections(application, rejected))
                .businessCategory(application.getBusinessCondition())
                .businessAddress(application.getBusinessAddress())
                .businessDetailAddress(application.getDetailAddress())
                .taxEmail(application.getTaxEmail())
                .businessLicenseImageUrl(application.getBusinessLicenseImageUrl())
                .mailOrderLicenseImageUrl(application.getMailOrderRegImageUrl())
                .mailOrderSalesNumber(application.getMailOrderRegNumber())
                .settlementBankName(application.getBankName())
                .accountHolderName(application.getAccountHolder())
                .accountNumber(application.getAccountNumber())
                .bankBookImageUrl(application.getBankbookImageUrl())
                .applicationDate(application.getCreatedAt())
                .processedDate(application.getProcessedAt())
                .dueAt(application.getStatus() == SellerStatus.PENDING ? duePolicy.reviewDueAt(application.getCreatedAt()) : null)
                .overdue(application.getStatus() == SellerStatus.PENDING && showroomz.domain.common.AdminDuePolicy.isOverdue(
                        duePolicy.reviewDueAt(application.getCreatedAt()), java.time.LocalDateTime.now()))
                .processorLoginId(resolveProcessorLoginId(application))
                .processingHistory(buildProcessingHistory(seller.getId()))
                .reviewMemo(seller.getReviewMemo())
                .build();
    }

    /**
     * 이전 반려 이력(12-03 수정요청 A-1 · A-2) — 사업자등록번호 해시가 같은 다른 반려 신청. 반려된 신청은 번호가 이미 해시라 그대로,
     * 아니면 원문을 해시해서 찾는다. 참고 표시만 하고 막지 않는다.
     */
    private List<PreviousRejection> previousRejections(SellerApplication application, boolean rejected) {
        String number = application.getBusinessRegistrationNumber();
        String hash = rejected ? number : BusinessRegistrationNumberHasher.hash(number);
        if (hash == null || hash.isBlank()) {
            return List.of();
        }
        return sellerApplicationRepository.findRejectedByBusinessRegistrationNumberHash(hash, application.getId()).stream()
                .map(previous -> new PreviousRejection(
                        previous.getId(),
                        previous.getProcessedAt(),
                        previous.getRejectReason(),
                        Arrays.stream(RejectionReasonType.values())
                                .filter(type -> type.name().equals(previous.getRejectReason()))
                                .map(RejectionReasonType::getDescription)
                                .findFirst().orElse(previous.getRejectReason()),
                        previous.getRejectReasonDetail()))
                .toList();
    }

    private String resolveProcessorLoginId(SellerApplication application) {
        if (application.getStatus() != SellerStatus.APPROVED
                && application.getStatus() != SellerStatus.REJECTED) {
            return null;
        }

        Long processedBy = sellerApplicationHistoryRepository
                .findByApplication_IdOrderByCreatedAtAsc(application.getId())
                .stream()
                .filter(h -> h.getNewStatus() == SellerStatus.APPROVED
                        || h.getNewStatus() == SellerStatus.REJECTED)
                .reduce((first, second) -> second)
                .map(SellerApplicationHistory::getProcessedBy)
                .orElse(null);

        if (processedBy == null) {
            return null;
        }

        return sellerRepository.findById(processedBy)
                .map(Seller::getEmail)
                .orElse(null);
    }

    private List<ProcessingHistoryItem> buildProcessingHistory(Long sellerId) {
        List<ProcessingHistoryItem> history = new ArrayList<>();

        List<SellerApplication> applications =
                sellerApplicationRepository.findBySeller_IdOrderByCreatedAtAsc(sellerId);

        for (SellerApplication application : applications) {
            history.add(ProcessingHistoryItem.builder()
                    .type("APPLICATION_RECEIVED")
                    .label("신청 접수")
                    .processedAt(application.getCreatedAt())
                    .build());
        }

        List<SellerApplicationHistory> statusHistories =
                sellerApplicationHistoryRepository.findBySellerIdOrderByCreatedAtAsc(sellerId);

        for (SellerApplicationHistory statusHistory : statusHistories) {
            if (statusHistory.getNewStatus() == SellerStatus.APPROVED) {
                history.add(ProcessingHistoryItem.builder()
                        .type("APPLICATION_APPROVED")
                        .label("신청 승인")
                        .processedAt(statusHistory.getCreatedAt())
                        .build());
            } else if (statusHistory.getNewStatus() == SellerStatus.REJECTED) {
                history.add(ProcessingHistoryItem.builder()
                        .type("APPLICATION_REJECTED")
                        .label("신청 반려")
                        .processedAt(statusHistory.getCreatedAt())
                        .build());
            }
        }

        history.sort((a, b) -> {
            if (a.getProcessedAt() == null && b.getProcessedAt() == null) {
                return 0;
            }
            if (a.getProcessedAt() == null) {
                return 1;
            }
            if (b.getProcessedAt() == null) {
                return -1;
            }
            return a.getProcessedAt().compareTo(b.getProcessedAt());
        });

        return history;
    }
}
