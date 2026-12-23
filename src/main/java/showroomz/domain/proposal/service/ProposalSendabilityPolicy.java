package showroomz.domain.proposal.service;

import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalItem;
import showroomz.domain.proposal.type.ProposalPeriodType;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「기간 지남」 · 보내기 검사(61 설계서 3-4). 판정 순서는 {@code PERIOD_PASSED → DEADLINE_AFTER_START → ITEMS_INVALID} — 앞의 것 하나만.
 * 오늘 · 회신 기한은 KST 달력으로 계산한다(0-13).
 */
public final class ProposalSendabilityPolicy {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    private ProposalSendabilityPolicy() {
    }

    /** 오늘 보내면 회신 기한 = 보낸 날(KST) + N일의 23:59:59(0-5). */
    public static LocalDateTime replyDeadline(int replyDays, LocalDateTime now) {
        return KstDates.endOfDay(KstDates.today(now).plusDays(replyDays));
    }

    public static ProposalSendability evaluate(Proposal proposal, Map<Long, Product> products, LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        LocalDate deadlineDate = today.plusDays(proposal.getReplyDays());
        LocalDateTime deadline = KstDates.endOfDay(deadlineDate);
        if (proposal.getPeriodType() == ProposalPeriodType.DATES) {
            if (proposal.getPeriodEndDate() != null && proposal.getPeriodEndDate().isBefore(today)) {
                return new ProposalSendability(ProposalSendability.PERIOD_PASSED, deadline, deadlineDate, null);
            }
            if (proposal.getPeriodStartDate() != null && deadlineDate.isAfter(proposal.getPeriodStartDate())) {
                return new ProposalSendability(ProposalSendability.DEADLINE_AFTER_START, deadline, deadlineDate, null);
            }
        }
        List<ProposalSendability.InvalidItem> invalid = new ArrayList<>();
        for (ProposalItem item : proposal.getItems()) {
            Product product = products.get(item.getProductId());
            String problem = ProposalItemRules.productProblem(product, proposal.getMarketId());
            if (problem == null) {
                String price = ProposalItemRules.priceProblem(item.getGroupBuyPrice(), product.getRegularPrice());
                problem = ProposalItemRules.PRICE_ABOVE_REGULAR.equals(price) ? price : null;
            }
            if (problem != null) {
                invalid.add(new ProposalSendability.InvalidItem(item.getProductId(), product == null ? null : product.getName(),
                        problem));
            }
        }
        if (!invalid.isEmpty()) {
            return new ProposalSendability(ProposalSendability.ITEMS_INVALID, deadline, deadlineDate, invalid);
        }
        return new ProposalSendability(ProposalSendability.OK, deadline, deadlineDate, null);
    }

    /** 보내기 API 공통 — OK 가 아니면 409(기간은 {@code PROPOSAL_PERIOD_NOT_SENDABLE}, 상품은 {@code PROPOSAL_ITEMS_INVALID} · 화면 목적지가 다름). */
    public static void require(Proposal proposal, Map<Long, Product> products, LocalDateTime now) {
        ProposalSendability s = evaluate(proposal, products, now);
        if (s.isOk()) {
            return;
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("sendability", s);
        if (ProposalSendability.ITEMS_INVALID.equals(s.code())) {
            details.put("invalidItems", s.invalidItems());
            throw new DetailedBusinessException(ErrorCode.PROPOSAL_ITEMS_INVALID,
                    "상품 " + s.invalidItems().size() + "개를 고쳐야 보낼 수 있어요.", details);
        }
        String message = ProposalSendability.PERIOD_PASSED.equals(s.code())
                ? "공구 기간(" + proposal.getPeriodStartDate().format(MD) + " ~ " + proposal.getPeriodEndDate().format(MD) + ")이 지났어요."
                : "오늘(" + KstDates.today(now).format(MD) + ") 보내면 회신 기한이 " + s.replyDeadlineDateIfSentToday().format(MD)
                + "예요. 이 제안서의 공구는 " + proposal.getPeriodStartDate().format(MD) + "에 시작해요.";
        throw new DetailedBusinessException(ErrorCode.PROPOSAL_PERIOD_NOT_SENDABLE, message, details);
    }
}
