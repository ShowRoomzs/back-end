package showroomz.api.seller.contract.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.contract.dto.ContractCreateRequest;
import showroomz.api.seller.contract.dto.ContractCreateResponse;
import showroomz.api.seller.contract.dto.ContractDetailResponse;
import showroomz.api.seller.contract.dto.ContractDraftApprovalRequest;
import showroomz.api.seller.contract.dto.ContractTerminationRequestRequest;
import showroomz.api.seller.contract.dto.ContractDuplicateResponse;
import showroomz.api.seller.contract.dto.ContractResendRequestResponse;
import showroomz.api.seller.contract.dto.ContractReviewRequestRequest;
import showroomz.api.seller.contract.dto.ContractUpdateRequest;
import showroomz.api.seller.contract.dto.ContractValidationResponse;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractClauseVersion;
import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.entity.ContractItemOption;
import showroomz.domain.contract.entity.ContractResendRequest;
import showroomz.domain.contract.event.ContractReviewRequestedEvent;
import showroomz.domain.contract.repository.ContractClauseVersionRepository;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.contract.repository.ContractResendRequestRepository;
import showroomz.domain.contract.service.ContractHistoryRecorder;
import showroomz.domain.contract.service.ContractNotifier;
import showroomz.domain.contract.service.ContractNumberGenerator;
import showroomz.domain.contract.service.port.ContractChannelGateway;
import showroomz.domain.contract.type.ContractActorType;
import showroomz.domain.contract.type.ContractClauseVersionStatus;
import showroomz.domain.contract.type.ContractEventType;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.ContractViolation;
import showroomz.domain.contract.type.ContractViolationCode;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.service.CreatorSanctionGuard;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ContractValidationException;
import showroomz.global.error.exception.ErrorCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 파트너센터 계약 작성·전이(설계서 4-2·4-3).
 *
 * <p>쓰기 API는 전부 진입 시 <b>상태를 먼저 판정</b>하고 허용 집합 밖이면 409로 떨군다 —
 * 편집 잠금은 화면 상태가 아니라 서버 권한이다(설계서 0-4).
 *
 * <p>상태 전이는 전부 조건부 UPDATE로 쓴다. 읽고-판정하고-저장하는 사이에 다른 요청이 상태를 바꿔도
 * DB가 한 번 더 막는다(설계서 3-3).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SellerContractCommandService {

    private final showroomz.domain.contract.service.ContractDraftReviewService draftReviewService;
    private final ContractAccessGuard accessGuard;
    private final BrandSanctionGuard brandSanctionGuard;
    private final showroomz.domain.member.brand.service.BrandWithdrawalGuard brandWithdrawalGuard;
    private final ContractValidator contractValidator;
    private final ContractDetailAssembler detailAssembler;
    private final ContractRepository contractRepository;
    private final ContractResendRequestRepository resendRequestRepository;
    private final ContractChannelGateway channelGateway;
    private final showroomz.domain.contract.repository.ContractTerminationRequestRepository terminationRequestRepository;
    private final showroomz.domain.contract.repository.ContractDraftApprovalRepository draftApprovalRepository;
    private final showroomz.domain.groupbuy.repository.GroupBuyRepository groupBuyRepository;
    private final showroomz.domain.groupbuy.repository.GroupBuyChangeRequestRepository groupBuyChangeRequestRepository;
    private final ContractClauseVersionRepository clauseVersionRepository;
    private final ConnectionRepository connectionRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ContractNumberGenerator contractNumberGenerator;
    private final ContractHistoryRecorder historyRecorder;
    private final ContractProposalImporter proposalImporter;
    private final ContractNotifier contractNotifier;
    private final ApplicationEventPublisher eventPublisher;
    private final CreatorSanctionGuard creatorSanctionGuard;

    // ── P3 · 작성 · 임시저장 ────────────────────────────────────────────────

    /** 빈 초안 생성(B1). 조건은 여기서 받지 않는다 — 작성 화면이 열린 뒤 PUT으로 채운다. */
    public ContractCreateResponse create(String sellerEmail, ContractCreateRequest request) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        // 브랜드 정지 중에는 새 계약을 시작하지 않는다(§51-1 · 52 설계서 7절) — 작성중 계약의 수정 · 삭제는 그대로다.
        brandSanctionGuard.requireNotSuspended(market,
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_CREATE);
        // 탈퇴 신청 심사 중에도 새 계약을 시작하지 않는다(51 설계서 7-2 · 시안 4-I).
        brandWithdrawalGuard.requireNoPending(market.getId(),
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_CREATE);

        Creator creator = null;
        Connection connection = null;
        ContractProposalImporter.Importable imported = null;
        if (request.proposalSendId() != null) {
            // 대화방 [이 조건으로 계약 작성](61 설계서 9-1) — 상대는 그 건의 인플루언서로 고정한다.
            imported = proposalImporter.require(market, request.proposalSendId());
            if (request.creatorId() != null && !request.creatorId().equals(imported.send().getCreatorId())) {
                throw new BusinessException(ErrorCode.CONTRACT_COUNTERPARTY_FIXED);
            }
            connection = imported.connection();
            creator = connection.getCreator();
        } else if (request.creatorId() != null) {
            // 스레드 경유 진입 — 상대를 고정한다(§25-5-1). 연결 근거는 요청이 보낸 connectionId가 아니라
            // 지금 실제로 CONNECTED인 연결에서 가져온다. 보내온 id를 믿으면 남의 연결을 붙일 수 있다.
            connection = requireConnectedPair(market.getId(), request.creatorId());
            creator = connection.getCreator();
        }

        Contract contract = contractRepository.save(Contract.createDraft(market, creator, connection));
        historyRecorder.recordBySeller(contract, ContractEventType.CREATED, null, LocalDateTime.now());
        if (imported != null) {
            ContractUpdateRequest values = proposalImporter.toValues(imported, LocalDateTime.now()).values();
            applyTerms(contract, values);
            contract.replaceItems(buildItems(contract, market, values.items()));
            contract.markImportedFrom(imported.send().getId());
            contractRepository.saveAndFlush(contract);
        }

        return new ContractCreateResponse(contract.getId(), contract.getVersion());
    }

    /** 임시저장(B1·B2) — 전체 교체. 형식만 보고 「필수」는 보지 않는다(설계서 0-3). */
    public ContractDetailResponse update(String sellerEmail, Long contractId, ContractUpdateRequest request) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);

        requireEditable(contract);
        // 정지 중 초안은 열람 · 삭제만 — 작성 · 수정 · 임시저장을 막는다(ui-partner-15 S4a · 1017 설계서 8-1).
        brandSanctionGuard.requireNotSuspended(market,
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_UPDATE);

        // 버전 검사와 증가를 조건부 UPDATE 하나로 한다(설계서 3-3·3-4). 읽어서 비교만 하면
        // ① 동시 요청 둘이 같은 버전을 보고 나란히 통과하고 ② 항목만 바꾼 저장은 계약 행을
        // 더럽히지 않아 JPA가 버전을 올리지도 않는다 — 두 탭의 저장이 서로를 말없이 덮는다.
        if (contractRepository.bumpVersion(contractId, request.version(), LocalDateTime.now()) == 0) {
            throw new BusinessException(ErrorCode.CONTRACT_MODIFIED_ELSEWHERE);
        }
        // 위 UPDATE가 영속성 컨텍스트를 비웠다 — 올라간 버전으로 다시 읽어 그 위에 값을 얹는다.
        contract = accessGuard.loadOwned(contractId, market);

        applyCounterparty(contract, market, request.creatorId());
        applyTerms(contract, request);
        contract.replaceItems(buildItems(contract, market, request.items()));
        if (request.proposalSendId() != null) {
            // 「제안서에서 가져오기」 근거(9-1) — 같은 상대의 수락 · 연결된 건만.
            ContractProposalImporter.Importable imported = proposalImporter.require(market, request.proposalSendId());
            if (contract.getCreator() == null || !contract.getCreator().getId().equals(imported.send().getCreatorId())) {
                throw new BusinessException(ErrorCode.PROPOSAL_IMPORT_NOT_ALLOWED);
            }
            contract.markImportedFrom(imported.send().getId());
        }

        // 저장 결과를 그대로 돌려준다 — 서버가 초기화한 값(상품이 바뀐 행의 공구가·리워드율)과
        // 올라간 버전을 FE가 다시 조회하지 않고 화면에 반영할 수 있어야 한다.
        contractRepository.saveAndFlush(contract);
        return detailAssembler.assemble(contract);
    }

    /**
     * 작성중·검토 반려만 지운다. 검토 대기 이후는 어드민이 보고 있거나 상대에게 나간 계약이라
     * 되돌림은 취소이지 삭제가 아니다(설계서 4-2).
     *
     * <p>행을 지우지 않고 표시만 한다 — 검토 반려 계약은 계약번호·어드민 반려 이력·제출본 PDF를
     * 이미 가지고 있다. 표시된 계약은 파트너센터·어드민 어디에서도 조회되지 않는다.
     */
    public void delete(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);

        if (!contract.isDeletable()) {
            throw new BusinessException(ErrorCode.CONTRACT_EDIT_LOCKED);
        }

        LocalDateTime now = LocalDateTime.now();
        // 이력을 먼저 쌓는다 — 아래 UPDATE가 0행이면 예외로 함께 롤백된다.
        historyRecorder.recordBySeller(contract, ContractEventType.DELETED, null, now);
        // 다른 탭의 검토 요청과 경합하면 한쪽만 1행을 얻는다 — 읽은 뒤 상태가 바뀐 것이다.
        if (contractRepository.softDelete(contract.getId(), ContractStatus.DELETABLE, now) == 0) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }
    }

    // ── P4 · 검증 ──────────────────────────────────────────────────────────

    /**
     * 「제안서에서 가져오기」 미리보기(61 설계서 9-1) — 저장하지 않은 초안에 값을 얹어 지금 상품 상태로 하드 검증을 돌린다.
     * 빈 칸(REQUIRED)은 빼고 내린다 — 가져온 직후 「직접 입력」 칸(지급 시점 · 최소 물량)이 비어 있는 건 당연하다.
     */
    @Transactional(readOnly = true)
    public showroomz.api.seller.contract.dto.ContractProposalImportResponse previewProposalImport(String sellerEmail, Long proposalSendId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        ContractProposalImporter.Importable in = proposalImporter.require(market, proposalSendId);
        ContractProposalImporter.Imported imported = proposalImporter.toValues(in, LocalDateTime.now());
        Contract draft = Contract.createDraft(market, in.connection().getCreator(), in.connection());
        applyTerms(draft, imported.values());
        draft.replaceItems(buildItems(draft, market, imported.values().items()));
        List<ContractViolation> violations = contractValidator.validate(draft, market.getId(), LocalDateTime.now()).violations().stream()
                .filter(v -> v.kind() != showroomz.domain.contract.type.ContractViolationKind.REQUIRED).toList();
        return new showroomz.api.seller.contract.dto.ContractProposalImportResponse(in.send().getId(), in.send().getCreatorId(),
                in.connection().getCreator().getShowroomName(), imported.values(), imported.periodClearedReason(), violations);
    }

    /** 상태를 바꾸지 않고 하드·경고 판정만 돌려준다(설계서 2-4). */
    @Transactional(readOnly = true)
    public ContractValidationResponse validate(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);

        ContractValidator.Result result =
                contractValidator.validate(contract, market.getId(), LocalDateTime.now());
        return ContractValidationResponse.of(result.violations(), result.warnings());
    }

    // ── P5 · 상태 전이 ──────────────────────────────────────────────────────

    /**
     * 검토 요청(B3c) — 한 트랜잭션이 하는 일:
     * 상태 판정 → 스냅샷 정가 갱신 → 하드 전량 재검증 → 경고 판정·대조 → 계약번호 부여 →
     * 조항 버전 고정 → 상태 전이 → 이력 append → 어드민 통지.
     *
     * <p>번호 부여가 전이와 같은 트랜잭션 안에 있어야 번호 없는 REVIEW_PENDING이 생기지 않는다.
     */
    public ContractDetailResponse requestReview(String sellerEmail, Long contractId,
                                                ContractReviewRequestRequest request) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        requireEditable(contract);
        brandSanctionGuard.requireNotSuspended(market,
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_REVIEW_REQUEST);
        // 탈퇴 신청 심사 중 검토 요청은 새 의무(서명 → 공구)를 만든다 — 잠금의 실질 관문(51 설계서 7-2).
        brandWithdrawalGuard.requireNoPending(market.getId(),
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_REVIEW_REQUEST);
        // 정지 · 탈퇴 심사 중인 인플루언서에게는 새 계약을 보내지 않는다(§51-1 · S7 · 53 설계서 4-2).
        creatorSanctionGuard.requireCanReceiveContract(contract.getCreator());

        LocalDateTime now = LocalDateTime.now();

        refreshItemSnapshots(contract);

        ContractValidator.Result result = contractValidator.validate(contract, market.getId(), now);
        if (!result.canSubmit()) {
            throw new ContractValidationException(result.violations());
        }
        requireWarningsAcknowledged(result, request.acknowledgedWarningsOrEmpty());

        // 조건부 UPDATE가 경합을 막는다 — 어드민의 [검토 통과]와 동시에 들어오면 하나는 0행이 된다.
        int changed = contractRepository.transitionStatusFromAny(
                contract.getId(),
                List.of(ContractStatus.DRAFT, ContractStatus.REVIEW_REJECTED),
                ContractStatus.REVIEW_PENDING);
        if (changed == 0) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }

        String contractNumber = contract.getContractNumber() == null
                ? contractNumberGenerator.generate(now)
                : contract.getContractNumber();

        ContractClauseVersion clauseVersion = clauseVersionRepository
                .findFirstByStatusOrderByEffectiveDateDescIdDesc(ContractClauseVersionStatus.EFFECTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_CLAUSE_VERSION_NOT_FOUND));

        String warningFlags = joinWarningFlags(result.distinctWarningCodes());
        contract.applyReviewRequested(contractNumber, clauseVersion, warningFlags, now);

        historyRecorder.recordBySeller(contract, ContractEventType.REVIEW_REQUESTED,
                warningFlags == null ? null : "확인한 주의 항목: " + warningFlags, now);
        contractNotifier.notifyAdmin(contract, ContractEventType.REVIEW_REQUESTED.name());

        contractRepository.saveAndFlush(contract);
        // 제출본 PDF는 커밋 이후 별도 스레드가 만든다(ContractSubmitDraftListener) — 렌더링·업로드(10초 안팎)를
        // 이 응답과 계약 행 잠금이 기다리지 않게 한다. 그래서 이 응답의 documents에는 아직 실리지 않는다.
        // 실패하면 생성본은 어드민 첫 다운로드가 만든다(기존 경로).
        eventPublisher.publishEvent(new ContractReviewRequestedEvent(contract.getId()));
        return detailAssembler.assemble(contract);
    }

    /**
     * 검토 요청 취소(B3c) — 작성중으로 되돌린다. <b>종결이 아니고 사유도 받지 않는다</b>(설계서 3-2).
     * 브랜드에게 계약 취소(종결)는 없다 — 발송 전의 되돌림은 이것뿐이고, 발송 이후 취소는 운영자 몫이다.
     */
    public ContractDetailResponse cancelReviewRequest(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);

        if (contract.getStatus() != ContractStatus.REVIEW_PENDING) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }

        int changed = contractRepository.transitionStatus(
                contract.getId(), ContractStatus.REVIEW_PENDING, ContractStatus.DRAFT);
        if (changed == 0) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }

        LocalDateTime now = LocalDateTime.now();
        contract.applyReviewRequestCanceled();

        historyRecorder.recordBySeller(contract, ContractEventType.REVIEW_REQUEST_CANCELED, null, now);
        // 어드민은 이미 검토를 시작했을 수 있다 — 상대에게는 아직 아무것도 가지 않았으므로 통지하지 않는다.
        contractNotifier.notifyAdmin(contract, ContractEventType.REVIEW_REQUEST_CANCELED.name());

        contractRepository.saveAndFlush(contract);
        return detailAssembler.assemble(contract);
    }

    // ── P6 · 체결 이후 ─────────────────────────────────────────────────────

    /**
     * [서명 안내 다시 받기] — 상태는 변하지 않는다. 요청은 발송이 아니다.
     *
     * <p>횟수 제한은 정책 미정(§28-8 D #7)이라 만들지 않되 연타는 막는다 —
     * 미처리 요청이 이미 있으면 새 행 대신 그 요청을 돌려준다(설계서 3-6).
     */
    public ContractResendRequestResponse requestResend(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);

        if (contract.getStatus() != ContractStatus.SIGNING) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }
        // 정지 중에는 체결로 가는 재발송도 요청하지 않는다(ui-partner-15 S4b).
        brandSanctionGuard.requireNotSuspended(market,
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_RESEND_REQUEST);
        // 내가 이미 서명했으면 다시 받을 안내가 없다(§26-B4a) — 상대의 안내를 브랜드가 대신
        // 요청하는 경로는 시안에 없다. 스튜디오의 [서명 안내 다시 받기]와 같은 판정이다.
        if (contract.getBrandSignedAt() != null) {
            throw new BusinessException(ErrorCode.CONTRACT_RESEND_NOT_ALLOWED);
        }

        return resendRequestRepository
                .findFirstByContractIdAndRequesterTypeAndHandledAtIsNullOrderByRequestedAtDesc(
                        contract.getId(), ContractActorType.SELLER)
                .map(existing -> new ContractResendRequestResponse(
                        existing.getId(), existing.getRequestedAt(), true))
                .orElseGet(() -> {
                    LocalDateTime now = LocalDateTime.now();
                    ContractResendRequest saved = resendRequestRepository.save(ContractResendRequest.of(
                            contract, ContractActorType.SELLER, market.getId(), now));
                    // 요청은 내 운영팀 채널에 카드로 등록된다 — 운영자가 거기서 재발송 완료를 알린다(36 설계 5-1).
                    ContractChannelGateway.ChannelCard card = channelGateway.postResendRequestCard(contract, saved);
                    saved.attachCard(card.threadId(), card.messageId());
                    historyRecorder.recordBySeller(contract, ContractEventType.RESEND_REQUESTED, null, now);
                    contractNotifier.notifyAdmin(contract, ContractEventType.RESEND_REQUESTED.name());
                    return new ContractResendRequestResponse(saved.getId(), saved.getRequestedAt(), false);
                });
    }

    /**
     * [해지 요청](파트너 08 B5 · 09 C4 · 1021 설계서 1-4 · 결정 노트 기-05 【잠정】) — 성립 뒤 · 공구 오픈 전에만. 계약은 그대로 체결완료다 —
     * 운영자가 상대방 동의를 운영팀 채널에서 확인해 [해지 처리]를 하면 종결된다. 상대(인플루언서) 운영팀 채널에 「동의 확인」 카드가 붙는다.
     *
     * <p>내 계정 이용 정지 중에도 받는다 — 해지는 새로 벌이는 일이 아니라 거두는 일이다(1021 설계서 14절 Q3).
     */
    public ContractDetailResponse requestTermination(String sellerEmail, Long contractId,
                                                     ContractTerminationRequestRequest request) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        if (request.reasonCode().requiresMemo() && (request.memo() == null || request.memo().isBlank())) {
            throw new BusinessException(ErrorCode.GROUP_BUY_REASON_MEMO_REQUIRED);
        }
        showroomz.domain.groupbuy.entity.GroupBuy groupBuy = contract.getGroupBuyId() == null ? null
                : groupBuyRepository.findForUpdate(contract.getGroupBuyId()).orElse(null);
        if (!showroomz.domain.contract.service.ContractTerminationPolicy.isTerminable(contract, groupBuy)) {
            throw new BusinessException(ErrorCode.CONTRACT_TERMINATION_NOT_ALLOWED);
        }
        // 검토 중인 공구 변경 요청(중단 · 조기 마감)과 겹치지 않게 한다.
        if (groupBuy != null && groupBuyChangeRequestRepository.findByGroupBuyIdOrderByRequestedAtDescIdDesc(groupBuy.getId())
                .stream().anyMatch(showroomz.domain.groupbuy.entity.GroupBuyChangeRequest::isPending)) {
            throw new BusinessException(ErrorCode.GROUP_BUY_REQUEST_ALREADY_PENDING);
        }
        if (terminationRequestRepository.findPending(contract.getId()).isPresent()) {
            throw new BusinessException(ErrorCode.CONTRACT_TERMINATION_ALREADY_PENDING);
        }
        LocalDateTime now = LocalDateTime.now();
        String memo = request.memo() == null || request.memo().isBlank() ? null : request.memo().trim();
        showroomz.domain.contract.entity.ContractTerminationRequest saved = terminationRequestRepository.save(
                showroomz.domain.contract.entity.ContractTerminationRequest.of(contract, ContractActorType.SELLER,
                        market.getId(), request.reasonCode(), memo, contract.getGroupBuyId(), now));
        ContractChannelGateway.ChannelCard card = channelGateway.postTerminationConsentCard(contract, saved);
        saved.attachConsentCard(card.messageId());
        historyRecorder.recordBySeller(contract, ContractEventType.TERMINATION_REQUESTED,
                request.reasonCode().getLabel(), now);
        contractNotifier.notifyCounterparty(contract, "TERMINATION_REQUESTED");
        contractNotifier.notifyAdmin(contract, ContractEventType.TERMINATION_REQUESTED.name());
        terminationRequestRepository.flush();
        return detailAssembler.assemble(contract);
    }

    /** 해지 요청 철회 — 처리 전(PENDING)만. */
    /**
     * [기획 제외] 해지 요청 취소 — 보낸 해지 요청은 취소할 수 없다(수정요청 Y-8). 항상 409.
     * 폐기 전 동작은 {@link #wouldWithdrawTermination}으로 남긴다(CLAUDE.md 메서드 단위 기획 제외).
     */
    public ContractDetailResponse withdrawTermination(String sellerEmail, Long contractId) {
        throw new BusinessException(ErrorCode.CONTRACT_TERMINATION_WITHDRAW_NOT_ALLOWED);
    }

    /** 폐기 전 해지 요청 철회 — 호출하지 않는다. 기획이 되살리면 {@link #withdrawTermination}이 이것을 부르게 한다. */
    ContractDetailResponse wouldWithdrawTermination(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        showroomz.domain.contract.entity.ContractTerminationRequest pending = terminationRequestRepository
                .findPending(contract.getId())
                .filter(r -> r.getRequesterType() == ContractActorType.SELLER)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_TERMINATION_REQUEST_NOT_PENDING));
        LocalDateTime now = LocalDateTime.now();
        pending.close(showroomz.domain.contract.type.ContractTerminationRequestStatus.WITHDRAWN, market.getId(), now);
        historyRecorder.recordBySeller(contract, ContractEventType.TERMINATION_REQUEST_WITHDRAWN, null, now);
        terminationRequestRepository.flush();
        return detailAssembler.assemble(contract);
    }

    /** 초안 승인 기록 추가(1021 설계서 1-8 · 기-30) — 계약 성립 이후 · 기록 전용(정지 중에도 받는다). */
    public ContractDetailResponse recordDraftApproval(String sellerEmail, Long contractId,
                                                      ContractDraftApprovalRequest request) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        if (contract.getEstablishedAt() == null) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime approvedAt = request.approvedAt() == null ? now : request.approvedAt();
        if (approvedAt.isAfter(now)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "승인 일시는 지금 이전이어야 합니다.");
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        showroomz.domain.contract.entity.ContractDraftApproval approval = draftApprovalRepository.save(
                showroomz.domain.contract.entity.ContractDraftApproval.of(contract.getId(),
                market.getId(), request.title().trim(), approvedAt, request.threadMessageId(), note, now));
        // 초안 제출에 대한 회신이면 그 제출을 「승인」으로 닫는다(B-13) — 승인 간주 배치와 겹치면 먼저 반영된 쪽만 남는다.
        if (request.submissionId() != null) {
            draftReviewService.approve(contract, request.submissionId(), approval.getId(), now);
            contract = accessGuard.loadOwned(contractId, market);   // 조건부 UPDATE 가 영속성 컨텍스트를 비웠다
        }
        historyRecorder.recordBySeller(contract, ContractEventType.DRAFT_APPROVAL_RECORDED, request.title().trim(), now);
        draftApprovalRepository.flush();
        return detailAssembler.assemble(contract);
    }

    /** 사전 검수 수정 요청 회신(B-13 · 계약서 제8조) — 회신 기한 안이면 승인 간주되지 않는다. */
    public ContractDetailResponse requestDraftRevision(String sellerEmail, Long contractId, Long submissionId,
                                                       showroomz.api.seller.contract.dto.ContractDraftRevisionRequest request) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        draftReviewService.requestRevision(contract, submissionId, market.getId(), request.note(), LocalDateTime.now());
        return detailAssembler.assemble(accessGuard.loadOwned(contractId, market));
    }

    /** 초안 승인 기록 삭제(잘못 적은 기록) — 행은 남긴다. */
    public ContractDetailResponse deleteDraftApproval(String sellerEmail, Long contractId, Long approvalId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        showroomz.domain.contract.entity.ContractDraftApproval approval = draftApprovalRepository
                .findByIdAndContractIdAndDeletedAtIsNull(approvalId, contract.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_NOT_FOUND));
        approval.delete(LocalDateTime.now());
        draftApprovalRepository.flush();
        return detailAssembler.assemble(contract);
    }

    /**
     * [기획 제외] 고정 지급비 [지급 완료 기록] — 플랫폼은 직접 지급을 기록하지 않는다(수정요청 J-6). 항상 409.
     * 폐기 전 동작은 {@link #wouldRecordFixedFeePayment}으로 남긴다(CLAUDE.md 메서드 단위 기획 제외).
     */
    public ContractDetailResponse recordFixedFeePayment(String sellerEmail, Long contractId) {
        throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
    }

    /** 폐기 전 지급 완료 기록 — 호출하지 않는다. 기획이 되살리면 {@link #recordFixedFeePayment}이 이것을 부르게 한다. */
    ContractDetailResponse wouldRecordFixedFeePayment(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);

        if (contract.getStatus() != ContractStatus.CONCLUDED || !contract.hasFixedFee()) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }
        if (contract.getFixedFeePaidAt() != null) {
            throw new BusinessException(ErrorCode.CONTRACT_FIXED_FEE_ALREADY_PAID);
        }

        LocalDateTime now = LocalDateTime.now();
        int changed = contractRepository.markFixedFeePaid(contract.getId(), now);
        if (changed == 0) {
            // 읽은 뒤 커밋된 다른 요청이 먼저 기록했다.
            throw new BusinessException(ErrorCode.CONTRACT_FIXED_FEE_ALREADY_PAID);
        }

        contract.applyFixedFeePaid(now);
        historyRecorder.recordBySeller(contract, ContractEventType.FIXED_FEE_PAID, null, now);
        contractNotifier.notifyCounterparty(contract, ContractEventType.FIXED_FEE_PAID.name());

        contractRepository.saveAndFlush(contract);
        return detailAssembler.assemble(contract);
    }

    /**
     * 「이 조건으로 새 계약 작성」(§26-5). 복사가 아니라 <b>새 행 생성</b>이다 —
     * 원 계약은 그대로 종결 상태로 남는다.
     *
     * <p>진행 중 계약의 복제는 허용하지 않는다. 같은 조건의 계약 2건이 동시에 검토 큐에 올라가는
     * 상황을 기획이 다룬 적 없다(설계서 4-3).
     */
    public ContractDuplicateResponse duplicate(String sellerEmail, Long contractId) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract source = accessGuard.loadOwned(contractId, market);

        if (!ContractStatus.DUPLICABLE.contains(source.getStatus())) {
            throw new BusinessException(ErrorCode.CONTRACT_NOT_DUPLICABLE);
        }
        // 복제도 새 계약의 시작이다 — create 와 같은 가드(이 경로가 가드를 우회하지 않게 · 1017 설계서 8-1).
        brandSanctionGuard.requireNotSuspended(market,
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_CREATE);
        brandWithdrawalGuard.requireNoPending(market.getId(),
                showroomz.domain.member.brand.type.BrandBlockedAction.CONTRACT_CREATE);

        Contract copy = Contract.createDraft(market, source.getCreator(), source.getConnection());
        copy.updateTerms(
                source.getTitle(),
                // 과거 날짜를 그대로 복사하면 H5(시작 일시 ≥ 검토 요청일 + 7일)에 즉시 걸린다.
                // 게시 완료 기한은 기간에 연동되므로 함께 비운다(§26-5).
                null, null,
                source.getFixedFeeAmount(),
                source.getFixedFeeTrigger(),
                // 고지 확인은 다시 받는다 — 새 계약의 동의를 옛 계약의 체크로 대신할 수 없다.
                null,
                source.getContentFeedCount(),
                source.getContentReelsCount(),
                source.getContentStoryCount(),
                null,
                source.getSecondaryUseAllowed(),
                source.getSecondaryUsePeriodType(),
                source.getSecondaryUseMonths(),
                source.getBrandPreReview(),
                source.getNote());
        copy.updateAgreementTerms(source.getPostRetentionDays(), source.getSampleProvided(),
                source.getSampleComposition(), source.getSecondaryUseScope());
        copy.markDuplicatedFrom(source.getId());

        List<ContractItem> copiedItems = new ArrayList<>();
        for (ContractItem item : source.getItems()) {
            ContractItem copiedItem = ContractItem.builder()
                    .product(item.getProduct())
                    .productName(item.getProductName())
                    .regularPrice(item.getRegularPrice())
                    .groupBuyPrice(item.getGroupBuyPrice())
                    .rewardRate(item.getRewardRate())
                    .sortOrder(item.getSortOrder())
                    .build();
            // 옵션 행도 복사한다. 그 사이 지워진 옵션(variant null)은 그대로 넘어가 검증 응답에
            // ITEM_OPTIONS_MISMATCH로 실린다 — 서버가 수량을 새 옵션에 임의 배분하지 않는다.
            copiedItem.replaceOptions(item.getOptions().stream()
                    .map(option -> ContractItemOption.builder()
                            .variant(option.getVariant())
                            .variantName(option.getVariantName())
                            .regularPrice(option.getRegularPrice())
                            .minQuantity(option.getMinQuantity())
                            .sortOrder(option.getSortOrder())
                            .build())
                    .toList());
            copiedItems.add(copiedItem);
        }
        copy.replaceItems(copiedItems);

        Contract saved = contractRepository.save(copy);
        // 상품이 미진열로 바뀌었거나 정가가 내려갔을 수 있다. 옛 정가를 들고 있으면 H1이 통과해버린다.
        refreshItemSnapshots(saved);

        LocalDateTime now = LocalDateTime.now();
        historyRecorder.recordBySeller(saved, ContractEventType.CREATED,
                "계약 %s의 조건으로 재작성".formatted(
                        source.getContractNumber() == null ? source.getId().toString() : source.getContractNumber()),
                now);

        contractRepository.flush();
        ContractValidator.Result result = contractValidator.validate(saved, market.getId(), now);

        return new ContractDuplicateResponse(
                saved.getId(),
                source.getId(),
                ContractValidationResponse.of(result.violations(), result.warnings()));
    }

    // ── 공통 ───────────────────────────────────────────────────────────────

    /** §25-4의 잠금 구간을 서버가 집행한다. 허용 집합은 딱 둘 — DRAFT, REVIEW_REJECTED. */
    private void requireEditable(Contract contract) {
        if (!contract.isEditable()) {
            throw new BusinessException(ErrorCode.CONTRACT_EDIT_LOCKED);
        }
    }

    private Connection requireConnectedPair(Long marketId, Long creatorId) {
        return connectionRepository.findConnectedPair(marketId, creatorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_COUNTERPARTY_NOT_CONNECTED));
    }

    private void applyCounterparty(Contract contract, Market market, Long requestedCreatorId) {
        if (contract.isCounterpartyFixed()) {
            Long fixedId = contract.getCreator() == null ? null : contract.getCreator().getId();
            if (!Objects.equals(fixedId, requestedCreatorId)) {
                throw new BusinessException(ErrorCode.CONTRACT_COUNTERPARTY_FIXED);
            }
            return;
        }
        if (requestedCreatorId == null) {
            contract.changeCounterparty(null, null);
            return;
        }
        // 상대는 임시저장 시점에도 연결됨만 고를 수 있다(§25-4) — 검토 요청 때 또 본다.
        Connection connection = requireConnectedPair(market.getId(), requestedCreatorId);
        // 연결은 상대 검증의 근거일 뿐 여기서 고정 표시로 저장하지 않는다 —
        // connection_id가 채워진 계약은 「스레드 경유로 상대가 고정된 계약」이라는 뜻이다.
        contract.changeCounterparty(connection.getCreator(), null);
    }

    private void applyTerms(Contract contract, ContractUpdateRequest request) {
        LocalDateTime noticeAgreedAt = contract.getFixedFeeNoticeAgreedAt();
        if (Boolean.TRUE.equals(request.fixedFeeNoticeAgreed())) {
            // 이미 체크돼 있으면 시각을 갱신하지 않는다 — 언제 확인했는지가 기록의 요점이다.
            if (noticeAgreedAt == null) {
                noticeAgreedAt = LocalDateTime.now();
            }
        } else {
            noticeAgreedAt = null;
        }

        contract.updateTerms(
                trimToNull(request.title()),
                request.groupBuyStartAt(),
                request.groupBuyEndAt(),
                request.fixedFeeAmount(),
                request.fixedFeeTrigger(),
                noticeAgreedAt,
                request.contentFeedCount(),
                request.contentReelsCount(),
                request.contentStoryCount(),
                request.contentDueDate(),
                request.secondaryUseAllowed(),
                request.secondaryUsePeriodType(),
                request.secondaryUseMonths(),
                request.brandPreReview(),
                trimToNull(request.note()));
        // 2차 활용 허용 여부가 먼저 들어가야 범위를 지울지 정한다 — updateTerms 뒤에 부른다.
        contract.updateAgreementTerms(
                request.postRetentionDays(),
                request.sampleProvided(),
                trimToNull(request.sampleComposition()),
                trimToNull(request.secondaryUseScope()));
    }

    /**
     * 항목 배열을 통째로 다시 만든다. sort_order는 배열 index다.
     *
     * <p>형식 위반(10원 단위·소수점 자릿수)만 400으로 막는다 — 값이 비어 있는 것은 막지 않는다.
     */
    private List<ContractItem> buildItems(Contract contract, Market market,
                                          List<ContractUpdateRequest.Item> requestItems) {
        if (requestItems == null || requestItems.isEmpty()) {
            return List.of();
        }

        Map<Long, ContractItem> existingById = new HashMap<>();
        for (ContractItem item : contract.getItems()) {
            existingById.put(item.getId(), item);
        }

        List<ContractViolation> formViolations = new ArrayList<>();
        List<ContractItem> built = new ArrayList<>();
        Map<Long, List<ProductVariant>> variantsByProduct = loadVariants(requestItems);

        for (int index = 0; index < requestItems.size(); index++) {
            ContractUpdateRequest.Item request = requestItems.get(index);
            String prefix = "items[%d]".formatted(index);

            Product product = resolveProduct(market, request.productId());

            ContractItem existing = request.contractItemId() == null
                    ? null : existingById.get(request.contractItemId());
            boolean productChanged = existing != null
                    && !Objects.equals(existing.getProductId(), request.productId());

            Integer groupBuyPrice = productChanged ? null : request.groupBuyPrice();
            BigDecimal rewardRate = productChanged ? null : request.rewardRate();
            List<ContractUpdateRequest.Option> requestedOptions =
                    productChanged ? List.of() : request.optionsOrEmpty();

            if (groupBuyPrice != null && groupBuyPrice % 10 != 0) {
                formViolations.add(ContractViolation.of(ContractViolationCode.H2, prefix + ".groupBuyPrice"));
            }
            if (rewardRate != null && rewardRate.stripTrailingZeros().scale() > 1) {
                formViolations.add(ContractViolation.of(
                        ContractViolationCode.ITEM_REWARD_RATE_SCALE, prefix + ".rewardRate"));
            }

            ContractItem item = ContractItem.builder()
                    .product(product)
                    // 상품명·정가는 지금 값을 복사해 둔다. 검토 요청 시점에 한 번 더 갱신된다(설계서 0-5).
                    .productName(product == null ? null : product.getName())
                    .regularPrice(product == null ? null : product.getRegularPrice())
                    .groupBuyPrice(groupBuyPrice)
                    .rewardRate(rewardRate)
                    .sortOrder(index)
                    .build();
            item.replaceOptions(buildOptions(product, requestedOptions, variantsByProduct));
            built.add(item);
        }

        if (!formViolations.isEmpty()) {
            throw new ContractValidationException(formViolations);
        }
        return built;
    }

    /** 요청에 실린 상품들의 옵션 전량 — 행마다 읽지 않고 한 번에 읽는다. */
    private Map<Long, List<ProductVariant>> loadVariants(List<ContractUpdateRequest.Item> requestItems) {
        List<Long> productIds = requestItems.stream()
                .map(ContractUpdateRequest.Item::productId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productVariantRepository.findByProductIdsOrderByVariantId(productIds).stream()
                .collect(Collectors.groupingBy(variant -> variant.getProduct().getProductId(),
                        LinkedHashMap::new, Collectors.toList()));
    }

    /**
     * 옵션 행 = <b>상품의 현재 옵션 전량</b>(옵션 계획서 0절 「옵션 행의 집합」). 요청은 옵션별 수량만 싣는다.
     *
     * <p>행 집합을 FE가 아니라 상품이 정하게 하는 이유 — FE가 옵션 하나를 빠뜨려도 그 옵션이 계약에서 사라지지
     * 않고 수량 null로 남아 검토 요청 때 잡힌다. 빼는 조작은 없다 — 수량 0은 「확보 약속 없음」이다.
     *
     * <p>남의 상품 옵션·중복 옵션은 400이다 — 남의 옵션을 받으면 그 옵션명·정가가 이 계약에 스냅샷으로 들어온다
     * ({@link #resolveProduct}의 소유 검사와 같은 이유).
     */
    private List<ContractItemOption> buildOptions(Product product, List<ContractUpdateRequest.Option> requested,
                                                  Map<Long, List<ProductVariant>> variantsByProduct) {
        if (product == null) {
            if (!requested.isEmpty()) {
                throw new BusinessException(ErrorCode.CONTRACT_ITEM_OPTION_NOT_OF_PRODUCT);
            }
            return List.of();
        }

        List<ProductVariant> variants = variantsByProduct.getOrDefault(product.getProductId(), List.of());
        Set<Long> variantIds = variants.stream().map(ProductVariant::getVariantId).collect(Collectors.toSet());

        Map<Long, Integer> quantities = new HashMap<>();
        for (ContractUpdateRequest.Option option : requested) {
            if (!variantIds.contains(option.variantId())) {
                throw new BusinessException(ErrorCode.CONTRACT_ITEM_OPTION_NOT_OF_PRODUCT);
            }
            if (quantities.containsKey(option.variantId())) {
                throw new BusinessException(ErrorCode.CONTRACT_ITEM_OPTION_DUPLICATED);
            }
            quantities.put(option.variantId(), option.minQuantity());
        }

        return variants.stream()
                .map(variant -> ContractItemOption.snapshotOf(variant, quantities.get(variant.getVariantId())))
                .toList();
    }

    /**
     * 임시저장 단계에서는 <b>소유</b>만 본다. 진열 여부는 검토 요청 때 본다 —
     * 작성 도중 잠깐 미진열이 된 상품 때문에 임시저장이 실패하면 안 된다.
     * 남의 상품은 다르다 — 상품명·정가를 스냅샷으로 복사하는 순간 남의 상품 정보가 이 계약에 들어온다.
     */
    private Product resolveProduct(Market market, Long productId) {
        if (productId == null) {
            return null;
        }
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        if (product.getMarket() == null || !market.getId().equals(product.getMarket().getId())) {
            throw new BusinessException(ErrorCode.CONTRACT_PRODUCT_NOT_OWNED);
        }
        return product;
    }

    /**
     * 스냅샷 정가를 현재 상품 정가로 맞춘다 — 그래야 H1을 지금 값으로 다시 볼 수 있다(설계서 2-2).
     * 옵션명·옵션 정가도 함께 맞춘다({@link ContractItem#refreshSnapshot}).
     */
    private void refreshItemSnapshots(Contract contract) {
        for (ContractItem item : contract.getItems()) {
            Product product = item.getProduct();
            if (product != null) {
                item.refreshSnapshot(product.getName(), product.getRegularPrice());
            }
        }
    }

    /**
     * 서버가 판정한 경고 집합과 사용자가 확인한 집합이 다르면 409로 되돌려 모달을 다시 띄우게 한다 —
     * 모달을 본 뒤 다른 탭에서 값을 고쳤을 수 있다(설계서 2-3).
     */
    private void requireWarningsAcknowledged(ContractValidator.Result result, List<String> acknowledged) {
        Set<String> expected = new TreeSet<>(result.distinctWarningCodes());
        Set<String> actual = new TreeSet<>(acknowledged);
        if (!expected.equals(actual)) {
            throw new BusinessException(ErrorCode.CONTRACT_WARNING_MISMATCH);
        }
    }

    private String joinWarningFlags(List<String> codes) {
        return codes.isEmpty() ? null : String.join(",", codes);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
