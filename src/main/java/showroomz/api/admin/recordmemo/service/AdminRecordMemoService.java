package showroomz.api.admin.recordmemo.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.domain.member.common.service.AdminMemoPolicy;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.recordmemo.entity.AdminRecordMemo;
import showroomz.domain.recordmemo.repository.AdminRecordMemoRepository;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.global.dto.PagingRequest;
import showroomz.global.dto.PaginationInfo;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 거래 기록 운영자 메모(68 계획 3-10) — 주문 · 반품·교환 · 환불 · 정산 공용. 쌓이기만 하고 고치거나 지울 수 없다(AF-59 · 결정 7-33).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminRecordMemoService {

    private final AdminRecordMemoRepository memoRepository;
    private final AdminOperatorResolver operatorResolver;
    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderClaimRepository claimRepository;
    private final OrderRefundTaskRepository refundTaskRepository;
    private final SettlementRepository settlementRepository;

    public AdminRecordMemoDto.CreateResponse create(RecordMemoTarget type, AdminRecordMemoDto.CreateRequest request,
                                                    Long operatorId) {
        String operatorName = operatorResolver.operatorName(operatorId);
        String content = AdminMemoPolicy.normalize(request.content());
        List<Long> ids = List.copyOf(new LinkedHashSet<>(request.targetIds()));
        requireExists(type, ids);
        LocalDateTime now = LocalDateTime.now();
        List<AdminRecordMemo> saved = memoRepository.saveAll(ids.stream()
                .map(id -> AdminRecordMemo.write(type, id, operatorId, operatorName, content, now)).toList());
        return new AdminRecordMemoDto.CreateResponse(saved.stream().map(m -> toDto(m, operatorId)).toList());
    }

    @Transactional(readOnly = true)
    public AdminRecordMemoDto.MemoPage page(RecordMemoTarget type, Long targetId, PagingRequest paging, Long operatorId) {
        requireExists(type, List.of(targetId));
        PagingRequest page = paging == null ? new PagingRequest() : paging;
        Page<AdminRecordMemo> memos = memoRepository.findByTargetTypeAndTargetIdOrderByIdDesc(type, targetId,
                page.toPageable(org.springframework.data.domain.Sort.unsorted()));
        return new AdminRecordMemoDto.MemoPage(memos.getContent().stream().map(m -> toDto(m, operatorId)).toList(),
                new PaginationInfo(memos));
    }

    /** 목록의 「마지막 메모」 — 대상 id → 가장 최근 메모(없으면 키 없음). 화면마다 같은 조회를 쓴다(3-10). */
    @Transactional(readOnly = true)
    public Map<Long, AdminRecordMemoDto.Memo> latest(RecordMemoTarget type, Collection<Long> targetIds, Long operatorId) {
        if (targetIds == null || targetIds.isEmpty()) {
            return Map.of();
        }
        return memoRepository.findLatest(type, targetIds).stream()
                .collect(Collectors.toMap(AdminRecordMemo::getTargetId, m -> toDto(m, operatorId), (a, b) -> a));
    }

    private void requireExists(RecordMemoTarget type, List<Long> ids) {
        Function<Long, Boolean> exists = switch (type) {
            case ORDER -> deliveryGroupRepository::existsById;
            case CLAIM -> claimRepository::existsById;
            case REFUND -> refundTaskRepository::existsById;
            case SETTLEMENT -> settlementRepository::existsById;
        };
        for (Long id : ids) {
            if (id == null || !exists.apply(id)) {
                throw new BusinessException(ErrorCode.ADMIN_RECORD_MEMO_TARGET_NOT_FOUND);
            }
        }
    }

    private static AdminRecordMemoDto.Memo toDto(AdminRecordMemo memo, Long operatorId) {
        return new AdminRecordMemoDto.Memo(memo.getId(), memo.getTargetType(), memo.getTargetId(), memo.getAuthorName(),
                memo.getContent(), memo.getCreatedAt(), memo.isAuthor(operatorId));
    }
}
