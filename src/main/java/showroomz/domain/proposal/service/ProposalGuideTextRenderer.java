package showroomz.domain.proposal.service;

import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.global.utils.KoreanJosa;
import showroomz.global.utils.KstDates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 안내문(파트너센터 05c P3a · 69 계획 3-11) — DM · 문자 · 카톡에 그대로 붙여 넣는 글. 누구에게나 같다(받는 사람 · 메시지 없음 · 이모지 없음).
 * 글자 수가 DM 한도(1,000자)를 넘으면 {@code overLimit} 만 알린다(막지 않음).
 */
public final class ProposalGuideTextRenderer {

    public static final int DM_LIMIT = 1_000;

    private ProposalGuideTextRenderer() {
    }

    public record GuideText(String text, int length, boolean overLimit) {
    }

    /**
     * @param link          링크 주소 — {@code https://} 는 떼고 적는다. 미리보기면 자리 표시 글
     * @param replyDeadline 회신 기한 — 「링크를 닫을 때까지」면 null
     */
    public static GuideText render(ProposalSnapshotContent c, String link, LocalDateTime replyDeadline) {
        String brand = c.brand() == null || c.brand().name() == null ? "" : c.brand().name();
        String contact = c.contact() == null || c.contact().name() == null ? "" : c.contact().name();
        StringBuilder sb = new StringBuilder("안녕하세요.\n");
        sb.append((brand + " MD " + contact).strip()).append("입니다.\n");
        sb.append("\n[공구 제안 내용]\n");
        appendLine(sb, "상품", products(c.items()));
        appendLine(sb, "공구가", price(c.items()));
        appendLine(sb, "리워드", reward(c.conditions()));
        appendLine(sb, "희망 공구 기간", period(c));
        appendLine(sb, "샘플", sample(c.conditions()));
        appendLine(sb, "배송", shipping(c.shipping()));
        sb.append('\n').append(c.soldByExternalLink() ? "판매는 저희 자사몰이나 스마트스토어의 공구 전용 링크로 하시면 돼요." : "판매는 쇼룸에서 하시면 돼요.")
                .append('\n');
        sb.append("\n상품 소개와 자세한 조건은 아래 제안서에서 보실 수 있어요.\n");
        sb.append(link == null ? "" : link.replaceFirst("^https?://", "")).append('\n');
        sb.append('\n').append(deadline(replyDeadline)).append(" 편하게 회신 주세요. 궁금한 점은 이 메시지로 물어보셔도 돼요.\n");
        sb.append("감사합니다.");
        String text = sb.toString();
        int length = text.codePointCount(0, text.length());
        return new GuideText(text, length, length > DM_LIMIT);
    }

    private static void appendLine(StringBuilder sb, String label, String value) {
        if (value != null) {
            sb.append("- ").append(label).append(": ").append(value).append('\n');
        }
    }

    static String products(List<ProposalSnapshotContent.Item> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        String first = items.get(0).name();
        return items.size() == 1 ? first : first + " 외 " + (items.size() - 1) + "종";
    }

    static String price(List<ProposalSnapshotContent.Item> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        Integer min = items.stream().map(ProposalSnapshotContent.Item::groupBuyPrice).filter(Objects::nonNull).min(Integer::compare)
                .orElse(null);
        if (min == null) {
            return null;
        }
        Integer maxDiscount = items.stream().map(ProposalSnapshotContent.Item::discountRate).filter(Objects::nonNull)
                .max(Integer::compare).orElse(null);
        String head = won(min) + "원" + (items.size() > 1 ? "부터" : "");
        return maxDiscount == null || maxDiscount <= 0 ? head
                : head + " (정가 대비 " + (items.size() > 1 ? "최대 " : "") + maxDiscount + "% 할인)";
    }

    static String reward(ProposalSnapshotContent.Conditions cond) {
        if (cond == null || cond.rewardRateMin() == null) {
            return null;
        }
        String min = pct(cond.rewardRateMin());
        String max = cond.rewardRateMax() == null ? min : pct(cond.rewardRateMax());
        String rate = "판매 금액의 " + (min.equals(max) ? min : min + "~" + max) + "%";
        return cond.fixedFeeAmount() == null || cond.fixedFeeAmount() <= 0 ? rate
                : rate + " + 고정 지급비 " + shortWon(cond.fixedFeeAmount());
    }

    private static String period(ProposalSnapshotContent c) {
        String text = ProposalCards.periodText(c);
        return text == null || text.isBlank() ? null
                : text + (Boolean.TRUE.equals(c.conditions().period().negotiable()) ? ", 조율 가능" : "");
    }

    /** 「수분 크림 60ml 본품 1개를 제안 수락 후 무료로 보내 드려요」 — 유료면 비용을 괄호로. 샘플이 없으면 줄을 뺀다. */
    static String sample(ProposalSnapshotContent.Conditions cond) {
        ProposalSnapshotContent.Sample s = cond == null ? null : cond.sample();
        if (s == null || s.type() == null || ProposalSampleType.NONE.name().equals(s.type())) {
            return null;
        }
        String when = ProposalSampleType.AFTER_CONFIRM.name().equals(s.type()) ? ProposalSampleType.AFTER_CONFIRM.getLabel()
                : ProposalSampleType.ADVANCE.getLabel();
        String what = s.composition() == null || s.composition().isBlank() ? "샘플" : s.composition().strip();
        boolean paid = s.fee() != null && s.fee() > 0;
        return KoreanJosa.eulReul(what) + " " + when + (paid
                ? " 보내 드려요 (샘플 비용 " + won(s.fee()) + "원, 배송비 포함)" : " 무료로 보내 드려요");
    }

    static String shipping(ProposalSnapshotContent.Shipping s) {
        if (s == null) {
            return null;
        }
        String fee = s.deliveryFee() == null ? null : s.deliveryFee() <= 0 ? "무료배송" : "배송비 " + won(s.deliveryFee()) + "원";
        String lead = s.shippingLeadDays() == null ? null : "공구 종료 후 " + s.shippingLeadDays() + "영업일 이내 발송";
        if (fee == null && lead == null) {
            return null;
        }
        return fee == null ? lead : lead == null ? fee : fee + ", " + lead;
    }

    static String deadline(LocalDateTime replyDeadline) {
        if (replyDeadline == null) {
            return "마감 전까지";
        }
        LocalDate d = KstDates.toKstDate(replyDeadline);
        return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일까지";
    }

    private static String won(long amount) {
        return String.format("%,d", amount);
    }

    /** 만 원으로 떨어지면 「30만 원」, 아니면 「35,500원」. */
    static String shortWon(long amount) {
        return amount >= 10_000 && amount % 10_000 == 0 ? won(amount / 10_000) + "만 원" : won(amount) + "원";
    }

    private static String pct(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
