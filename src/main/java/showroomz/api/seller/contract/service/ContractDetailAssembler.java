package showroomz.api.seller.contract.service;

import showroomz.api.common.sanction.SanctionHoldView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.contract.dto.ContractDetailResponse;
import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.entity.ContractItemOption;
import showroomz.domain.contract.repository.ContractHistoryRepository;
import showroomz.domain.contract.service.PartyContractDocuments;
import showroomz.domain.contract.type.ContractActorType;
import showroomz.domain.contract.type.ContractCloseReasonLabels;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.WithholdingType;

import java.util.List;

/**
 * 계약 상세 응답 조립.
 *
 * <p>상세 화면 13종이 이 응답 하나를 쓰므로(설계서 4-5) 조립을 한 곳에 모은다.
 * 재작성·검증 응답이 상세를 함께 실어야 할 때도 같은 조립기를 부른다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ContractDetailAssembler {

    /** 시안 「정산 조건 요약」의 고정 표시값. */
    private static final int PLATFORM_FEE_RATE = 2;

    private final ContractHistoryRepository contractHistoryRepository;
    private final showroomz.domain.settlement.service.WithholdingRateSchedule withholdingRates;
    private final ConnectionRepository connectionRepository;
    private final PartyContractDocuments partyContractDocuments;
    private final showroomz.api.admin.contract.service.ContractDocumentStorage contractDocumentStorage;
    private final showroomz.domain.groupbuy.repository.GroupBuyRepository groupBuyRepository;
    private final showroomz.global.config.properties.ContractProperties contractProperties;
    private final showroomz.global.config.properties.SettlementProperties settlementProperties;
    private final showroomz.domain.contract.service.FixedFeeDueReader fixedFeeDueReader;
    private final showroomz.domain.contract.repository.ContractTerminationRequestRepository terminationRequestRepository;
    private final showroomz.domain.contract.repository.ContractDraftApprovalRepository draftApprovalRepository;
    private final showroomz.domain.contract.repository.ContractDraftSubmissionRepository draftSubmissionRepository;

    public ContractDetailResponse assemble(Contract contract) {
        return assemble(contract, ContractDetailResponse.Navigation.NONE);
    }

    /** 상세 + 목록 기준 이전 · 다음(통합 요청 D3). */
    public ContractDetailResponse assemble(Contract contract, ContractDetailResponse.Navigation navigation) {
        ContractStatus status = contract.getStatus();

        return new ContractDetailResponse(
                contract.getId(),
                contract.getContractNumber(),
                contract.getTitle(),
                status,
                status.getLabel(),
                status.getTone(),
                contract.getVersion(),
                contract.getSourceContractId(),
                contract.getLastSavedAt(),
                contract.getConcludedAt(),
                counterparty(contract),
                period(contract),
                items(contract),
                fixedFee(contract),
                content(contract),
                review(contract),
                signature(contract),
                settlement(contract),
                closure(contract),
                groupBuy(contract),
                documents(contract),
                permissions(contract),
                history(contract),
                SanctionHoldView.forBrand(contract),
                SanctionHoldView.deadlinePaused(contract),
                SanctionHoldView.pausedRemainingDays(contract, java.time.LocalDateTime.now()),
                contract.getEstablishedAt(),
                terminationRequest(contract),
                draftApprovals(contract),
                draftSubmissions(contract),
                navigation == null ? ContractDetailResponse.Navigation.NONE : navigation);
    }

    /** 사전 검수 초안 제출(B-13) — 세 서피스가 같은 모양을 쓴다. */
    public List<ContractDetailResponse.DraftSubmission> draftSubmissions(Contract contract) {
        if (contract.getId() == null) {
            return List.of();
        }
        return draftSubmissionRepository.findByContractIdOrderBySubmittedAtAscIdAsc(contract.getId()).stream()
                .map(s -> new ContractDetailResponse.DraftSubmission(s.getId(), s.getTitle(), s.getSubmittedAt(),
                        s.getReviewDueAt(), s.getStatus().name(), s.getStatus().getLabel(), s.getThreadMessageId(),
                        s.getNote(), s.getDecidedAt(), s.getDecisionNote(), s.getApprovalId()))
                .toList();
    }

    /** 가장 최근 해지 요청 — 처리 대기 · 처리됨 · 철회 · 닫힘(1021 설계서 1-4). */
    private ContractDetailResponse.TerminationRequest terminationRequest(Contract contract) {
        if (contract.getId() == null) {
            return null;
        }
        return terminationRequestRepository.findFirstByContract_IdOrderByRequestedAtDescIdDesc(contract.getId())
                .map(r -> new ContractDetailResponse.TerminationRequest(r.getId(), r.getStatus().name(),
                        r.getStatus().getLabel(), r.getReasonCode().name(), r.getReasonCode().getLabel(), r.getMemo(),
                        r.getRequestedAt(), r.getClosedAt(), r.getRejectNote()))
                .orElse(null);
    }

    /** 초안 승인 기록(1021 설계서 1-8) — 승인자는 브랜드명(지금 이름). 세 서피스가 같은 모양을 쓴다. */
    public List<ContractDetailResponse.DraftApproval> draftApprovals(Contract contract) {
        if (contract.getId() == null) {
            return List.of();
        }
        String brandName = contract.getMarket().getMarketName();
        return draftApprovalRepository.findByContractIdAndDeletedAtIsNullOrderByApprovedAtAscIdAsc(contract.getId())
                .stream()
                .map(a -> new ContractDetailResponse.DraftApproval(a.getId(), a.getTitle(), a.getApprovedAt(), brandName,
                        a.sourceLabel(), a.getThreadMessageId(), a.getNote()))
                .toList();
    }

    /**
     * {@code connection_id}는 <b>스레드 경유로 상대가 고정된 계약</b>에만 채워진다(§25-5-1).
     * 목록에서 시작해 상대를 직접 고른 계약은 비어 있으므로, 「스레드 열기」 딥링크가 쓸 연결 ID는
     * 읽는 시점의 CONNECTED 연결에서 찾아 채운다 — 연결이 그 사이 끊겼으면 null이 맞다.
     */
    private ContractDetailResponse.Counterparty counterparty(Contract contract) {
        if (contract.getCreator() == null) {
            return new ContractDetailResponse.Counterparty(null, null, null, false);
        }

        Long connectionId = contract.getConnection() != null
                ? contract.getConnection().getId()
                : connectionRepository
                        .findConnectedPair(contract.getMarket().getId(), contract.getCreator().getId())
                        .map(connection -> connection.getId())
                        .orElse(null);

        return new ContractDetailResponse.Counterparty(
                contract.getCreator().getId(),
                contract.getCreator().getShowroomName(),
                connectionId,
                contract.isCounterpartyFixed());
    }

    private ContractDetailResponse.Period period(Contract contract) {
        return new ContractDetailResponse.Period(
                contract.getGroupBuyStartAt(), contract.getGroupBuyEndAt(), contract.periodDays());
    }

    private List<ContractDetailResponse.Item> items(Contract contract) {
        return contract.getItems().stream()
                .map(this::toItem)
                .toList();
    }

    private ContractDetailResponse.Item toItem(ContractItem item) {
        return new ContractDetailResponse.Item(
                item.getId(),
                item.getProductId(),
                item.getProductName(),
                item.getRegularPrice(),
                item.getGroupBuyPrice(),
                item.getRewardRate(),
                // 저장하지 않는 파생값 — 계약·정산·계약서 PDF가 같은 유틸을 부른다(설계서 1-5).
                item.unitReward(),
                item.getMinQuantity(),
                item.getOptions().stream().map(this::toOption).toList());
    }

    /** 옵션가·옵션 판매가는 저장하지 않는 파생값 — 엔티티 메서드 한 곳이 계산한다(옵션 계획서 3-4). */
    private ContractDetailResponse.ItemOption toOption(ContractItemOption option) {
        return new ContractDetailResponse.ItemOption(
                option.getId(),
                option.getVariantId(),
                option.getVariantName(),
                option.getRegularPrice(),
                option.optionExtraPrice(),
                option.salePrice(),
                option.getMinQuantity(),
                option.unitReward());
    }

    private ContractDetailResponse.FixedFee fixedFee(Contract contract) {
        var dates = fixedFeeDueReader.datesOf(contract);
        return new ContractDetailResponse.FixedFee(
                contract.getFixedFeeAmount(),
                contract.getFixedFeeTrigger(),
                contract.getFixedFeeTrigger() == null ? null : contract.getFixedFeeTrigger().getLabel(),
                contract.getFixedFeeTrigger() == null ? null : contract.getFixedFeeTrigger().getDescription(),
                contractProperties.getFixedFeePaymentBusinessDays(),
                dates.baseDate(),
                dates.dueDate(),
                contract.getFixedFeeNoticeAgreedAt(),
                contract.isObligationAlive());
    }

    private ContractDetailResponse.Content content(Contract contract) {
        return new ContractDetailResponse.Content(
                contract.getContentFeedCount(),
                contract.getContentReelsCount(),
                contract.getContentStoryCount(),
                contract.getContentDueDate(),
                contract.getSecondaryUseAllowed(),
                contract.getSecondaryUsePeriodType(),
                contract.getSecondaryUseMonths(),
                contract.getBrandPreReview(),
                contract.getNote(),
                contract.getSecondaryUseScope(),
                contract.getPostRetentionDays(),
                contract.getSampleProvided(),
                contract.getSampleComposition(),
                Boolean.TRUE.equals(contract.getSampleProvided()) ? SampleFeeType.of(contract.getSampleFee()) : null,
                contract.getSampleFee());
    }

    private ContractDetailResponse.Review review(Contract contract) {
        ContractDetailResponse.Review.RejectReason rejectReason = contract.getRejectReasonCode() == null
                ? null
                : new ContractDetailResponse.Review.RejectReason(
                        contract.getRejectReasonCode(), contract.getRejectReasonDetail());

        return new ContractDetailResponse.Review(
                contract.getReviewRequestedAt(),
                contract.getReviewApprovedAt(),
                contract.getReviewRejectedAt(),
                rejectReason);
    }

    private ContractDetailResponse.Signature signature(Contract contract) {
        return new ContractDetailResponse.Signature(
                contract.getSignatureRequestedAt(),
                contract.getSignatureDeadlineAt(),
                contract.getBrandSignedAt(),
                contract.getCreatorSignedAt(),
                contract.getSignatureAsOf(),
                contract.getCreatorViewedAt() != null);
    }

    private ContractDetailResponse.Settlement settlement(Contract contract) {
        WithholdingType withholdingType = contract.getCreator() == null
                ? null
                : WithholdingType.from(contract.getCreator().getBusinessType());

        return new ContractDetailResponse.Settlement(
                PLATFORM_FEE_RATE,
                settlementProperties.getPgFeeRate().movePointRight(2).stripTrailingZeros(),
                withholdingType,
                withholdingRates.typeLabel(withholdingType),
                contract.getCreator() == null ? null : contract.getCreator().getTaxType());
    }

    private ContractDetailResponse.Closure closure(Contract contract) {
        return new ContractDetailResponse.Closure(
                contract.getClosedAt(),
                contract.getCloseActorType(),
                contract.getCloseReasonCode(),
                closeReasonLabel(contract.getCloseReasonCode()),
                contract.getCloseReasonMemo());
    }

    /**
     * 종결 사유 라벨. 운영자 취소 사유 5종과 인플루언서 거절 사유 5종이 같은 컬럼을 쓰므로
     * 해석은 공용 리졸버에 맡긴다(§27 설계서 5-1 「사유는 브랜드에게 그대로 전달된다」).
     * 모르는 코드에는 그럴듯한 문구를 지어내지 않고 null을 내린다.
     */
    private String closeReasonLabel(String reasonCode) {
        return ContractCloseReasonLabels.labelOf(reasonCode);
    }

    private ContractDetailResponse.GroupBuy groupBuy(Contract contract) {
        var groupBuy = contract.getGroupBuyId() == null ? null
                : groupBuyRepository.findById(contract.getGroupBuyId()).orElse(null);
        if (groupBuy == null) {
            return new ContractDetailResponse.GroupBuy(contract.getGroupBuyId(), null, null, null, null);
        }
        return new ContractDetailResponse.GroupBuy(groupBuy.getId(), groupBuy.getGroupBuyNumber(), groupBuy.getStatus(),
                groupBuy.getStatus().getLabel(), groupBuy.getStatus().getTone());
    }

    private List<ContractDetailResponse.Document> documents(Contract contract) {
        return partyContractDocuments.list(contract).stream()
                .map(document -> new ContractDetailResponse.Document(
                        document.getDocumentType(),
                        document.getDocumentType().getLabel(),
                        contractDocumentStorage.download(document).downloadUrl()))
                .toList();
    }

    /**
     * 설계서 4-5 — 상태 × 서명 조합 × 지급 여부로 갈리는 버튼 판정을 서버가 한 번에 한다. 계정 이용 정지 중이면 정지 가드가 막는 버튼
     * (수정 · 검토 요청 · 서명 안내 재발송 · 새 계약 작성 — 1017 8-1)도 false 로 내린다 — 눌러야 409 를 보던 것을 화면이 미리 알게(58 계획 3-2).
     */
    private ContractDetailResponse.Permissions permissions(Contract contract) {
        ContractStatus status = contract.getStatus();
        boolean editable = status.isEditable();
        boolean suspended = contract.getMarket() != null && contract.getMarket().isSuspended();

        return new ContractDetailResponse.Permissions(
                editable && !suspended,
                // 삭제는 작성중·검토 반려만. 검토 대기 이후의 되돌림은 취소이지 삭제가 아니다(설계서 4-2).
                contract.isDeletable(),
                editable && !suspended,
                status == ContractStatus.REVIEW_PENDING,
                // [서명 안내 다시 받기]는 「내 서명 안내」를 다시 보내달라는 요청이다 —
                // 내가 이미 서명했으면 받을 안내가 없어 B4a에서는 버튼이 사라진다(§26-B4a).
                status == ContractStatus.SIGNING && contract.getBrandSignedAt() == null && !suspended,
                ContractStatus.DUPLICABLE.contains(status) && !suspended,
                canRequestTermination(contract),
                contract.getId() != null && terminationRequestRepository.findPending(contract.getId()).isPresent(),
                contract.getEstablishedAt() != null,
                suspended ? SUSPENDED_MESSAGE : null);
    }

    static final String SUSPENDED_MESSAGE = "이용 정지 중에는 계약 수정 · 검토 요청 · 서명 안내 재발송 · 새 계약 작성을 할 수 없습니다. "
            + "운영팀 스레드로 문의해 주세요.";

    private boolean canRequestTermination(Contract contract) {
        if (contract.getId() == null || !ContractStatus.TERMINABLE.contains(contract.getStatus())) {
            return false;
        }
        showroomz.domain.groupbuy.entity.GroupBuy groupBuy = contract.getGroupBuyId() == null ? null
                : groupBuyRepository.findById(contract.getGroupBuyId()).orElse(null);
        return showroomz.domain.contract.service.ContractTerminationPolicy.isTerminable(contract, groupBuy)
                && terminationRequestRepository.findPending(contract.getId()).isEmpty();
    }

    private List<ContractDetailResponse.HistoryEntry> history(Contract contract) {
        return contractHistoryRepository.findByContractIdOrderByOccurredAtAscIdAsc(contract.getId()).stream()
                .map(entry -> new ContractDetailResponse.HistoryEntry(
                        entry.getEventType(),
                        entry.getActorType(),
                        // 운영자 실명은 어드민 화면에만 나간다 — 파트너센터는 「어드민」으로 익명 표기한다(§25-9).
                        entry.getActorType() == ContractActorType.ADMIN ? null : entry.getActorDisplayName(),
                        entry.getDetail(),
                        entry.getOccurredAt()))
                .toList();
    }
}
