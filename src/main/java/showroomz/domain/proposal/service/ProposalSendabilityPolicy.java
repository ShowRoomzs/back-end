package showroomz.domain.proposal.service;

import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalItem;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 보내기 검사(61 설계서 3-4) — 저장한 뒤 상품이 바뀌었는지만 본다. 희망 공구 기간은 글이라 날짜로 막지 않는다(AK-70).
 * 회신 기한은 KST 달력으로 계산한다(0-13).
 */
public final class ProposalSendabilityPolicy {

    private ProposalSendabilityPolicy() {
    }

    /** 지금 보내면 회신 기한 = 보낸 날(KST) + N일의 23:59:59(0-5). 「링크를 닫을 때까지」면 null. */
    public static LocalDateTime replyDeadline(Proposal proposal, LocalDateTime now) {
        return proposal.isReplyUntilClosed() || proposal.getReplyDays() == null ? null
                : KstDates.endOfDay(KstDates.today(now).plusDays(proposal.getReplyDays()));
    }

    public static ProposalSendability evaluate(Proposal proposal, Map<Long, Product> products, LocalDateTime now) {
        LocalDateTime deadline = replyDeadline(proposal, now);
        LocalDate deadlineDate = deadline == null ? null : KstDates.toKstDate(deadline);
        List<ProposalSendability.InvalidItem> invalid = new ArrayList<>();
        for (ProposalItem item : proposal.getItems()) {
            Product product = products.get(item.getProductId());
            String problem = ProposalItemRules.productProblem(product, proposal.getMarketId());
            if (problem == null) {
                String price = ProposalItemRules.priceProblem(item.getGroupBuyPrice(), product.getRegularPrice());
                problem = ProposalItemRules.PRICE_ABOVE_REGULAR.equals(price) ? price : rewardProblem(item, product);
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

    /** 저장한 뒤 옵션이 생겼거나 옵션 추가금이 바뀌었는가 — 문제가 있는 첫 옵션의 이유. */
    private static String rewardProblem(ProposalItem item, Product product) {
        return ProposalItemRules.variantsOf(product).stream()
                .map(v -> ProposalItemRules.unitRewardProblem(item.unitRewardOf(v.getVariantId()),
                        ProposalItemRules.optionSalePrice(product, v, item.getGroupBuyPrice())))
                .filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** 보내기 API 공통 — 상품이 바뀌었으면 409 {@code PROPOSAL_ITEMS_INVALID}. */
    public static void require(Proposal proposal, Map<Long, Product> products, LocalDateTime now) {
        ProposalSendability s = evaluate(proposal, products, now);
        if (s.isOk()) {
            return;
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("sendability", s);
        details.put("invalidItems", s.invalidItems());
        throw new DetailedBusinessException(ErrorCode.PROPOSAL_ITEMS_INVALID,
                "상품 " + s.invalidItems().size() + "개를 고쳐야 보낼 수 있어요.", details);
    }
}
