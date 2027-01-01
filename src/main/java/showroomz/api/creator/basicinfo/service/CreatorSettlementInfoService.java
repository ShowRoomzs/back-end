package showroomz.api.creator.basicinfo.service;

import showroomz.domain.message.service.ThreadEventPublisher;
import showroomz.domain.message.type.ThreadEventCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.creator.basicinfo.dto.CreatorBasicInfoDto;
import showroomz.domain.bank.entity.Bank;
import showroomz.domain.bank.repository.BankRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.service.CreatorSettlementAccountRecorder;
import showroomz.domain.member.creator.type.CreatorAccountVerificationStatus;
import showroomz.domain.member.creator.type.CreatorAdminActorType;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.creator.type.ResidentRegistrationNumber;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.domain.settlement.service.CreatorAccountVerificationService;
import showroomz.domain.settlement.service.PayoutHoldTransitions;
import showroomz.domain.settlement.type.PayoutBlockReason;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.global.config.properties.CompanyProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.MaskingUtils;
import showroomz.global.utils.SettlementAccountMasker;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;

/**
 * 스튜디오 기본정보 관리 — 정산 정보 탭(§50-2 · §50-3 · 50 설계서 5절). 금액은 내리지 않는다 — 정산 관리가 단일 소스다.
 */
@Service
@RequiredArgsConstructor
public class CreatorSettlementInfoService {

    /** 버튼 비활성 사유(12-10 2-3) — 사업자 여부 · 과세유형 요청은 한 번에 하나, 계좌 변경은 병행 가능. */
    static final String BUSINESS_TYPE_CHANGE_BLOCKED_BY_TAX_TYPE = "과세유형 변경 요청이 확인 중이에요. 처리 후 요청할 수 있어요";
    static final String TAX_TYPE_CHANGE_BLOCKED_BY_BUSINESS_TYPE = "개인사업자 변경 요청이 확인 중이에요. 처리 후 요청할 수 있어요";
    static final String ACCOUNT_CHANGE_BLOCKED_BY_ACCOUNT = "계좌 변경 요청이 확인 중이에요";

    private final CreatorRepository creatorRepository;
    private final CompanyProperties company;
    private final CreatorBusinessTypeChangeReader businessTypeChanges;
    private final BankRepository bankRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final CreatorSettlementAccountRecorder accountRecorder;
    private final PayoutHoldTransitions payoutHolds;
    private final CreatorAccountVerificationService accountVerification;
    private final showroomz.domain.changerequest.repository.ChangeRequestRepository changeRequestRepository;
    private final showroomz.domain.changerequest.service.ChangeRequestCodeGenerator codeGenerator;
    private final showroomz.global.utils.PersonalDataCipher cipher;
    private final ThreadEventPublisher threadEvents;

    @Transactional(readOnly = true)
    public CreatorBasicInfoDto.SettlementInfoResponse getSettlement(Long userId) {
        return toResponse(creatorOf(userId));
    }

    /** 계좌 변경 확인 모달(T6 · 50 설계서 6-1) — 「지급 예정 N건(금액)의 입금이 보류됩니다」. 확정 전 행은 세지 않는다. */
    @Transactional(readOnly = true)
    public CreatorBasicInfoDto.AccountChangeImpact getAccountChangeImpact(Long userId) {
        long pendingCount = 0;
        long pendingAmount = 0;
        long inFlight = 0;
        for (Object[] row : payoutRepository.aggregateCreatorPendingPayouts(creatorOf(userId).getId())) {
            PayoutStatus status = (PayoutStatus) row[0];
            long count = ((Number) row[1]).longValue();
            if (status == PayoutStatus.REQUESTED) {
                inFlight += count;
            } else {
                pendingCount += count;
                pendingAmount += ((Number) row[2]).longValue();
            }
        }
        return CreatorBasicInfoDto.AccountChangeImpact.builder()
                .pendingPayoutCount(pendingCount)
                .pendingPayoutAmount(pendingAmount)
                .inFlightPayoutCount(inFlight)
                .build();
    }

