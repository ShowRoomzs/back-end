package showroomz.api.admin.changerequest.service;

import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.service.NotificationCommand;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.changerequest.entity.ChangeRequest;
import showroomz.domain.changerequest.entity.ChangeRequestItem;
import showroomz.domain.changerequest.type.ChangeRequestField;
import showroomz.domain.changerequest.type.ChangeRequestRejectReason;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.changerequest.type.ChangeRequesterType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.domain.settlement.service.SettlementPartnerSyncService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/**
 * 브랜드 변경 요청(M1 사업자 정보 · M2 정산 계좌)의 승인 반영 · 결과 메일(§16-4 · §7-2). 값은 {@link Seller}/{@link Market}에 옮긴다 — 브랜드명
 * 중복 재검사 · 통장 사본 교체 · PG 셀러 계좌 동기화까지 여기서 한다(정합 계획서 R3-2). 인플루언서 건은
 * {@link CreatorBusinessTypeChangeApplier}가 맡는다.
 */
@Component
public class BrandChangeRequestApplier implements ChangeRequestApplier {

    private final ObjectProvider<SettlementPartnerSyncService> partnerSync;
    private final MarketRepository marketRepository;
    private final showroomz.domain.settlement.repository.SettlementPayoutRepository payoutRepository;
    private final NotificationPublisher notificationPublisher;

    public BrandChangeRequestApplier(ObjectProvider<SettlementPartnerSyncService> partnerSync,
                                     MarketRepository marketRepository,
                                     showroomz.domain.settlement.repository.SettlementPayoutRepository payoutRepository,
                                     NotificationPublisher notificationPublisher) {
        this.partnerSync = partnerSync;
        this.marketRepository = marketRepository;
        this.payoutRepository = payoutRepository;
        this.notificationPublisher = notificationPublisher;
    }

    @Override
    public ChangeRequesterType requesterType() {
        return ChangeRequesterType.BRAND;
    }

    @Override
    public void apply(ChangeRequest request, LocalDateTime now) {
        if (request.isCreatorRequest()) {
            throw new IllegalArgumentException("브랜드 요청이 아니다: " + request.getType());
        }
        // 접수 뒤 다른 브랜드가 같은 이름을 썼다 — 승인 시점에 다시 본다.
        request.getItems().stream()
                .filter(item -> item.getFieldKey() == ChangeRequestField.MARKET_NAME)
                .findFirst()
                .filter(item -> marketRepository.existsByMarketNameAndSellerStatusNotRejected(item.getRequestedValue(),
                        SellerStatus.REJECTED))
                .ifPresent(item -> {
                    throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME);
                });
        Market market = request.getMarket();
        Seller seller = market.getSeller();
        for (ChangeRequestItem item : request.getItems()) {
            applyField(item.getFieldKey(), item.getRequestedValue(), seller, market);
        }
        // 과세유형이 바뀌면 등록증도 새 것이다(1226 AF-22) · 통신판매업 신고증은 받은 요청에서만 바꾼다.
        if (request.changes(ChangeRequestField.BUSINESS_TYPE)) {
            seller.setBusinessLicenseImageUrl(request.getEvidenceFileUrl());
        }
        if (request.getExtraEvidenceFileUrl() != null) {
            seller.setMailOrderRegImageUrl(request.getExtraEvidenceFileUrl());
        }
        if (request.getRepresentativeBirthdateEnc() != null) {
            // 항목 값은 마스킹이다 — 원문 암호문을 옮긴다(요청 행은 승인 직후 비워진다). 대표자 정보는 PG 서브몰 등록값이라 다시 등록한다.
            seller.updateRepresentativeBirthdateEnc(request.getRepresentativeBirthdateEnc());
            Long marketId = market.getId();
            AfterCommit.run(() -> partnerSync.ifAvailable(sync -> sync.onBrandRepresentativeChanged(marketId)));
        }

