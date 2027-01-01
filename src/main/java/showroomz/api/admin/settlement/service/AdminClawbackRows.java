package showroomz.api.admin.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.settlement.dto.AdminSettlementDto;
import showroomz.api.common.settlement.service.SettlementClawbackViews;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementClawback;
import showroomz.domain.settlement.repository.SettlementClawbackRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.type.ClawbackSide;
import showroomz.domain.settlement.type.ClawbackStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 07a 차감 탭(44 어드민 설계서 7-2 · L6) — 행 = 차감 번호 1건. 측별 행(이월 seq 포함)을 한 줄로 합치고 측별 상태는 마지막 seq 의
 * 상태다(이월 중이면 PENDING). 검색은 {@code CLW-} · 원 정산번호 · 주문번호 · 브랜드명 · 쇼룸명.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminClawbackRows {

    private final SettlementClawbackRepository clawbackRepository;
    private final SettlementRepository settlementRepository;
    private final SettlementClawbackViews clawbackViews;
    private final showroomz.domain.settlement.repository.SettlementHistoryRepository historyRepository;

    /** @param unrecoverableNumbers 미회수가 있는 차감 번호 — 어드민 홈 「차감 미회수」 행이 1건이면 번호를 보인다(55 계획서 A3). */
    public record Rows(List<AdminSettlementDto.ClawbackItem> items, long unrecoverableCount, long unrecoverableAmount,
                       List<String> unrecoverableNumbers) {
    }

    /** @param marketId 브랜드로 좁힌다(68 계획 · AI-24) — null 이면 전체 */
    public Rows build(String keyword, Long marketId) {
        List<SettlementClawbackViews.Row> rows = clawbackViews.rows(clawbackRepository.findAllLatestFirst().stream()
                .filter(row -> marketId == null || marketId.equals(row.getMarketId())).toList());
        Map<String, List<SettlementClawbackViews.Row>> byNumber = new LinkedHashMap<>();
        rows.forEach(row -> byNumber.computeIfAbsent(row.clawback().getClawbackNumber(), k -> new ArrayList<>()).add(row));
        Map<Long, Settlement> applied = settlementRepository.findAllById(rows.stream()
                        .map(row -> row.clawback().getAppliedSettlementId()).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Settlement::getId, Function.identity()));

        List<AdminSettlementDto.ClawbackItem> items = new ArrayList<>();
        long unrecoverableCount = 0;
        long unrecoverableAmount = 0;
        List<String> unrecoverableNumbers = new ArrayList<>();
        for (Map.Entry<String, List<SettlementClawbackViews.Row>> entry : byNumber.entrySet()) {
            List<SettlementClawbackViews.Row> group = entry.getValue();
            SettlementClawbackViews.Row head = group.stream()
                    .min(Comparator.comparing(row -> row.clawback().getId())).orElseThrow();
            SettlementClawback brand = latest(group, ClawbackSide.BRAND);
            SettlementClawback creator = latest(group, ClawbackSide.CREATOR);
            // 할 일 = 브랜드 측 「청구 전」 + 「입금 대기」 14일 지남(68 계획 · AI-5 · AI-27 ②). 인플루언서에게는 청구하지 않는다.
            java.time.LocalDate recheckBefore = showroomz.global.utils.KstDates.today().minusDays(AdminSettlementTodoReader.RECHECK_DAYS);
            long unrecoverable = group.stream().map(SettlementClawbackViews.Row::clawback)
                    .filter(c -> c.getSide() == ClawbackSide.BRAND && (c.getStatus() == ClawbackStatus.UNRECOVERABLE
                            || (c.getStatus() == ClawbackStatus.CLAIMED && c.getClaimedOn() != null
                            && c.getClaimedOn().isBefore(recheckBefore))))
                    .mapToLong(SettlementClawback::getAmount).sum();
            if (unrecoverable > 0) {
                unrecoverableCount++;
                unrecoverableAmount += unrecoverable;
                unrecoverableNumbers.add(entry.getKey());
            }
            SettlementClawback lastApplied = group.stream().map(SettlementClawbackViews.Row::clawback)
                    .filter(c -> c.getAppliedSettlementId() != null)
                    .max(Comparator.comparing(SettlementClawback::getId)).orElse(null);
            String unrecoverableReason = group.stream().map(SettlementClawbackViews.Row::clawback)
                    .filter(c -> c.getUnrecoverableReason() != null)
                    .map(c -> c.getUnrecoverableReason().getLabel()).findFirst().orElse(null);
            Settlement origin = head.origin();
            items.add(new AdminSettlementDto.ClawbackItem(entry.getKey(),
                    head.clawback().getOriginSettlementId(), origin == null ? null : origin.getSettlementNumber(),
                    head.orderNumber(), head.productName(), origin == null ? null : origin.getMarket().getMarketName(),
                    origin == null ? null : origin.getCreator().getShowroomName(), head.reasonLabel(),
                    head.clawback().getRefundAmount(), sum(group, ClawbackSide.BRAND), sum(group, ClawbackSide.CREATOR),
                    brand == null ? null : brand.getStatus().name(), brand == null ? null : brand.getStatus().getLabel(),
                    creator == null ? null : creator.getStatus().name(),
                    creator == null ? null : creator.getStatus().getLabel(),
                    lastApplied == null || applied.get(lastApplied.getAppliedSettlementId()) == null ? null
                            : applied.get(lastApplied.getAppliedSettlementId()).getSettlementNumber(),
                    unrecoverableReason, head.clawback().getCreatedAt(),
                    brand == null ? null : brand.getClaimedOn(), brand == null ? null : brand.getClaimMethod(),
                    brand == null || brand.getStatus() != ClawbackStatus.CLAIMED || brand.getClaimedOn() == null ? null
                            : brand.getClaimedOn().plusDays(AdminSettlementTodoReader.RECHECK_DAYS + 1L)));
        }
        List<AdminSettlementDto.ClawbackItem> recalculated = recalculatedRows(marketId);
        if (!recalculated.isEmpty()) {
            items.addAll(recalculated);
            items.sort(Comparator.comparing(AdminSettlementDto.ClawbackItem::createdAt,
                    Comparator.nullsLast(Comparator.reverseOrder())));
        }
        String pattern = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
        if (pattern != null) {
            items = items.stream().filter(item -> matches(item, pattern)).toList();
        }
        return new Rows(items, unrecoverableCount, unrecoverableAmount, unrecoverableNumbers);
    }

    /**
     * 재계산 가상 행(1021 설계서 6-3 · 07a L6) — 확인 기간 중 환불은 차감이 아니라 재계산이지만 시안은 같은 탭에 보인다. 저장 테이블 없이 정산
     * 이력 {@code RECALCULATED}를 행으로 만든다 — 차감번호 「—」 · 상태 「재계산 · 확인 기간 재시작」 · 사유 = 이력 문장(환불 번호 · 금액 변동).
     */
    private List<AdminSettlementDto.ClawbackItem> recalculatedRows(Long marketId) {
        List<showroomz.domain.settlement.entity.SettlementHistory> histories = historyRepository
                .findByEventTypeOrderByOccurredAtDescIdDesc(showroomz.domain.settlement.type.SettlementEventType.RECALCULATED);
        if (histories.isEmpty()) {
            return List.of();
        }
        Map<Long, Settlement> settlements = settlementRepository.findAllById(histories.stream()
                        .map(showroomz.domain.settlement.entity.SettlementHistory::getSettlementId).distinct().toList())
                .stream().collect(Collectors.toMap(Settlement::getId, Function.identity()));
        String label = showroomz.domain.settlement.type.SettlementEventType.RECALCULATED.getLabel();
        List<AdminSettlementDto.ClawbackItem> rows = new ArrayList<>();
        for (showroomz.domain.settlement.entity.SettlementHistory h : histories) {
            Settlement s = settlements.get(h.getSettlementId());
            if (marketId != null && (s == null || !marketId.equals(s.getMarketId()))) {
                continue;
            }
            rows.add(new AdminSettlementDto.ClawbackItem("—", h.getSettlementId(),
                    s == null ? null : s.getSettlementNumber(), null, null,
                    s == null ? null : s.getMarket().getMarketName(), s == null ? null : s.getCreator().getShowroomName(),
                    h.getDetail(), 0, 0, 0, "RECALCULATED", label, "RECALCULATED", label, null, null, h.getOccurredAt(),
                    null, null, null));
        }
        return rows;
    }

    private static boolean matches(AdminSettlementDto.ClawbackItem item, String pattern) {
        return contains(item.clawbackNumber(), pattern) || contains(item.originSettlementNumber(), pattern)
                || contains(item.orderNumber(), pattern) || contains(item.brandName(), pattern)
                || contains(item.showroomName(), pattern);
    }

    private static boolean contains(String value, String pattern) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(pattern);
    }

    private static SettlementClawback latest(List<SettlementClawbackViews.Row> group, ClawbackSide side) {
        return group.stream().map(SettlementClawbackViews.Row::clawback).filter(c -> c.getSide() == side)
                .max(Comparator.comparingInt(SettlementClawback::getSeq)).orElse(null);
    }

    private static long sum(List<SettlementClawbackViews.Row> group, ClawbackSide side) {
        return group.stream().map(SettlementClawbackViews.Row::clawback).filter(c -> c.getSide() == side)
                .mapToLong(SettlementClawback::getAmount).sum();
    }
}
