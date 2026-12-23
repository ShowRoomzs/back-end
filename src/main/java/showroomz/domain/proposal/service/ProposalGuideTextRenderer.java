package showroomz.domain.proposal.service;

import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.global.utils.KoreanJosa;
import showroomz.global.utils.KstDates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 안내문(61 설계서 8-3 · P3c) — DM 으로 붙여 넣을 글. 이모지 없음. 글자 수가 DM 한도(1,000자)를 넘으면 {@code overLimit} 만 알린다(막지 않음).
 */
public final class ProposalGuideTextRenderer {

    public static final int DM_LIMIT = 1_000;

    private ProposalGuideTextRenderer() {
    }

    public record GuideText(String text, int length, boolean overLimit) {
    }

    /**
     * @param recipient     받는 사람(handle 또는 쇼룸명) — 없으면 「안녕하세요.」
     * @param link          링크 — 미리보기면 자리 표시 글
     * @param replyDeadline 건의 회신 기한 — 없으면(공용 링크) 「받은 날부터 N일 안에」
     */
    public static GuideText render(ProposalSnapshotContent c, String recipient, String message, String link,
                                   LocalDateTime replyDeadline) {
        String brand = c.brand() == null || c.brand().name() == null ? "" : c.brand().name();
        String contact = c.contact() == null || c.contact().name() == null ? "" : c.contact().name();
        String signature = (brand + " " + contact).trim();
        StringBuilder sb = new StringBuilder();
        sb.append(recipient == null || recipient.isBlank() ? "안녕하세요." : "안녕하세요, " + recipient + "님.").append('\n');
        sb.append(signature).append("입니다.").append('\n');
        if (message != null && !message.isBlank()) {
            sb.append('\n').append(message.strip()).append('\n');
        }
        sb.append('\n').append("[공구 제안 내용]").append('\n');
        appendLine(sb, "상품", products(c.items()));
        appendLine(sb, "공구가", price(c.items()));
        appendLine(sb, "리워드", reward(c.conditions()));
        appendLine(sb, "기간", period(c.conditions()));
        appendLine(sb, "샘플", sample(c.conditions()));
        appendLine(sb, "배송", shipping(c.shipping()));
        sb.append('\n').append("판매는 쇼룸 링크로 하시면 되고, 결제 · 주문 · 교환 · 반품 응대는 브랜드에서 맡아요.").append('\n');
        sb.append("상품 소개와 자세한 조건은 아래 제안서에서 보실 수 있어요.").append('\n');
        sb.append(link == null ? "" : link).append('\n');
        sb.append('\n').append(deadline(replyDeadline, c.replyDays())).append(" 편하게 회신 주세요. 궁금한 점은 이 메시지로 물어보셔도 돼요.")
                .append('\n');
        sb.append("감사합니다.").append('\n');
        sb.append(signature).append(" 드림");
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
                : rate + " + 고정 지급비 " + won(cond.fixedFeeAmount()) + "원";
    }

    static String period(ProposalSnapshotContent.Conditions cond) {
        if (cond == null || cond.period() == null) {
            return null;
        }
        ProposalSnapshotContent.Period p = cond.period();
        String tail = Boolean.TRUE.equals(p.negotiable()) ? " (조율 가능)" : "";
        if ("DATES".equals(p.type()) && p.start() != null && p.end() != null) {
            long days = p.end().toEpochDay() - p.start().toEpochDay() + 1;
            String end = p.end().getMonthValue() == p.start().getMonthValue() && p.end().getYear() == p.start().getYear()
                    ? p.end().getDayOfMonth() + "일(" + dow(p.end()) + ")" : md(p.end());
            return md(p.start()) + " ~ " + end + ", " + days + "일" + tail;
        }
        return p.days() == null ? null : p.days() + "일 · 날짜는 협의";
    }

    static String sample(ProposalSnapshotContent.Conditions cond) {
        if (cond == null || cond.sample() == null || cond.sample().type() == null) {
            return null;
        }
        ProposalSampleType type;
        try {
            type = ProposalSampleType.valueOf(cond.sample().type());
        } catch (IllegalArgumentException e) {
            return null;
        }
        String comp = cond.sample().composition();
        String what = comp == null || comp.isBlank() ? "샘플" : comp.strip();
        return switch (type) {
            case ADVANCE -> KoreanJosa.eulReul(what) + " 먼저 보내 드려요";
            case AFTER_CONFIRM -> "공구가 확정되면 보내 드려요";
            case NONE -> null;
        };
    }

    static String shipping(ProposalSnapshotContent.Shipping s) {
        if (s == null) {
            return null;
        }
        String fee = s.deliveryFee() == null ? null : s.deliveryFee() <= 0 ? "무료배송" : "배송비 " + won(s.deliveryFee()) + "원";
        String lead = s.shippingLeadDays() == null ? null : "공구 마감 후 " + s.shippingLeadDays() + "영업일 이내 발송";
        if (fee == null && lead == null) {
            return null;
        }
        return fee == null ? lead : lead == null ? fee : fee + ", " + lead;
    }

    static String deadline(LocalDateTime replyDeadline, Integer replyDays) {
        if (replyDeadline != null) {
            LocalDate d = KstDates.toKstDate(replyDeadline);
            return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일까지";
        }
        return replyDays == null ? "편하실 때" : "받은 날부터 " + replyDays + "일 안에";
    }

    private static String md(LocalDate d) {
        return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일(" + dow(d) + ")";
    }

    private static String dow(LocalDate d) {
        return d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN);
    }

    private static String won(long amount) {
        return String.format("%,d", amount);
    }

    private static String pct(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
