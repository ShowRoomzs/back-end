package showroomz.api.admin.creator.service;

import showroomz.api.admin.common.AdminMemberTodoQueries.Side;
import showroomz.api.admin.common.AdminMemberTodos;
import showroomz.api.admin.common.AdminMemberListPager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberMasker;
import showroomz.api.admin.common.AdminReasonOption;
import showroomz.api.admin.common.AdminSuspensionTermPreview;
import showroomz.api.admin.common.MemberNumber;
import showroomz.api.admin.creator.dto.AdminCreatorDto.*;
import showroomz.api.admin.creator.repository.AdminCreatorListQueryRepository;
import showroomz.api.admin.creator.repository.AdminCreatorQueryRepository;
import showroomz.domain.changerequest.repository.ChangeRequestRepository;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.WithholdingType;
import showroomz.domain.groupbuy.type.GroupBuyEventType;
import showroomz.domain.history.type.DeviceType;
import showroomz.domain.member.common.type.MemberType;
import showroomz.domain.member.common.type.MemberWithdrawalStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.entity.CreatorPrivacyAccessLog;
import showroomz.domain.member.creator.entity.CreatorSanction;
import showroomz.domain.member.creator.entity.CreatorWithdrawalRequest;
import showroomz.domain.member.creator.repository.CreatorFollowRepository;
import showroomz.domain.member.creator.repository.CreatorPrivacyAccessLogRepository;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.repository.CreatorSanctionRepository;
import showroomz.domain.member.creator.repository.CreatorSettlementAccountHistoryRepository;
import showroomz.domain.member.creator.repository.CreatorWithdrawalRequestRepository;
import showroomz.domain.member.creator.service.CreatorAdminHistoryReader;
import showroomz.domain.member.creator.service.CreatorWithdrawalEligibility;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.creator.type.CreatorPrivacyAccessReason;
import showroomz.domain.member.creator.type.CreatorStatus;
import showroomz.domain.member.creator.type.CreatorSuspensionReason;
import showroomz.domain.member.creator.type.CreatorWithdrawalCondition;
import showroomz.domain.member.creator.type.CreatorWithdrawalRejectReason;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.post.repository.PostNotificationLogRepository;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 인플루언서 상세 조회(53 설계서 3-1 ~ 3-7) — 좌측은 사실 조회, 우측 레일은 판단과 조치의 근거다. 마스킹은 서버가 끝내고(2-2), 본인확인
 * 정보는 <b>이 운영자의 유효한 해제 세션</b>이 있을 때만 실값이다(2-3).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminCreatorQueryService {

    /** 레일 처리 이력 — 상태와 관계없이 최신 3건(1226 AF-37 · 44). */
    private static final int RAIL_HISTORY_SIZE = 3;
    private static final String MEMBER_PARAM = "creatorId";

    private final showroomz.domain.common.AdminDuePolicy duePolicy;
    private final CreatorRepository creators;
    private final showroomz.domain.settlement.repository.SettlementTaxDocumentRepository taxDocuments;
    private final showroomz.domain.settlement.service.WithholdingRateSchedule withholdingRates;
    private final CreatorSanctionRepository sanctions;
    private final CreatorWithdrawalRequestRepository withdrawalRequests;
    private final CreatorPrivacyAccessLogRepository privacyLogs;
    private final CreatorSettlementAccountHistoryRepository accountHistories;
    private final CreatorFollowRepository follows;
    private final CreatorWithdrawalEligibility eligibility;
    private final AdminCreatorQueryRepository queries;
    private final showroomz.domain.contract.service.FixedFeeDueReader fixedFeeDueReader;
    private final showroomz.api.admin.common.AdminLoginDeviceReader loginDevices;
    private final CreatorAdminHistoryReader historyReader;
    private final SettlementPayoutRepository payouts;
    private final SettlementAdjustmentRepository adjustments;
    private final PostNotificationLogRepository postNotificationLogs;
    private final showroomz.api.admin.common.AdminPrivacySessions privacySessions;
    private final ChangeRequestRepository changeRequests;
    private final showroomz.domain.member.common.service.SanctionTermPolicy termPolicy;
    private final AdminCreatorListQueryRepository listQueries;
    private final AdminMemberListPager listPager;
    private final AdminCreatorTodoReader todoReader;
    private final showroomz.api.admin.common.AdminMemberRowReader rowReader;
    private final showroomz.domain.connection.repository.ConnectionRepository connections;
    private final showroomz.domain.member.common.repository.WithdrawnMemberArchiveRepository archiveRepository;

    /** 쇼룸 주소 규칙 — 크리에이터 내 쇼룸 · 홈 화면과 같은 {@code app.base-url + "/@" + 주소}. */
    @Value("${app.base-url:https://showroomz.co.kr}")
    private String showroomBaseUrl;

    // ------------------------------------------------------------------ 목록(ui-admin-16 rev.7 · 55 계획서 M1)

    /**
     * 인플루언서 회원 목록 — 브랜드 목록과 같은 골격(탭 5종 · 겹치지 않는 건수 · 확인할 일 먼저 · 요약은 검색어 범위).
     * 「최장 대기」는 상세 심사 카드와 같은 날짜 차다(D13-7).
     */
    @Transactional(readOnly = true)
    public ListResponse list(showroomz.api.admin.common.AdminMemberListTab tab, String keyword,
                             showroomz.api.admin.common.AdminMemberListSort sort, showroomz.global.dto.PagingRequest paging) {
        var resolvedTab = tab == null ? showroomz.api.admin.common.AdminMemberListTab.ALL : tab;
        var resolvedSort = sort == null ? showroomz.api.admin.common.AdminMemberListSort.TODO_FIRST : sort;
        var page = paging == null ? new showroomz.global.dto.PagingRequest() : paging;
        var pageable = page.toPageable(org.springframework.data.domain.Sort.unsorted());
        var k = showroomz.api.admin.common.AdminMemberListKeyword.of(MemberType.CREATOR, keyword);

        LocalDateTime now = LocalDateTime.now();
        AdminMemberListPager.Slice slice = listPager.slice(Side.CREATOR, k.noMatch() ? List.of() : listQueries.findKeys(resolvedTab, k),
                resolvedSort, pageable, ids -> todoReader.read(ids, now));
        java.util.Map<Long, Long> connected = new java.util.HashMap<>();
        if (!slice.ids().isEmpty()) {
            for (Object[] row : connections.countConnectedPairsByCreatorIn(slice.ids())) {
                connected.put((Long) row[0], ((Number) row[1]).longValue());
            }
        }
        List<ListItem> content = listQueries.findRows(slice.ids()).stream()
                .map(r -> toListItem(r, connected.getOrDefault(r.creator().getId(), 0L), slice))
                .toList();

        java.util.Map<showroomz.api.admin.common.AdminMemberListTab, Long> counts = k.noMatch()
                ? new java.util.EnumMap<>(showroomz.api.admin.common.AdminMemberListTab.class) : listQueries.countByTab(k);
        Long longestPendingDays = null;
        if (resolvedTab == showroomz.api.admin.common.AdminMemberListTab.WITHDRAWAL_PENDING && !k.noMatch()) {
            LocalDateTime oldest = listQueries.oldestPendingRequestedAt(k);
            longestPendingDays = oldest == null ? null
                    : Math.max(0, ChronoUnit.DAYS.between(KstDates.toKstDate(oldest), KstDates.toKstDate(LocalDateTime.now())));
        }
        return new ListResponse(content, new showroomz.global.dto.PaginationInfo(
                new org.springframework.data.domain.PageImpl<>(content, pageable, slice.total())),
                new showroomz.api.admin.common.AdminMemberListSummary(
                        counts.getOrDefault(showroomz.api.admin.common.AdminMemberListTab.ALL, 0L),
                        counts.getOrDefault(showroomz.api.admin.common.AdminMemberListTab.ACTIVE, 0L),
                        counts.getOrDefault(showroomz.api.admin.common.AdminMemberListTab.SUSPENDED, 0L),
                        counts.getOrDefault(showroomz.api.admin.common.AdminMemberListTab.WITHDRAWAL_PENDING, 0L),
                        counts.getOrDefault(showroomz.api.admin.common.AdminMemberListTab.WITHDRAWN, 0L),
                        longestPendingDays));
    }

    private static ListItem toListItem(AdminCreatorListQueryRepository.Row row, long connectedBrands,
                                       AdminMemberListPager.Slice slice) {
        Creator c = row.creator();
        boolean waiting = row.withdrawalRequestedAt() != null;
        AdminMemberTodos todos = c.isWithdrawn() ? AdminMemberTodos.NONE
                : slice.todos().getOrDefault(c.getId(), AdminMemberTodos.NONE);
        var listStatus = showroomz.api.admin.common.AdminMemberListStatus.of(c.isWithdrawn(),
                c.getStatus() == CreatorStatus.SUSPENDED, waiting);
        String businessTypeLabel = c.getBusinessType() == null ? null
                : c.getBusinessType() == CreatorBusinessType.BUSINESS ? "사업자" : "비사업자";
        return new ListItem(c.getId(), MemberNumber.format(MemberType.CREATOR, c.getId()), c.getShowroomName(),
                c.getRealName(), AdminMemberMasker.formatPhone(c.getPhoneNumber()),
                c.isWithdrawn() ? null : c.getInstagramUrl(), c.getBusinessEmail(), c.getBusinessType(), businessTypeLabel,
                c.getCreatedAt(), connectedBrands, c.getStatus(), c.getStatus().getLabel(), listStatus.name(),
                listStatus.getLabel(), listStatus.getTone(), waiting, row.withdrawalRequestedAt(), c.getUser().getLastLoginAt(),
                todos.top(MEMBER_PARAM, c.getId()), todos.otherCount(), slice.ongoing().getOrDefault(c.getId(), 0L),
                slice.unpaid().getOrDefault(c.getId(), 0L));
    }

    // ------------------------------------------------------------------ 3-1 상세

    public Detail detail(Long creatorId, Long operatorId) {
        Creator creator = load(creatorId);
        return assemble(creator, operatorId, LocalDateTime.now());
    }

    public Detail assemble(Creator creator, Long operatorId, LocalDateTime now) {
        Users user = creator.getUser();
        List<CreatorApplication> applications = queries.findApplications(user.getId());
        LocalDateTime approvedAt = applications.stream()
                .filter(a -> a.getStatus() == CreatorApplicationStatus.APPROVED && a.getProcessedAt() != null)
                .map(CreatorApplication::getProcessedAt)
                .max(Comparator.naturalOrder())
                .orElse(null);
        DeviceType device = loginDevices.lastDevice(user.getId());
        CreatorPrivacyAccessLog session = activeSession(creator.getId(), operatorId, now);
        boolean purged = creator.isPrivacyPurged();
        boolean unmasked = session != null && !purged;

        Basic basic = new Basic(creator.getShowroomName(), creator.getProfileImageUrl(), creator.getShowroomAddress(),
                creator.isWithdrawn() || creator.getShowroomAddress() == null ? null : showroomBaseUrl + "/@" + creator.getShowroomAddress(),
                !creator.isWithdrawn(), creator.getInstagramUrl(), creator.getBusinessEmail(), creator.getCreatedAt(),
                approvedAt, user.getLastLoginAt(), device);

        return new Detail(creator.getId(), MemberNumber.format(MemberType.CREATOR, creator.getId()), creator.getStatus(),
                creator.getStatus().getLabel(), creator.getStatus().getTone(),
                new showroomz.api.admin.common.AdminMemberNavigation(creators.findPreviousMemberId(creator.getId()),
                        creators.findNextMemberId(creator.getId())),
                basic,
                identity(creator, user, unmasked, purged, now), unmask(creator, operatorId, session, purged, now),
                business(creator, purged), settlementAccount(creator, purged),
                purged ? showroomz.api.admin.common.AdminMemberRetention.of(archiveRepository
                        .findFirstByMemberTypeAndMemberIdOrderByIdDesc(MemberType.CREATOR, creator.getId()).orElse(null)) : null,
                rail(creator, user, approvedAt, now));
    }

    private Identity identity(Creator creator, Users user, boolean unmasked, boolean purged, LocalDateTime now) {
        if (purged) {
            return new Identity(true, false, null, null, null, null, null, null, null);
        }
        // 이름 · 휴대폰은 가리지 않는다(AF-41) — [마스킹 해제]는 생년월일에만 남는다.
        return new Identity(false, unmasked, creator.getRealName(),
                unmasked ? AdminMemberMasker.formatBirthday(creator.getBirthday())
                        : AdminMemberMasker.maskBirthdayYearOnly(creator.getBirthday()),
                unmasked ? AdminMemberMasker.age(creator.getBirthday(), KstDates.today(now)) : null,
                AdminMemberMasker.formatPhone(creator.getPhoneNumber()), null, user.getIdentityVerifiedAt(), null);
    }

    private Unmask unmask(Creator creator, Long operatorId, CreatorPrivacyAccessLog session, boolean purged,
                          LocalDateTime now) {
        var lastReason = privacyLogs.findFirstByCreatorIdOrderByAccessedAtDescIdDesc(creator.getId())
                .map(CreatorPrivacyAccessLog::getReason)
                .orElse(null);
        var view = privacySessions.view(session, purged, operatorId, now);
        return new Unmask(view.allowed(), view.unmasked(), view.operatorName(), view.unmaskedAt(), view.expiresAt(),
                view.remainingSeconds(), lastReason);
    }

    private Business business(Creator creator, boolean purged) {
        CreatorBusinessType type = creator.getBusinessType();
        WithholdingType withholding = WithholdingType.from(type);
        // 사업자 여부 · 등록번호는 세무 보존(53 설계서 0-10) — 탈퇴 뒤에는 내리지 않는다.
        if (purged) {
            return new Business(true, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
        boolean business = type == CreatorBusinessType.BUSINESS;
        return new Business(false, type, type == null ? null : type.getDescription(),
                business ? creator.getBusinessRegistrationNumber() : null,
                business ? creator.getBusinessLicenseImageUrl() : null,
                type == CreatorBusinessType.INDIVIDUAL ? creator.isResidentNumberRegistered() : null,
                withholding, withholdingRates.typeLabel(withholding),
                business ? creator.getTaxType() : null,
                business && creator.getTaxType() != null ? creator.getTaxType().getDescription() : null,
                business ? creator.getTaxTypeStatus() : null,
                business && creator.getTaxTypeStatus() != null ? creator.getTaxTypeStatus().getLabel() : null,
                business ? creator.getTaxTypeVerifiedAt() : null,
                business ? creator.getTaxTypeEffectiveFrom() : null,
                type == null ? null : showroomz.domain.settlement.type.SettlementEvidenceType.of(type, creator.getTaxType()));
    }

    private SettlementAccount settlementAccount(Creator creator, boolean purged) {
        if (purged) {
            return new SettlementAccount(true, null, null, null, null, null);
        }
        AccountChange change = accountHistories.findFirstByCreatorIdOrderByChangedAtDescIdDesc(creator.getId())
                .filter(h -> h.getPreviousBankName() != null || h.getPreviousLast4() != null)
                .map(h -> new AccountChange(h.getChangedAt(), h.getPreviousBankName(), h.getPreviousLast4()))
                .orElse(null);
        // 53 설계서가 비워 둔 자리 — 열린 사업자 정보 변경 요청(사업자 구분 · 과세유형 · §16-2a · 16 설계서 5-1 · 2026-12-10).
        PendingBusinessTypeChange pending = changeRequests.findOpenProfileRequestForCreator(creator.getId())
                .map(r -> new PendingBusinessTypeChange(r.getId(), r.getRequestCode(), r.getType().name(),
                        r.getRequestedAt()))
                .orElse(null);
        return new SettlementAccount(false, creator.getBankName(), creator.getRealName(),
                AdminMemberMasker.maskAccountNumber(creator.getAccountNumber()), change, pending);
    }

    private Rail rail(Creator creator, Users user, LocalDateTime approvedAt, LocalDateTime now) {
        Suspension suspension = null;
        Withdrawal withdrawal = null;
        if (creator.getStatus() == CreatorStatus.SUSPENDED) {
            suspension = sanctions.findByCreatorIdAndReleasedAtIsNull(creator.getId())
                    .map(s -> suspensionOf(s, termPolicy))
                    .orElse(null);
        }
        if (creator.isWithdrawn()) {
            CreatorWithdrawalRequest approved = withdrawalRequests
                    .findFirstByCreatorIdAndStatusOrderByProcessedAtDesc(creator.getId(), MemberWithdrawalStatus.APPROVED)
                    .orElse(null);
            withdrawal = new Withdrawal(creator.getWithdrawnAt(), approved == null ? null : approved.getRequestedAt(),
                    approved == null ? null : approved.getProcessedByName());
        }
        CurrentStatus current = new CurrentStatus(creator.getStatus(), creator.getStatus().getLabel(),
                creator.getStatus().getTone(), creator.getCreatedAt(), approvedAt, user.getLastLoginAt(), suspension,
                withdrawal);

        WithdrawalReview review = creator.isWithdrawn() ? null : withdrawalRequests
                .findFirstByCreatorIdAndStatusOrderByRequestedAtDesc(creator.getId(), MemberWithdrawalStatus.PENDING)
                .map(r -> review(r, now))
                .orElse(null);
        List<OpenAdjustment> openAdjustments = creator.isWithdrawn() ? List.of()
                : queries.findOpenAdjustments(creator.getId()).stream().map(AdminCreatorQueryService::adjustmentOf).toList();
        List<HistoryItem> histories = histories(creator);
        List<showroomz.api.admin.common.AdminMemberTodo> todos = creator.isWithdrawn() ? List.of()
                : todoReader.read(List.of(creator.getId()), now).getOrDefault(creator.getId(), AdminMemberTodos.NONE)
                .all(MEMBER_PARAM, creator.getId());
        return new Rail(current, queries.findOperatorChannelThreadId(creator.getId()).orElse(null), openAdjustments,
                review, histories.stream().limit(RAIL_HISTORY_SIZE).toList(), histories.size(), todos);
    }

    private WithdrawalReview review(CreatorWithdrawalRequest request, LocalDateTime now) {
        CreatorWithdrawalEligibility.Result result = eligibility.evaluate(request.getCreatorId());
        return new WithdrawalReview(request.getId(), request.getRequestedAt(),
                ChronoUnit.DAYS.between(KstDates.toKstDate(request.getRequestedAt()), KstDates.today(now)),
                KstDates.toKstDate(duePolicy.reviewDueAt(request.getRequestedAt())),
                request.getReasonText(), new Conditions(result.count(CreatorWithdrawalCondition.UNFINISHED_GROUP_BUYS),
                result.count(CreatorWithdrawalCondition.UNFINISHED_CONTRACTS),
                result.count(CreatorWithdrawalCondition.UNSETTLED)),
                duePolicy.reviewDueAt(request.getRequestedAt()),
                showroomz.domain.common.AdminDuePolicy.isOverdue(duePolicy.reviewDueAt(request.getRequestedAt()), now),
                cashReceipts(request.getCreatorId(), now));
    }

    /** AF-58 — 내지 않은 현금영수증 건수 · 가장 이른 기한. */
    private showroomz.api.admin.creator.dto.AdminCreatorDto.CashReceiptPending cashReceipts(Long creatorId, LocalDateTime now) {
        List<Object[]> rows = taxDocuments.findUnsubmittedCashReceipts(creatorId);
        if (rows.isEmpty()) {
            return new showroomz.api.admin.creator.dto.AdminCreatorDto.CashReceiptPending(0, null, false, null);
        }
        LocalDate due = (LocalDate) rows.get(0)[0];
        return new showroomz.api.admin.creator.dto.AdminCreatorDto.CashReceiptPending(rows.size(), due,
                due != null && due.isBefore(KstDates.today(now)), (Long) rows.get(0)[1]);
    }

    static Suspension suspensionOf(CreatorSanction sanction,
                                  showroomz.domain.member.common.service.SanctionTermPolicy termPolicy) {
        return new Suspension(sanction.getId(), sanction.getReason(), sanction.getReason().getLabel(),
                sanction.getReasonDetail(), sanction.getSuspendedAt(), sanction.getSuspendedByName(),
                sanction.isPayoutHeld(),
                sanction.isPayoutHeld() ? "지급 정지 · 정지 해제 다음 영업일 지급" : "유지 · 사유가 정산 정보와 무관",
                showroomz.api.common.account.dto.MemberAccountStatusResponse.Term.of(sanction.getEndsOn(), sanction.getSuspendedAt(),
                        sanction.getAppealDeadlineAt(), termPolicy));
    }

    private static OpenAdjustment adjustmentOf(SettlementAdjustment a) {
        return new OpenAdjustment(a.getId(), a.getSettlementId(), a.getSettlementNumber(), a.getDeadlineAt(), a.getThreadId());
    }

    // ------------------------------------------------------------------ 3-2 개요

    public Overview overview(Long creatorId) {
        Creator creator = load(creatorId);
        Long id = creator.getId();
        Operations operations = new Operations(queries.countConnectedBrands(id), queries.countSellingGroupBuys(id),
                queries.sumRewardInProgress(id), queries.findOpenAdjustments(id).size(), queries.sumPaidReward(id));
        long[] threads = queries.countPairThreads(id);
        long generalSuspensions = postNotificationLogs.countSanctionEventsByCreator(id).suspensionCount();
        Activity activity = new Activity(queries.countGroupBuyPosts(id),
                queries.countGroupBuyEvents(id, GroupBuyEventType.OPEN_REJECTED),
                queries.countGroupBuyEvents(id, GroupBuyEventType.POST_HIDDEN) + generalSuspensions,
                queries.countGeneralPosts(id), follows.countByCreator_Id(id), threads[0], threads[1]);
        return new Overview(operations, activity, rowReader.ongoingGroupBuys(Side.CREATOR, id));
    }

    // ------------------------------------------------------------------ 3-3 최근 정산

    public SettlementList settlements(Long creatorId, int size) {
        Creator creator = load(creatorId);
        int limit = Math.min(Math.max(size, 1), 50);
        // 아직 지급하지 않은 것 먼저(지급 예정일 순) · 그 아래 최근 지급한 것(1226 AF-44). size 는 지급한 것의 수다.
        List<Settlement> rows = new java.util.ArrayList<>(queries.findUnpaidSettlements(creator.getId()));
        rows.addAll(queries.findRecentPaidSettlements(creator.getId(), limit));
        List<Long> ids = rows.stream().map(Settlement::getId).toList();
        Map<Long, SettlementPayout> creatorPayouts = ids.isEmpty() ? Map.of() : payouts.findBySettlementIdIn(ids).stream()
                .filter(p -> p.getPayee() == SettlementPayee.CREATOR)
                .collect(Collectors.toMap(SettlementPayout::getSettlementId, Function.identity(), (a, b) -> a));
        Map<Long, SettlementAdjustment> openAdjustments = ids.isEmpty() ? Map.of() : adjustments.findBySettlementIdIn(ids)
                .stream()
                .filter(a -> !a.getStatus().isClosed())
                .collect(Collectors.toMap(SettlementAdjustment::getSettlementId, Function.identity(), (a, b) -> a));
        List<SettlementRow> content = rows.stream().map(s -> {
            SettlementPayout payout = creatorPayouts.get(s.getId());
            SettlementAdjustment adjustment = openAdjustments.get(s.getId());
            return new SettlementRow(s.getId(), s.getSettlementNumber(), groupBuyIdOf(s),
                    s.getContract() == null ? null : s.getContract().getTitle(), s.getMarket().getMarketName(), s.getStatus(),
                    s.getStatus().getLabel(), s.getStatus().getTone().name(), s.getRewardAmount(),
                    payout == null ? null : payout.getStatus(), payout == null ? null : payout.getStatus().getLabel(),
                    s.getPayoutDueDate(), s.getPaidAt(), adjustment == null ? null : adjustmentOf(adjustment));
        }).toList();
        return new SettlementList(queries.countSettlements(creator.getId()), content);
    }

    private static Long groupBuyIdOf(Settlement settlement) {
        return settlement.getGroupBuy() == null ? null : settlement.getGroupBuy().getId();
    }

    // ------------------------------------------------------------------ 3-4 계약

    public showroomz.global.dto.PageResponse<ContractRow> contracts(Long creatorId, boolean unfinishedOnly, int page, int size) {
        Creator creator = load(creatorId);
        int safeSize = Math.min(Math.max(size, 1), 50);
        int safePage = Math.max(page, 1);
        List<Contract> rows = queries.findReceivedContracts(creator.getId(), unfinishedOnly, (safePage - 1) * safeSize, safeSize);
        Map<Long, LocalDateTime> reachedAt = fixedFeeDueReader.reachedAt(rows);
        List<ContractRow> content = rows.stream().map(c -> {
            boolean hasFee = c.hasFixedFee();
            return new ContractRow(c.getId(), c.getContractNumber(), c.getMarket().getMarketName(), c.getTitle(), c.getStatus(),
                    c.getStatus().getLabel(), c.getStatus().getTone().name(), hasFee ? c.getFixedFeeAmount() : null,
                    hasFee ? c.getFixedFeeTrigger() : null,
                    hasFee && c.getFixedFeeTrigger() != null ? c.getFixedFeeTrigger().getLabel() : null,
                    reachedAt.get(c.getId()));
        }).toList();
        org.springframework.data.domain.Page<ContractRow> pageResult = new org.springframework.data.domain.PageImpl<>(
                content, org.springframework.data.domain.PageRequest.of(safePage - 1, safeSize),
                queries.countReceivedContracts(creator.getId(), unfinishedOnly));
        return showroomz.global.dto.PageResponse.of(pageResult);
    }

    // ------------------------------------------------------------------ 3-5 연결 브랜드

    public ConnectionList connections(Long creatorId) {
        Creator creator = load(creatorId);
        Map<Long, Long> selling = queries.countSellingGroupBuysByMarket(creator.getId());
        List<ConnectionRow> content = queries.findListedConnections(creator.getId()).stream()
                .sorted(Comparator.comparing((Connection c) -> c.getStatus() == ConnectionStatus.CONNECTED ? 0 : 1)
                        .thenComparing(c -> c.getRespondedAt() == null ? c.getRequestedAt() : c.getRespondedAt(),
                                Comparator.reverseOrder()))
                .map(c -> new ConnectionRow(c.getId(), c.getMarket().getId(), c.getMarket().getMarketName(),
                        c.getRespondedAt(), selling.getOrDefault(c.getMarket().getId(), 0L), c.getStatus(),
                        c.getDisconnectedAt()))
                .toList();
        return new ConnectionList(content.size(), content);
    }

    // ------------------------------------------------------------------ 모달 사유 목록

    /** 정지 · 해제 · 탈퇴 반려 · 마스킹 해제 사유의 코드와 라벨 — 단일 소스(브랜드 상세와 같은 조립식). */
    public ReasonOptions reasonOptions() {
        return new ReasonOptions(
                AdminReasonOption.suspension(CreatorSuspensionReason.values()),
                AdminReasonOption.memberRelease(),
                AdminReasonOption.of(CreatorWithdrawalRejectReason.values()),
                Arrays.stream(CreatorPrivacyAccessReason.values())
                        .map(r -> AdminReasonOption.label(r.name(), r.getLabel()))
                        .toList(),
                AdminSuspensionTermPreview.of(termPolicy, LocalDateTime.now()));
    }

    // ------------------------------------------------------------------ 3-6 처리 이력

    public HistoryPage histories(Long creatorId, int page, int size) {
        Creator creator = load(creatorId);
        List<HistoryItem> all = histories(creator);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 1);
        int from = Math.min((safePage - 1) * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        return new HistoryPage(all.size(), safePage, safeSize, all.subList(from, to));
    }

    private List<HistoryItem> histories(Creator creator) {
        return historyReader.read(creator).stream()
                .map(item -> new HistoryItem(item.historyId(), item.type(), item.type().getLabel(), item.type().getTone(),
                        item.detail(), item.actorType(), item.actorName(), item.refType(), item.refId(), item.occurredAt()))
                .toList();
    }

    // ------------------------------------------------------------------ 공통

    public Creator load(Long creatorId) {
        return creators.findWithUserById(creatorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }

    private CreatorPrivacyAccessLog activeSession(Long creatorId, Long operatorId, LocalDateTime now) {
        if (operatorId == null) {
            return null;
        }
        return privacyLogs.findFirstByCreatorIdAndOperatorIdOrderByAccessedAtDescIdDesc(creatorId, operatorId)
                .filter(log -> log.isActive(now))
                .orElse(null);
    }
}
