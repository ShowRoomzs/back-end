package showroomz.api.seller.changerequest.service;

import showroomz.domain.member.seller.service.RepresentativeBirthdates;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.PersonalDataCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.changerequest.dto.ChangeRequestBannerResponse;
import showroomz.api.seller.changerequest.dto.ChangeRequestCreateResponse;
import showroomz.api.seller.changerequest.dto.ChangeRequestFieldOption;
import showroomz.api.seller.changerequest.dto.ChangeRequestItemRequest;
import showroomz.api.seller.changerequest.dto.CreateChangeRequestRequest;
import showroomz.domain.bank.entity.Bank;
import showroomz.domain.bank.repository.BankRepository;
import showroomz.domain.changerequest.entity.ChangeRequest;
import showroomz.domain.changerequest.repository.ChangeRequestRepository;
import showroomz.domain.changerequest.service.ChangeRequestCodeGenerator;
import showroomz.domain.changerequest.service.ChangeRequestFieldResolver;
import showroomz.domain.changerequest.type.ChangeRequestField;
import showroomz.domain.changerequest.type.ChangeRequestRejectReason;
import showroomz.domain.changerequest.type.ChangeRequestStatus;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.SettlementAccountMasker;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BrandChangeRequestService {

    private static final Set<ChangeRequestField> SETTLEMENT_ACCOUNT_FIELDS =
            Set.of(ChangeRequestField.BANK_CODE, ChangeRequestField.ACCOUNT_NUMBER, ChangeRequestField.ACCOUNT_HOLDER);
    private static final String GENERAL_TAXPAYER = "일반과세자";
    private static final Set<String> SELECTABLE_BUSINESS_TYPES = Set.of(GENERAL_TAXPAYER, "간이과세자");
    private static final String ACCOUNT_NUMBER_PATTERN = "^\\d{10,16}$";
    /**
     * 브랜드가 더는 변경 요청으로 낼 수 없는 항목 — 브랜드명은 브랜드 프로필에서 바로 바꾼다(Y-15 · 12.15 대표 결정).
     * enum 에서 지우지 않는 것은 이미 들어온 요청의 표시 · 승인 반영(`BrandChangeRequestApplier`) 때문이다.
     */
    private static final Set<ChangeRequestField> RETIRED_FIELDS = Set.of(ChangeRequestField.MARKET_NAME);

    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final ChangeRequestRepository changeRequestRepository;
    private final BankRepository bankRepository;
    private final ChangeRequestCodeGenerator codeGenerator;
    private final PersonalDataCipher cipher;

    public List<ChangeRequestFieldOption> getFields(String sellerEmail, ChangeRequestType type) {
        requireBrandType(type);
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();
        return submittableFields(type).stream()
                .filter(field -> field != ChangeRequestField.BUSINESS_TYPE || canChangeBusinessType(seller))
                .map(field -> ChangeRequestFieldOption.builder()
                        .fieldKey(field)
                        .label(field.getLabel())
                        .currentValue(field == ChangeRequestField.REPRESENTATIVE_BIRTHDATE
                                ? RepresentativeBirthdates.display(birthdateOf(seller))
                                : ChangeRequestFieldResolver.currentValue(field, seller, market))
                        .build())
                .toList();
    }

    public ChangeRequestBannerResponse getBanner(String sellerEmail, ChangeRequestType type) {
        requireBrandType(type);
        Market market = getMyMarket(sellerEmail);
        List<ChangeRequest> candidates = changeRequestRepository.findBannerCandidates(
                market.getId(), type, ChangeRequestStatus.PENDING,
                List.of(ChangeRequestStatus.APPROVED, ChangeRequestStatus.REJECTED), PageRequest.of(0, 1));
        if (candidates.isEmpty()) {
            return null;
        }
        return toBanner(candidates.get(0));
    }

    @Transactional
    public ChangeRequestCreateResponse create(String sellerEmail, CreateChangeRequestRequest request) {
        Market market = getMyMarket(sellerEmail);
        Seller seller = market.getSeller();
        ChangeRequestType type = request.getType();
        requireBrandType(type);

        validateCreateRequest(type, request);
        validateBusinessType(request, seller);

        if (changeRequestRepository.findByMarket_IdAndTypeAndStatus(market.getId(), type, ChangeRequestStatus.PENDING).isPresent()) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ALREADY_PENDING);
        }

        String requestCode = codeGenerator.next();
        ChangeRequest changeRequest = ChangeRequest.create(
                requestCode, market, type, request.getReason(), seller.getName(),
                request.getEvidenceFileUrl(), request.getEvidenceFileName(), request.getEvidenceFileSize());

        if (findItem(request.getItems(), ChangeRequestField.MAIL_ORDER_REG_NUMBER) != null && !isBlank(request.getMailOrderFileUrl())) {
            changeRequest.attachExtraEvidence(request.getMailOrderFileUrl(), request.getMailOrderFileName(), request.getMailOrderFileSize());
        }

        int sortOrder = 0;
        for (ChangeRequestField field : submittableFields(type)) {
            ChangeRequestItemRequest item = findItem(request.getItems(), field);
            if (item == null) {
                continue;
            }
            if (field == ChangeRequestField.REPRESENTATIVE_BIRTHDATE) {
                addBirthdate(changeRequest, seller, item.getRequestedValue(), sortOrder++,
                        findItem(request.getItems(), ChangeRequestField.REPRESENTATIVE_NAME) != null);
                continue;
            }
            String currentValue = ChangeRequestFieldResolver.currentValue(field, seller, market);
            String requestedValue = resolveRequestedValueForStorage(field, item.getRequestedValue());
            if (requestedValue.equals(currentValue)) {
                throw new BusinessException(ErrorCode.CHANGE_REQUEST_VALUE_UNCHANGED);
            }
            changeRequest.addItem(field, currentValue, requestedValue, sortOrder++);
        }

        try {
            changeRequestRepository.save(changeRequest);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ALREADY_PENDING);
        }

        return ChangeRequestCreateResponse.builder()
                .requestId(changeRequest.getId())
                .requestCode(changeRequest.getRequestCode())
                .type(changeRequest.getType())
                .status(changeRequest.getStatus())
                .requestedAt(changeRequest.getRequestedAt())
                .notifyEmail(seller.getEmail())
                .build();
    }

    @Transactional
    public void cancel(String sellerEmail, Long requestId) {
        ChangeRequest changeRequest = getOwnedRequest(sellerEmail, requestId);
        if (!changeRequest.isPending()) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_NOT_PENDING);
        }
        changeRequest.cancel();
    }

    @Transactional
    public void acknowledge(String sellerEmail, Long requestId) {
        ChangeRequest changeRequest = getOwnedRequest(sellerEmail, requestId);
        if (changeRequest.getStatus() != ChangeRequestStatus.APPROVED && changeRequest.getStatus() != ChangeRequestStatus.REJECTED) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
        changeRequest.acknowledge();
    }

    /**
     * 대표자 생년월일(1220 V-4) — 항목 행에는 마스킹만, 원문은 요청 행의 암호문에. 대표자명과 함께 온 값은 지금과 같아도 받는다(개명이면
     * 생년월일은 그대로다).
     */
    private void addBirthdate(ChangeRequest changeRequest, Seller seller, String input, int sortOrder, boolean withName) {
        String requested = normalizeBirthdate(input);
        String current = birthdateOf(seller);
        if (requested.equals(current) && !withName) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_VALUE_UNCHANGED);
        }
        changeRequest.addItem(ChangeRequestField.REPRESENTATIVE_BIRTHDATE, RepresentativeBirthdates.mask(current),
                RepresentativeBirthdates.mask(requested), sortOrder);
        changeRequest.attachRepresentativeBirthdate(cipher.encrypt(requested));
    }

    private static String normalizeBirthdate(String input) {
        String normalized;
        try {
            normalized = RepresentativeBirthdates.normalize(input, KstDates.today());
        } catch (BusinessException e) {
            normalized = null;
        }
        if (normalized == null) {
            throw new BusinessException(ErrorCode.INVALID_BIRTHDAY_FORMAT, "생년월일 8자리를 입력해 주세요. (예: 19850315)");
        }
        return normalized;
    }

    /** 풀 수 없는 옛 값이면 null — 변경 요청으로 새 값을 다시 넣을 수 있어야 한다. */
    private String birthdateOf(Seller seller) {
        return cipher.decryptOrNull(seller.getRepresentativeBirthdateEnc());
    }

    private ChangeRequest getOwnedRequest(String sellerEmail, Long requestId) {
        Market market = getMyMarket(sellerEmail);
        ChangeRequest changeRequest = changeRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CHANGE_REQUEST_NOT_FOUND));
        // 인플루언서 요청(market 없음)은 브랜드 것이 아니다 — NPE(500)가 아니라 403(16 설계서 1-12).
        if (changeRequest.getMarket() == null || !changeRequest.getMarket().getId().equals(market.getId())) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ACCESS_DENIED);
        }
        return changeRequest;
    }

    private static List<ChangeRequestField> submittableFields(ChangeRequestType type) {
        return ChangeRequestField.of(type).stream().filter(field -> !RETIRED_FIELDS.contains(field)).toList();
    }

    /** 셀러 API 는 브랜드 유형(M1 · M2)만 받는다 — 인플루언서 사업자 구분 변경 유형으로 요청을 만들 수 없다(16 설계서 1-12). */
    private static void requireBrandType(ChangeRequestType type) {
        if (type == null || type.isCreatorType()) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_TYPE_NOT_ALLOWED);
        }
    }

    private void validateCreateRequest(ChangeRequestType type, CreateChangeRequestRequest request) {
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ITEMS_REQUIRED);
        }
        for (ChangeRequestItemRequest item : request.getItems()) {
            if (!submittableFields(type).contains(item.getFieldKey())) {
                throw new BusinessException(ErrorCode.CHANGE_REQUEST_FIELD_NOT_ALLOWED);
            }
        }
        if (findItem(request.getItems(), ChangeRequestField.REPRESENTATIVE_NAME) != null
                && findItem(request.getItems(), ChangeRequestField.REPRESENTATIVE_BIRTHDATE) == null) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ITEMS_REQUIRED,
                    "대표자명을 바꿀 때는 대표자 생년월일도 함께 입력해 주세요.");
        }
        if (type == ChangeRequestType.SETTLEMENT_ACCOUNT) {
            Set<ChangeRequestField> submitted = request.getItems().stream()
                    .map(ChangeRequestItemRequest::getFieldKey)
                    .collect(java.util.stream.Collectors.toSet());
            if (!submitted.equals(SETTLEMENT_ACCOUNT_FIELDS)) {
                throw new BusinessException(ErrorCode.CHANGE_REQUEST_ITEMS_REQUIRED);
            }
            String accountNumber = findItem(request.getItems(), ChangeRequestField.ACCOUNT_NUMBER).getRequestedValue();
            if (accountNumber == null || !accountNumber.matches(ACCOUNT_NUMBER_PATTERN)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "계좌번호는 하이픈 없이 숫자 10~16자리로 입력해주세요.");
            }
        } else if (request.getReason() == null || request.getReason().isBlank()) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_REASON_REQUIRED);
        }

        if (isBlank(request.getEvidenceFileUrl()) || isBlank(request.getEvidenceFileName()) || request.getEvidenceFileSize() == null) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_EVIDENCE_REQUIRED);
        }
    }

    /** 법인사업자는 과세유형을 바꿀 수 없다(1226 AF-22). */
    private static boolean canChangeBusinessType(Seller seller) {
        return seller.getBusinessType() != null && !seller.getBusinessType().contains("법인");
    }

    /**
     * 사업자 유형 변경(1226 AF-22) — 일반과세자 ↔ 간이과세자만. 간이과세자는 통신판매업 신고가 면제라 신고번호 없이 입점할 수 있어, 일반과세자로
     * 바꿀 때 등록된 번호가 없으면 신고번호와 신고증을 함께 받는다.
     */
    private void validateBusinessType(CreateChangeRequestRequest request, Seller seller) {
        ChangeRequestItemRequest item = findItem(request.getItems(), ChangeRequestField.BUSINESS_TYPE);
        if (item == null) {
            return;
        }
        if (!SELECTABLE_BUSINESS_TYPES.contains(item.getRequestedValue())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "사업자 유형은 일반과세자 · 간이과세자 중에서 선택해 주세요.");
        }
        if (!canChangeBusinessType(seller)) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_FIELD_NOT_ALLOWED, "법인사업자는 사업자 유형을 바꿀 수 없습니다.");
        }
        if (GENERAL_TAXPAYER.equals(item.getRequestedValue()) && isBlank(seller.getMailOrderRegNumber())
                && (findItem(request.getItems(), ChangeRequestField.MAIL_ORDER_REG_NUMBER) == null
                || isBlank(request.getMailOrderFileUrl()) || isBlank(request.getMailOrderFileName())
                || request.getMailOrderFileSize() == null)) {
            throw new BusinessException(ErrorCode.CHANGE_REQUEST_ITEMS_REQUIRED,
                    "일반과세자로 바꾸려면 통신판매업 신고번호와 신고증을 함께 등록해 주세요.");
        }
    }

    /** BANK_CODE는 클라이언트가 코드를 보내지만 대조표·배너 표시는 은행명을 쓴다(§1-3). */
    private String resolveRequestedValueForStorage(ChangeRequestField field, String requestedValue) {
        if (field != ChangeRequestField.BANK_CODE) {
            return requestedValue;
        }
        Bank bank = bankRepository.findById(requestedValue)
                .orElseThrow(() -> new BusinessException(ErrorCode.BANK_NOT_FOUND));
        return bank.getName();
    }

    private ChangeRequestItemRequest findItem(List<ChangeRequestItemRequest> items, ChangeRequestField field) {
        return items.stream().filter(i -> i.getFieldKey() == field).findFirst().orElse(null);
    }

    private ChangeRequestBannerResponse toBanner(ChangeRequest request) {
        List<String> changedFieldLabels = request.getItems().stream()
                .sorted((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()))
                .map(item -> item.getFieldKey().getLabel())
                .toList();

        ChangeRequestBannerResponse.ChangeRequestBannerResponseBuilder builder = ChangeRequestBannerResponse.builder()
                .requestId(request.getId())
                .requestCode(request.getRequestCode())
                .type(request.getType())
                .status(request.getStatus())
                .changedFieldLabels(changedFieldLabels)
                .requestedAt(request.getRequestedAt())
                .processedAt(request.getProcessedAt())
                .cancelable(request.isPending())
                .rejectReason(resolveRejectReasonText(request))
                .rejectReasonDetail(request.getStatus() == ChangeRequestStatus.REJECTED ? request.getRejectReasonDetail() : null);

        if (request.getType() == ChangeRequestType.SETTLEMENT_ACCOUNT) {
            String bankName = findItemValue(request, ChangeRequestField.BANK_CODE);
            String accountNumber = findItemValue(request, ChangeRequestField.ACCOUNT_NUMBER);
            builder.requestedAccount(ChangeRequestBannerResponse.RequestedAccount.builder()
                    .bankName(bankName)
                    .maskedAccountNumber(SettlementAccountMasker.mask(accountNumber))
                    .build());
        }

        return builder.build();
    }

    private String resolveRejectReasonText(ChangeRequest request) {
        if (request.getStatus() != ChangeRequestStatus.REJECTED || request.getRejectReason() == null) {
            return null;
        }
        try {
            return ChangeRequestRejectReason.valueOf(request.getRejectReason()).getDescription();
        } catch (IllegalArgumentException e) {
            return request.getRejectReason();
        }
    }

    private String findItemValue(ChangeRequest request, ChangeRequestField field) {
        return request.getItems().stream()
                .filter(i -> i.getFieldKey() == field)
                .map(showroomz.domain.changerequest.entity.ChangeRequestItem::getRequestedValue)
                .findFirst().orElse(null);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Market getMyMarket(String sellerEmail) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.SELLER_NOT_FOUND));
        return marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));
    }
}
