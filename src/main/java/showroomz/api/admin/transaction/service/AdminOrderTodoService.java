package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.api.admin.recordmemo.service.AdminRecordMemoService;
import showroomz.api.admin.transaction.dto.AdminOrderDto;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.type.StallChoice;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 주문 관리 「처리할 일」 목록(68 계획 · AH-18 ②) — 집합과 순서는 {@link AdminOrderTodoReader}, 여기서는 조건 · 페이지 · 표시 값만. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderTodoService {

    private final AdminOrderTodoReader reader;
    private final GroupBuyRepository groupBuyRepository;
    private final OrderProductRepository orderProductRepository;
    private final AdminRecordMemoService memoService;
    private final BusinessCalendar businessCalendar;
    private final OrderProperties orderProperties;

    public PageResponse<AdminOrderDto.Todo> getTodos(AdminOrderTodoReader.Kind kind, Long marketId, Long groupBuyId,
                                                     Long creatorId, Long operatorId, PagingRequest paging) {
        int size = paging.getSize();
        if (size < 1 || size > orderProperties.getListPageSizeMax()) {
            throw new BusinessException(ErrorCode.ORDER_PAGE_SIZE_INVALID);
        }
        LocalDateTime now = LocalDateTime.now();
        List<AdminOrderTodoReader.Row> all = reader.read(now);
        Map<Long, GroupBuy> groupBuys = groupBuys(all.stream().map(AdminOrderTodoReader.Row::group).toList());
        List<AdminOrderTodoReader.Row> rows = all.stream()
                .filter(row -> kind == null || row.kind() == kind)
                .filter(row -> marketId == null || marketId.equals(row.group().getMarketId()))
                .filter(row -> groupBuyId == null || groupBuyId.equals(row.group().getGroupBuyId()))
                .filter(row -> creatorId == null || creatorId.equals(creatorOf(groupBuys, row.group())))
                .toList();
        Pageable pageable = PageRequest.of(Math.max(paging.getPage() - 1, 0), size);
        int from = (int) Math.min(pageable.getOffset(), rows.size());
        List<AdminOrderTodoReader.Row> page = rows.subList(from, Math.min(from + size, rows.size()));
        Set<Long> ids = page.stream().map(row -> row.group().getId()).collect(Collectors.toSet());
        Map<Long, List<OrderProduct>> items = ids.isEmpty() ? Map.of()
                : orderProductRepository.findByDeliveryGroupIds(ids).stream()
                .collect(Collectors.groupingBy(item -> item.getDeliveryGroup().getId()));
        Map<Long, AdminRecordMemoDto.Memo> memos = memoService.latest(RecordMemoTarget.ORDER, ids, operatorId);
        return PageResponse.of(new PageImpl<>(page.stream().map(row -> toDto(row,
                groupBuyOf(groupBuys, row.group()), items.getOrDefault(row.group().getId(), List.of()),
                memos.get(row.group().getId()), now)).toList(), pageable, rows.size()));
    }

    private AdminOrderDto.Todo toDto(AdminOrderTodoReader.Row row, GroupBuy groupBuy, List<OrderProduct> items,
                                     AdminRecordMemoDto.Memo memo, LocalDateTime now) {
        OrderDeliveryGroup group = row.group();
        StallChoice choice = row.kind() != AdminOrderTodoReader.Kind.STALL_CHOICE_OVERDUE ? null
                : row.shipment() != null ? row.shipment().getStallChoice() : group.getStallChoice();
        return new AdminOrderDto.Todo(row.kind().name(), row.kind().getLabel(), group.getOrder().getId(),
                group.getOrder().getOrderNumber(), group.getId(), group.getSubOrderNumber(), group.getOrder().getPaidAt(),
                group.getOrder().getRecipientName(), group.getMarketId(), group.getMarketName(), group.getGroupBuyId(),
                groupBuy == null ? null : groupBuy.getContract().getTitle(), AdminOrderQueryService.itemSummary(items),
                group.getProductTotal() + group.getDeliveryFee(), row.dueAt(),
                businessCalendar.businessDaysBetween(KstDates.toKstDate(row.dueAt()), KstDates.today(now)),
                row.cancelRequestId(), row.shipment() == null ? null : row.shipment().getId(),
                choice == null ? null : choice.getLabel(), memo);
    }

    private Map<Long, GroupBuy> groupBuys(Collection<OrderDeliveryGroup> groups) {
        Set<Long> ids = groups.stream().map(OrderDeliveryGroup::getGroupBuyId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : groupBuyRepository.findAllWithContractAndCreator(ids).stream()
                .collect(Collectors.toMap(GroupBuy::getId, Function.identity()));
    }

    private static GroupBuy groupBuyOf(Map<Long, GroupBuy> groupBuys, OrderDeliveryGroup group) {
        return group.getGroupBuyId() == null ? null : groupBuys.get(group.getGroupBuyId());
    }

    private static Long creatorOf(Map<Long, GroupBuy> groupBuys, OrderDeliveryGroup group) {
        GroupBuy groupBuy = groupBuyOf(groupBuys, group);
        return groupBuy == null ? null : groupBuy.getCreator().getId();
    }
}