    /**
     * 정산 계좌 변경 → <b>변경 요청</b>(1021 결정 노트 기-22 · 설계서 8-2). 즉시 바꾸지 않고 운영자가 통장 사본 · 예금주(= 본인 실명)를 확인한 뒤
     * 반영한다. 확인 중에는 기존 계좌를 유지하고, 확정 뒤 지급 요청 전 지급은 보류한다.
     * <ul>
     *   <li>열린 계좌 변경 요청이 있으면 409 {@code CHANGE_REQUEST_ALREADY_PENDING} — 사업자 여부 · 과세유형 요청과는 병행할 수 있다(12-10 2-3).</li>
     *   <li>지급 예정 · 지급 처리 중 금액이 있으면 409 {@code CHANGE_REQUEST_ACCOUNT_LOCKED}(12-10 2-3) — 메시지에 건수 · 금액 · 입금 예정일.
     *       확정일에 승인된 계좌로 지급되므로, 예정 금액이 입금된 뒤에만 바꾼다.</li>
     * </ul>
     */
    @Transactional
    public CreatorBasicInfoDto.SettlementInfoResponse changeAccount(Long userId,
                                                                    CreatorBasicInfoDto.ChangeSettlementAccountRequest request) {
        Long creatorId = creatorOf(userId).getId();
        Creator creator = creatorRepository.findForUpdate(creatorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
        if (creator.isWithdrawn()) {
            throw new BusinessException(ErrorCode.CREATOR_WITHDRAWN);
        }
        Bank bank = bankRepository.findById(request.getBankCode())
                .orElseThrow(() -> new BusinessException(ErrorCode.BANK_NOT_FOUND));
        if (creator.hasAccount(bank.getName(), request.getAccountNumber())) {
            throw new BusinessException(ErrorCode.CREATOR_ACCOUNT_UNCHANGED);
        }
        if (changeRequestRepository.findOpenAccountRequestForCreator(creatorId).isPresent()) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ALREADY_PENDING);
        }
        CreatorBasicInfoDto.AccountChangeLock lock = accountChangeLock(creatorId);
        if (lock != null) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ACCOUNT_LOCKED, lock.getMessage());
        }
        LocalDateTime now = LocalDateTime.now();
        // 파일명은 선택 — 요청 행 열이 NOT NULL 이라 빈 값으로 두고 반영 때 비운다.
        String fileName = request.getBankbookFileName() == null ? "" : request.getBankbookFileName().strip();
        showroomz.domain.changerequest.entity.ChangeRequest changeRequest =
                showroomz.domain.changerequest.entity.ChangeRequest.createForCreator(codeGenerator.next(), creator,
                        showroomz.domain.changerequest.type.ChangeRequestType.CREATOR_ACCOUNT,
                        request.getBankbookImageUrl(), fileName, 0L);
        changeRequest.addItem(showroomz.domain.changerequest.type.ChangeRequestField.CREATOR_ACCOUNT_BANK,
                creator.getBankName(), bank.getName(), 0);
        changeRequest.addItem(showroomz.domain.changerequest.type.ChangeRequestField.CREATOR_ACCOUNT_NUMBER,
                SettlementAccountMasker.mask(creator.getAccountNumber()),
                SettlementAccountMasker.mask(request.getAccountNumber()), 1);
        changeRequest.attachAccount(bank.getCode(), cipher.encrypt(request.getAccountNumber()), creator.getRealName());
        try {
            changeRequestRepository.saveAndFlush(changeRequest);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ALREADY_PENDING);
        }
        // 확인 끝날 때까지 지급 요청 전 예정 지급은 보류 — PG 에 이미 나간 건(REQUESTED)은 기존 계좌 그대로(8-0 ②).
        payoutHolds.hold(SettlementPayee.CREATOR, creatorId, PayoutBlockReason.CREATOR_ACCOUNT_UNVERIFIED, now);
        threadEvents.publishOperator(creatorId, ThreadEventCode.ACCOUNT_CHANGE_RECEIVED, changeRequest.getId(),
                String.valueOf(changeRequest.getId()));
        return toResponse(creator);
    }

    /** 확인 중인 계좌 변경 요청 취소(1021 기-22) — 기존 계좌 그대로 · 보류한 지급은 원래 예정일(지났으면 오늘)로 되돌린다. */
    @Transactional
    public CreatorBasicInfoDto.SettlementInfoResponse cancelAccountChange(Long userId) {
        Creator creator = creatorOf(userId);
        showroomz.domain.changerequest.entity.ChangeRequest open = changeRequestRepository.findOpenAccountRequestForCreator(creator.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CHANGE_REQUEST_NOT_PENDING));
        open.cancel();
        LocalDateTime now = LocalDateTime.now();
        if (creator.getAccountVerificationStatus() == null || !creator.getAccountVerificationStatus().blocksPayout()) {
            payoutHolds.release(SettlementPayee.CREATOR, creator.getId(), PayoutBlockReason.CREATOR_ACCOUNT_UNVERIFIED,
                    PayoutHoldTransitions.DueRule.ORIGINAL_OR_TODAY, KstDates.today(now), now);
        }
        return toResponse(creator);
    }

    CreatorBasicInfoDto.SettlementInfoResponse toResponse(Creator creator) {
        boolean business = creator.getBusinessType() == CreatorBusinessType.BUSINESS;
        // 열린 요청은 사업자 정보(사업자 여부 · 과세유형) 1건 + 계좌 1건(12-10 2-3 · V241).
        showroomz.domain.changerequest.entity.ChangeRequest openProfile =
                changeRequestRepository.findOpenProfileRequestForCreator(creator.getId()).orElse(null);
        showroomz.domain.changerequest.entity.ChangeRequest openAccount =
                changeRequestRepository.findOpenAccountRequestForCreator(creator.getId()).orElse(null);
        java.util.List<showroomz.domain.changerequest.entity.ChangeRequest> processed =
                changeRequestRepository.findProcessedForCreator(creator.getId());
        CreatorBusinessTypeChangeReader.View change = businessTypeChanges.read(creator, openProfile, processed);
        CreatorBasicInfoDto.AccountChangeLock lock = openAccount == null ? accountChangeLock(creator.getId()) : null;
        return CreatorBasicInfoDto.SettlementInfoResponse.builder()
                .businessType(CreatorBasicInfoDto.BusinessTypeInfo.builder()
                        .value(creator.getBusinessType() == null ? null : creator.getBusinessType().name())
                        .label(creator.getBusinessType() == null ? null : creator.getBusinessType().getDescription())
                        .confirmedAt(change.confirmedAt())
                        .build())
                .residentNumber(business ? null : CreatorBasicInfoDto.ResidentNumberInfo.builder()
                        .masked(ResidentRegistrationNumber.display(creator.getResidentRegistrationNumberMasked()))
                        .registeredAt(creator.getResidentNumberRegisteredAt())
                        .build())
                .business(business ? CreatorBasicInfoDto.BusinessInfo.builder()
                        .registrationNumber(creator.getBusinessRegistrationNumber())
                        .license(change.license() != null ? change.license() : CreatorBasicInfoDto.DocumentFile.builder()
                                .url(creator.getBusinessLicenseImageUrl())
                                .build())
                        .build() : null)
                .taxInvoiceRecipient(business ? taxInvoiceRecipient() : null)
                .account(account(creator, business))
                .businessTypeChange(change.banner())
                .actions(actions(business, openProfile == null ? null : openProfile.getType(), openAccount != null, lock))
                .pendingAccountChange(pendingAccountChange(creator, openAccount))
                .taxType(business ? taxTypeInfo(creator) : null)
                .accountChangeLock(lock)
                .accountChangeRejection(openAccount == null ? accountChangeRejection(processed) : null)
                .build();
    }

    /**
     * 버튼 상태(12-10 2-3) — 사업자 여부 · 과세유형 변경 요청은 한 번에 하나, 계좌 변경은 병행할 수 있다. 버튼은 숨기지 않고(시안 06 「같은 자리」)
     * 비활성 사유를 싣는다. 계좌 변경은 열린 계좌 요청이 있거나 지급 예정 금액이 있으면(잠금) 비활성.
     */
    private static CreatorBasicInfoDto.SettlementActions actions(boolean business,
                                                                 showroomz.domain.changerequest.type.ChangeRequestType pendingProfile,
                                                                 boolean accountPending,
                                                                 CreatorBasicInfoDto.AccountChangeLock lock) {
        boolean businessTypePending = pendingProfile != null && pendingProfile.isBusinessTypeChange();
        boolean taxTypePending = pendingProfile == showroomz.domain.changerequest.type.ChangeRequestType.CREATOR_TAX_TYPE;
        String accountBlocked = accountPending ? ACCOUNT_CHANGE_BLOCKED_BY_ACCOUNT : lock != null ? lock.getMessage() : null;
        return CreatorBasicInfoDto.SettlementActions.builder()
                .businessTypeChange(businessTypePending ? "CANCEL"
                        : business ? "REQUEST_TO_INDIVIDUAL" : "REQUEST_TO_BUSINESS")
                .businessTypeChangeBlockedReason(taxTypePending ? BUSINESS_TYPE_CHANGE_BLOCKED_BY_TAX_TYPE : null)
                .taxTypeChange(!business ? null : taxTypePending ? "CANCEL" : "REQUEST")
                .taxTypeChangeBlockedReason(business && businessTypePending ? TAX_TYPE_CHANGE_BLOCKED_BY_BUSINESS_TYPE : null)
                .pendingProfileRequestType(pendingProfile == null ? null : pendingProfile.name())
                .accountChange(accountBlocked == null)
                .accountChangeBlockedReason(accountBlocked)
                .build();
    }

    /** 계좌 변경 잠금(12-10 2-3) — 지급 예정 · 지급 처리 중 인플루언서 지급이 있으면 사유를 만든다. 없으면 null. */
    private CreatorBasicInfoDto.AccountChangeLock accountChangeLock(Long creatorId) {
        java.util.List<Object[]> rows = payoutRepository.aggregateCreatorAccountLockPayouts(creatorId);
        if (rows.isEmpty() || rows.get(0)[0] == null) {
            return null;
        }
        Object[] row = rows.get(0);
        long count = ((Number) row[0]).longValue();
        if (count == 0) {
            return null;
        }
        long amount = ((Number) row[1]).longValue();
        java.time.LocalDate earliest = (java.time.LocalDate) row[2];
        String message = "지급 예정 " + count + "건(" + String.format("%,d", amount) + "원)의 입금이 끝난 뒤 계좌를 바꿀 수 있어요"
                + (earliest == null ? "" : " · 입금 예정일 " + earliest.getMonthValue() + "월 " + earliest.getDayOfMonth() + "일");
        return CreatorBasicInfoDto.AccountChangeLock.builder()
                .payoutCount(count)
                .payoutAmount(amount)
                .earliestDueDate(earliest)
                .message(message)
                .build();
    }

    /** 과세유형 블록(12-10 2-1) — 사업자만. */
    private static CreatorBasicInfoDto.TaxTypeInfo taxTypeInfo(Creator creator) {
        showroomz.domain.member.creator.type.CreatorTaxType taxType = creator.getTaxType();
        showroomz.domain.member.creator.type.CreatorTaxTypeStatus status = creator.getTaxTypeStatus();
        return CreatorBasicInfoDto.TaxTypeInfo.builder()
                .value(taxType == null ? null : taxType.name())
                .label(taxType == null ? null : taxType.getDescription())
                .status(status == null ? null : status.name())
                .statusLabel(status == null ? null : status.getLabel())
                .verifiedAt(creator.getTaxTypeVerifiedAt())
                .effectiveFrom(creator.getTaxTypeEffectiveFrom())
                .evidenceType(showroomz.domain.settlement.type.SettlementEvidenceType.of(creator.getBusinessType(), taxType).name())
                .build();
    }

    /** 최근 계좌 변경이 반려됐고 아직 닫지 않았으면(12-10 2-3 반려 사유) — 재요청은 막지 않는다. */
    private static CreatorBasicInfoDto.AccountChangeRejection accountChangeRejection(
            java.util.List<showroomz.domain.changerequest.entity.ChangeRequest> processed) {
        return processed.stream()
                .filter(r -> r.getType() == showroomz.domain.changerequest.type.ChangeRequestType.CREATOR_ACCOUNT)
                .findFirst()
                .filter(r -> r.getStatus() == showroomz.domain.changerequest.type.ChangeRequestStatus.REJECTED
                        && r.getResultAcknowledgedAt() == null)
                .map(r -> CreatorBasicInfoDto.AccountChangeRejection.builder()
                        .requestId(r.getId())
                        .requestCode(r.getRequestCode())
                        .processedAt(r.getProcessedAt())
                        .bankName(CreatorBusinessTypeChangeReader.requested(r,
                                showroomz.domain.changerequest.type.ChangeRequestField.CREATOR_ACCOUNT_BANK))
                        // 요청 행에는 처음부터 가린 번호만 적혀 있다.
                        .maskedAccountNumber(CreatorBusinessTypeChangeReader.requested(r,
                                showroomz.domain.changerequest.type.ChangeRequestField.CREATOR_ACCOUNT_NUMBER))
                        .rejectReason(r.getRejectReason() == null ? null : CreatorBusinessTypeChangeReader.rejectReason(r.getRejectReason()))
                        .rejectReasonDetail(r.getRejectReasonDetail())
                        .build())
                .orElse(null);
    }

    private CreatorBasicInfoDto.PendingAccountChange pendingAccountChange(Creator creator,
                                                                          showroomz.domain.changerequest.entity.ChangeRequest openAccount) {
        return java.util.Optional.ofNullable(openAccount)
                .map(r -> {
                    long count = 0;
                    long amount = 0;
                    for (Object[] row : payoutRepository.aggregateCreatorPendingPayouts(creator.getId())) {
                        if (row[0] != PayoutStatus.REQUESTED) {
                            count += ((Number) row[1]).longValue();
                            amount += ((Number) row[2]).longValue();
                        }
                    }
                    String bankName = r.getItems().stream()
                            .filter(i -> i.getFieldKey() == showroomz.domain.changerequest.type.ChangeRequestField.CREATOR_ACCOUNT_BANK)
                            .map(showroomz.domain.changerequest.entity.ChangeRequestItem::getRequestedValue).findFirst().orElse(null);
                    String masked = r.getItems().stream()
                            .filter(i -> i.getFieldKey() == showroomz.domain.changerequest.type.ChangeRequestField.CREATOR_ACCOUNT_NUMBER)
                            .map(showroomz.domain.changerequest.entity.ChangeRequestItem::getRequestedValue).findFirst().orElse(null);
                    return CreatorBasicInfoDto.PendingAccountChange.builder()
                            .requestId(r.getId())
                            .requestCode(r.getRequestCode())
                            .bankName(bankName)
                            .maskedAccountNumber(masked)
                            .holderName(MaskingUtils.maskNameMiddle(r.getAccountHolderName()))
                            .bankbookFileName(r.getEvidenceFileName())
                            .requestedAt(r.getRequestedAt())
                            .reviewBusinessDays(null)
                            .holdingPayoutCount(count)
                            .holdingPayoutAmount(amount)
                            .build();
                })
                .orElse(null);
    }

    private CreatorBasicInfoDto.AccountInfo account(Creator creator, boolean business) {
        CreatorAccountVerificationStatus status = creator.getAccountVerificationStatus();
        return CreatorBasicInfoDto.AccountInfo.builder()
                .bankName(creator.getBankName())
                .accountNumber(SettlementAccountMasker.mask(creator.getAccountNumber()))
                .holderName(MaskingUtils.maskNameMiddle(creator.getRealName()))
                .holderRule(business ? "REAL_NAME_OR_COMPANY" : "REAL_NAME")
                .bankbook(CreatorBasicInfoDto.DocumentFile.builder()
                        .url(creator.getBankbookImageUrl())
                        .fileName(creator.getBankbookFileName())
                        .submittedAt(creator.getBankbookSubmittedAt())
                        .build())
                .verification(CreatorBasicInfoDto.AccountVerification.builder()
                        .status(status.name())
                        .label(status.getLabel())
                        .tone(status.getTone())
                        .verifiedAt(creator.getAccountVerifiedAt())
                        .failReason(status == CreatorAccountVerificationStatus.FAILED
                                ? PayoutBlockReason.fromCode(creator.getAccountVerificationCode())
                                        .map(PayoutBlockReason::getLabel).orElse("계좌 확인 실패")
                                : null)
                        .build())
                .build();
    }

    private CreatorBasicInfoDto.TaxInvoiceRecipient taxInvoiceRecipient() {
        // 운영사(company.* · 기-35) — 빈 값은 null(company-info 와 같은 규칙 · 58 계획 6-2)
        return CreatorBasicInfoDto.TaxInvoiceRecipient.builder()
                .businessName(blankToNull(company.getName()))
                .registrationNumber(blankToNull(company.getRegistrationNumber()))
                .representative(blankToNull(company.getRepresentative()))
                .address(blankToNull(company.getAddress()))
                .taxEmail(blankToNull(company.getTaxEmail()))
                .build();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    Creator creatorOf(Long userId) {
        return creatorRepository.findByUser_Id(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }
}