        // §7-2 M2 승인 시 통장 사본 교체 — 계좌가 바뀌었는데 옛 사본이 남으면 다음 정산 대조가 어긋난다.
        if (request.getType() == ChangeRequestType.SETTLEMENT_ACCOUNT) {
            seller.setBankbookImageUrl(request.getEvidenceFileUrl());
            // 지급 실패로 멈춘 몫은 새 계좌로 다시 보낸다 — 횟수와 기한을 처음부터 센다(68 AI-4 · AI-26).
            payoutRepository.restartFailedOfBrand(market.getId(), java.time.LocalDateTime.now());
            // PG 셀러 계좌도 즉시 맞춘다(토스 설계서 4-3) — 외부 호출은 커밋 뒤 · 실패해도 승인은 끝난다.
            Long marketId = market.getId();
            AfterCommit.run(() -> partnerSync.ifAvailable(sync -> sync.onBrandAccountChanged(marketId)));
        }
    }

    /** 결과는 서비스 안 알림으로만 알린다 — 메일은 보내지 않는다(AF-27 · 인플루언서와 같다). */
    @Override
    public void notifyApproved(ChangeRequest request) {
        notifyBrand(request, NotificationType.CHANGE_REQUEST_APPROVED,
                subject(request) + " 변경이 승인됐어요", "기본정보에 반영됐어요");
    }

    /** 파트너 알림 「기본정보 › 해당 탭」(16 알림 표) — 탭 키는 파트너센터 기본정보 탭 키(business · settlement)다. */
    private void notifyBrand(ChangeRequest request, NotificationType type, String title, String body) {
        notificationPublisher.publish(NotificationCommand.toSeller(request.getMarket().getId(), type)
                .actorType(NotificationActorType.OPERATOR).title(title).body(body)
                .targetType(NotificationTargetType.BASIC_INFO_TAB).targetId(request.getId())
                .targetSub(basicInfoTab(request.getType())).build());
    }

    private static String subject(ChangeRequest request) {
        return request.getType() == ChangeRequestType.SETTLEMENT_ACCOUNT ? "정산 계좌" : "사업자 정보";
    }

    static String basicInfoTab(ChangeRequestType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case BUSINESS_INFO -> "business";
            case SETTLEMENT_ACCOUNT -> "settlement";
            default -> type.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    @Override
    public void notifyRejected(ChangeRequest request, ChangeRequestRejectReason reason, String detail) {
        notifyBrand(request, NotificationType.CHANGE_REQUEST_REJECTED,
                subject(request) + " 변경이 반려됐어요", "사유를 확인해 주세요");
    }

    private void applyField(ChangeRequestField field, String requestedValue, Seller seller, Market market) {
        switch (field) {
            case BUSINESS_TYPE -> seller.setBusinessType(requestedValue);
            case MARKET_NAME -> market.setMarketName(requestedValue);
            case REPRESENTATIVE_NAME -> seller.setRepresentativeName(requestedValue);
            case REPRESENTATIVE_BIRTHDATE -> {
                // 암호문은 apply 가 옮긴다.
            }
            case COMPANY_NAME -> seller.setCompanyName(requestedValue);
            case BUSINESS_CONDITION -> seller.setBusinessCondition(requestedValue);
            case BUSINESS_ADDRESS -> {
                // 요청값 전체를 businessAddress에 넣고 detailAddress는 정규화(§A-1)
                seller.setBusinessAddress(requestedValue);
                seller.setDetailAddress(null);
            }
            case MAIL_ORDER_REG_NUMBER -> seller.setMailOrderRegNumber(requestedValue);
            // BANK_CODE는 요청 접수 시점에 이미 은행명으로 변환해 저장했다(§1-3) — 그대로 대입한다.
            case BANK_CODE -> seller.setBankName(requestedValue);
            case ACCOUNT_NUMBER -> seller.setAccountNumber(requestedValue);
            case ACCOUNT_HOLDER -> seller.setAccountHolder(requestedValue);
            case CREATOR_BUSINESS_TYPE, CREATOR_BUSINESS_REG_NUMBER, CREATOR_RESIDENT_NUMBER ->
                    throw new IllegalArgumentException("브랜드 요청에 인플루언서 항목: " + field);
        }
    }
}
