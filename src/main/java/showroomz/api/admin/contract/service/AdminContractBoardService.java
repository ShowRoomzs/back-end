package showroomz.api.admin.contract.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.contract.dto.AdminContractBoardDto.Board;
import showroomz.api.admin.contract.dto.AdminContractBoardDto.Counts;
import showroomz.api.admin.contract.dto.AdminContractBoardDto.Row;
import showroomz.api.common.product.service.ProductNoticeViews;
import showroomz.api.common.sanction.SanctionHoldView;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.entity.ContractTerminationRequest;
import showroomz.domain.contract.repository.AdminContractRepository;
import showroomz.domain.contract.repository.ContractDocumentRepository;
import showroomz.domain.contract.repository.ContractItemRepository;
import showroomz.domain.contract.repository.ContractTerminationRequestRepository;
import showroomz.domain.contract.type.AdminContractBoardGroup;
import showroomz.domain.contract.type.AdminContractQueue;
import showroomz.domain.contract.type.AdminContractSort;
import showroomz.domain.contract.type.ContractDocumentType;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.product.entity.Product;
import showroomz.global.dto.PageResponse;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 어드민 계약 첫 화면(68 계획 3-13 · AG-23). 진행 중 계약을 한 번에 읽어 「처리할 일」과 「기다리는 중」으로 가르고, 쌓이기만 하는 「계약 성립」 ·
 * 「종료」는 페이지로 읽는다.
 *
 * <p>처리할 일의 정의는 조치 큐({@link AdminContractRepository})와 같다 — 왼쪽 메뉴 숫자 · 홈 할 일과 어긋나지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminContractBoardService {

    private static final String DETAIL_REFERENCE = "상품상세참조";
    private static final List<ContractDocumentType> UPLOADED =
            List.of(ContractDocumentType.SIGNED_PDF, ContractDocumentType.AUDIT_TRAIL);

    private final AdminContractRepository contracts;
    private final ContractTerminationRequestRepository terminationRequests;
    private final ContractDocumentRepository documents;
    private final ContractItemRepository items;
    private final GroupBuyRepository groupBuys;
    private final ProductNoticeViews noticeViews;
    private final AdminDuePolicy duePolicy;

    /** 한 줄의 자리 — 화면 표시 값은 페이지에 든 줄만 읽는다. */
    private record Placed(Contract contract, AdminContractBoardGroup group, String kind, String kindLabel, String waitingFor,
                          LocalDateTime dueAt) {
    }

    /** @param group null 이면 처리할 일 — 검색했는데 거기 없으면 결과가 있는 첫 묶음 */
    public Board board(AdminContractBoardGroup group, String keyword, AdminContractSort sort, Pageable page) {
        LocalDateTime now = LocalDateTime.now();
        String term = keyword == null || keyword.isBlank() ? null : keyword.trim();
        List<Contract> open = contracts.findBoardOpen(term);
        Map<Long, ContractTerminationRequest> terminations =
                terminationRequests.findPendingByContractIds(open.stream().map(Contract::getId).toList());
        List<Placed> placed = open.stream()
                .map(c -> place(c, terminations.get(c.getId()), term != null, now))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Placed::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(p -> p.contract().getId()))
                .toList();
        Counts counts = new Counts(count(placed, AdminContractBoardGroup.TODO), count(placed, AdminContractBoardGroup.WAITING),
                contracts.countBoardDone(AdminContractBoardGroup.CONCLUDED, term),
                contracts.countBoardDone(AdminContractBoardGroup.CLOSED, term));
        AdminContractBoardGroup selected = group != null ? group : term == null ? AdminContractBoardGroup.TODO : firstFound(counts);
        long overdue = placed.stream().filter(p -> p.group() == AdminContractBoardGroup.TODO)
                .filter(p -> AdminDuePolicy.isOverdue(p.dueAt(), now)).count();
        return new Board(selected, counts, overdue, PageResponse.of(rows(selected, placed, term, sort, page, counts, now)));
    }

    private Page<Row> rows(AdminContractBoardGroup group, List<Placed> placed, String term, AdminContractSort sort, Pageable page,
                           Counts counts, LocalDateTime now) {
        boolean open = group == AdminContractBoardGroup.TODO || group == AdminContractBoardGroup.WAITING;
        List<Placed> shown = open
                ? placed.stream().filter(p -> p.group() == group).skip(page.getOffset()).limit(page.getPageSize()).toList()
                : contracts.findBoardDone(group, term, sort, page).stream()
                        .map(c -> new Placed(c, group, null, null, null, null)).toList();
        long total = switch (group) {
            case TODO -> counts.todo();
            case WAITING -> counts.waiting();
            case CONCLUDED -> counts.concluded();
            case CLOSED -> counts.closed();
        };
        List<Long> ids = shown.stream().map(p -> p.contract().getId()).toList();
        Map<Long, Integer> documentCounts = documentCounts(ids);
        Map<Long, Integer> noticeChecks = open ? noticeChecks(ids) : Map.of();
        Map<Long, GroupBuyStatus> statuses = group == AdminContractBoardGroup.CONCLUDED ? groupBuyStatuses(shown) : Map.of();
        return new PageImpl<>(shown.stream().map(p -> {
            Contract c = p.contract();
            GroupBuyStatus groupBuy = c.getGroupBuyId() == null ? null : statuses.get(c.getGroupBuyId());
            boolean closed = group == AdminContractBoardGroup.CLOSED;
            SanctionHoldView hold = SanctionHoldView.forAdmin(c);
            return new Row(c.getId(), c.getContractNumber(), c.getTitle(), c.getMarket().getId(), c.getMarket().getMarketName(),
                    c.getCreator() == null ? null : c.getCreator().getId(),
                    c.getCreator() == null ? null : c.getCreator().getShowroomName(), c.getStatus(), p.kind(), p.kindLabel(),
                    p.waitingFor(), p.dueAt(), AdminDuePolicy.isOverdue(p.dueAt(), now), signedCount(c),
                    documentCounts.getOrDefault(c.getId(), 0),
                    open ? AdminContractQueryService.warnings(c.getWarningFlags()).size() + noticeChecks.getOrDefault(c.getId(), 0) : 0,
                    hold == null ? null : hold.party(), c.getGroupBuyStartAt(), c.getGroupBuyEndAt(),
                    groupBuy == null ? null : groupBuy.name(), groupBuy == null ? null : groupBuy.getLabel(), c.getEstablishedAt(),
                    closed ? c.getStatus() : null, closed ? c.getStatus().getLabel() : null, closed ? c.getClosedAt() : null);
        }).toList(), page, total);
    }

    /** 채널 정보의 「진행 중」 계약 한 줄 — kind · 기한은 계약 관리와 같다. @param suspendedParty 멈춘 계약만 BRAND · CREATOR · BOTH */
    public record Open(Contract contract, String kind, LocalDateTime dueAt, String suspendedParty) {
    }

    /** 회원 하나의 진행 중 계약 — 기한이 이른 순(68 계획 AJ-55). 둘 중 하나는 null 이다. */
    public List<Open> openOf(Long marketId, Long creatorId, LocalDateTime now) {
        List<Contract> open = contracts.findBoardOpenOf(marketId, creatorId);
        Map<Long, ContractTerminationRequest> terminations =
                terminationRequests.findPendingByContractIds(open.stream().map(Contract::getId).toList());
        return open.stream().map(c -> place(c, terminations.get(c.getId()), false, now)).filter(Objects::nonNull)
                .sorted(Comparator.comparing(Placed::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(p -> p.contract().getId()))
                .map(p -> {
                    SanctionHoldView hold = SanctionHoldView.forAdmin(p.contract());
                    return new Open(p.contract(), p.kind(), p.dueAt(), hold == null ? null : hold.party());
                }).toList();
    }

    /** 진행 중 계약 하나의 자리 — 해지 요청이 먼저다(정지돼도 처리할 수 있다). 목록에서 뺄 계약은 null. */
    private Placed place(Contract c, ContractTerminationRequest termination, boolean searching, LocalDateTime now) {
        if (termination != null) {
            return todo(c, AdminContractQueue.TERMINATION, "해지 요청",
                    duePolicy.terminationDueAt(termination.getRequestedAt(), c.getGroupBuyStartAt()));
        }
        if (c.getStatus() == ContractStatus.REVIEW_REJECTED) {
            boolean startPassed = c.getGroupBuyStartAt() != null && c.getGroupBuyStartAt().isBefore(now);
            // 다시 요청하지 않은 채 공구 시작이 지났다 — 상태는 그대로 두고 검색할 때만 보인다(12.26 결정).
            return startPassed && !searching ? null
                    : waiting(c, "REVIEW_REJECTED", "검토 반려", startPassed ? "공구 시작일 지남" : "브랜드가 고치는 중", null);
        }
        SanctionHoldView hold = SanctionHoldView.forAdmin(c);
        if (hold != null || c.isHeldBySanction()) {
            return waiting(c, "PAUSED", "멈춤", suspendedNames(c, hold) + "이용 정지 해제", null);
        }
        return switch (c.getStatus()) {
            case REVIEW_PENDING -> todo(c, AdminContractQueue.REVIEW, "검토", duePolicy.reviewDueAt(c.getReviewRequestedAt()));
            case CONCLUSION_PENDING -> todo(c, AdminContractQueue.CONCLUSION, "공구 생성", c.getGroupBuyStartAt());
            case SIGNING -> c.getSignatureDeadlineAt() != null
                    && !c.getSignatureDeadlineAt().isAfter(now.plusHours(AdminContractRepository.SIGNATURE_CHECK_HOURS))
                    ? todo(c, AdminContractQueue.SIGNATURE, "서명 확인", c.getSignatureDeadlineAt())
                    : waiting(c, "SIGNING", "서명 중", "서명 " + signedCount(c) + " / 2", c.getSignatureDeadlineAt());
            default -> null;
        };
    }

    private static Placed todo(Contract c, AdminContractQueue queue, String label, LocalDateTime dueAt) {
        return new Placed(c, AdminContractBoardGroup.TODO, queue.name(), label, null, dueAt);
    }

    private static Placed waiting(Contract c, String kind, String label, String waitingFor, LocalDateTime dueAt) {
        return new Placed(c, AdminContractBoardGroup.WAITING, kind, label, waitingFor, dueAt);
    }

    private static String suspendedNames(Contract c, SanctionHoldView hold) {
        String party = hold == null ? null : hold.party();
        if (party == null) {
            return "";
        }
        String brand = c.getMarket().getMarketName();
        String creator = c.getCreator() == null ? "" : c.getCreator().getShowroomName();
        return ("BOTH".equals(party) ? brand + " · " + creator : "BRAND".equals(party) ? brand : creator) + " ";
    }

    private static AdminContractBoardGroup firstFound(Counts counts) {
        return counts.todo() > 0 ? AdminContractBoardGroup.TODO
                : counts.waiting() > 0 ? AdminContractBoardGroup.WAITING
                : counts.concluded() > 0 ? AdminContractBoardGroup.CONCLUDED
                : counts.closed() > 0 ? AdminContractBoardGroup.CLOSED : AdminContractBoardGroup.TODO;
    }

    private static long count(List<Placed> placed, AdminContractBoardGroup group) {
        return placed.stream().filter(p -> p.group() == group).count();
    }

    private static int signedCount(Contract c) {
        return (c.getBrandSignedAt() == null ? 0 : 1) + (c.getCreatorSignedAt() == null ? 0 : 1);
    }

    private Map<Long, Integer> documentCounts(List<Long> contractIds) {
        Map<Long, Integer> counts = new HashMap<>();
        if (!contractIds.isEmpty()) {
            documents.countByContractIds(contractIds, UPLOADED)
                    .forEach(row -> counts.put((Long) row[0], ((Long) row[1]).intValue()));
        }
        return counts;
    }

    /** 고시에서 볼 것 — 브랜드가 직접 고른 양식 하나, 「상품상세 참조」로 적은 칸 하나마다 1. */
    private Map<Long, Integer> noticeChecks(List<Long> contractIds) {
        Map<Long, Integer> checks = new HashMap<>();
        if (!contractIds.isEmpty()) {
            for (ContractItem item : items.findWithProductByContractIds(contractIds)) {
                if (item.getProduct() != null) {
                    checks.merge(item.getContract().getId(), noticeChecks(item.getProduct()), Integer::sum);
                }
            }
        }
        return checks;
    }

    private int noticeChecks(Product product) {
        long references = noticeViews.items(product).stream()
                .filter(item -> item.value().replaceAll("\\s", "").contains(DETAIL_REFERENCE)).count();
        return (product.isNoticeTypeOverridden() ? 1 : 0) + (int) references;
    }

    private Map<Long, GroupBuyStatus> groupBuyStatuses(List<Placed> placed) {
        List<Long> ids = placed.stream().map(p -> p.contract().getGroupBuyId()).filter(Objects::nonNull).toList();
        Map<Long, GroupBuyStatus> statuses = new HashMap<>();
        if (!ids.isEmpty()) {
            groupBuys.findAllById(ids).forEach(g -> statuses.put(g.getId(), g.getStatus()));
        }
        return statuses;
    }
}
