package showroomz.api.common.proposal.service;

import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.proposal.service.ProposalCards;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.global.utils.KstDates;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * 제안서 PDF 본문(61 설계서 8-1) — 견본 v0.18(1230)의 모양과 문구. 비운 줄 · 섹션은 빼고 번호를 당긴다.
 * 템플릿이 단순하게 돌도록 줄 · 섹션은 여기서 다 만들어 넘긴다.
 */
@Component
@RequiredArgsConstructor
public class ProposalPdfTemplate {

    static final int INTRO_PDF_LIMIT = 300;
    private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    private final TemplateEngine templates;

    /** 문서 한 부의 바깥 값 — 사본 바깥(받는 사람 · 기한 · 링크)은 판마다 다르다. */
    public record Edition(String recipient, LocalDateTime sentAt, LocalDateTime replyDeadline, String message,
                          String replyUrl, Function<String, String> imageInliner) {
    }

    public record Kv(String label, String value, String sub, boolean accent) {
    }

    public record PriceRow(String name, String image, String options, String introduction, String regular, String groupBuy, boolean star, String discount,
                           String rewardRate, String unitReward) {
    }

    public record Reply(String qrSvg, String urlText, String contact) {
    }

    public record Section(String number, String title, String kind, List<Kv> kv, List<PriceRow> prices, boolean priceStar,
                          List<Kv> kvAfter, String note, Reply reply) {

        static Section kv(String number, String title, List<Kv> kv) {
            return new Section(number, title, "KV", kv, null, false, null, null, null);
        }
    }

    public record Document(String brandName, String logo, String title, String recipient, String sentDate, String contact,
                           String replyText, String message, List<Section> sections) {
    }

    public String render(ProposalSnapshotContent c, Edition e) {
        Context context = new Context(Locale.KOREAN);
        context.setVariable("d", document(c, e));
        return templates.process("proposal/proposal-document", context);
    }

    Document document(ProposalSnapshotContent c, Edition e) {
        Function<String, String> inline = e.imageInliner() == null ? u -> null : e.imageInliner();
        List<Section> sections = new ArrayList<>();
        Numbering n = new Numbering();

        // 01 브랜드 소개
        ProposalSnapshotContent.Brand brand = c.brand();
        List<Kv> brandKv = kvs(
                kv("소개", brand == null ? null : cut(brand.intro(), INTRO_PDF_LIMIT)),
                kv("대표 실적", brand == null ? null : brand.achievements()),
                kv("공식 채널", brand == null ? null : stripScheme(brand.siteUrl())));
        if (!brandKv.isEmpty()) {
            sections.add(Section.kv(n.next(), "브랜드 소개", brandKv));
        }

        // 02 상품 · 공구가 — 상품마다 이미지 · 가격 · 구성 · 소개를 한 묶음으로
        List<ProposalSnapshotContent.Item> items = c.items() == null ? List.of() : c.items();
        if (!items.isEmpty()) {
            boolean star = items.stream().anyMatch(i -> Boolean.TRUE.equals(i.optionPricesDiffer()));
            List<PriceRow> prices = items.stream().map(i -> new PriceRow(i.name(), inline.apply(i.thumbnailUrl()),
                    optionsText(i.options()), blankToNull(i.introduction()), won(i.regularPrice()), won(i.groupBuyPrice()), Boolean.TRUE.equals(i.optionPricesDiffer()),
                    i.discountRate() == null ? "" : i.discountRate() + "%", i.rewardRate() == null ? "" : pct(i.rewardRate()) + "%",
                    won(i.unitReward()))).toList();
            List<Kv> after = kvs(
                    kv("가격 조건", "공구 기간 최저가 보장"),
                    kv("소비자 혜택", c.consumerBenefit()));
            sections.add(new Section(n.next(), "상품 · 공구가", "PRICES", null, prices, star, after, null, null));
        }

        // 03 진행 조건
        ProposalSnapshotContent.Conditions cond = c.conditions();
        List<Kv> condKv = kvs(
                cond == null || cond.rewardRateMin() == null ? null
                        : new Kv("리워드율", "공구가의 " + range(cond.rewardRateMin(), cond.rewardRateMax()) + "%",
                        "상품별 리워드율은 위 표" + (Boolean.TRUE.equals(c.priceNegotiable()) ? " · 협의할 수 있어요" : ""), true),
                cond == null || cond.fixedFeeAmount() == null || cond.fixedFeeAmount() <= 0 ? null
                        : new Kv("고정 지급비", won(cond.fixedFeeAmount()) + "원", "판매 리워드와 별도로 드려요", true),
                period(c),
                sample(cond),
                sampleFee(cond),
                kv("판매 방식", c.saleMethod() == null ? ProposalSaleMethod.SHOWROOM.getLabel() : c.saleMethod().getLabel()));
        sections.add(Section.kv(n.next(), "진행 조건", condKv));

        // 04 배송
        List<Kv> shippingKv = shipping(c.shipping());
        if (!shippingKv.isEmpty()) {
            sections.add(Section.kv(n.next(), "배송", shippingKv));
        }

        // 05 비고
        if (c.note() != null && !c.note().isBlank()) {
            sections.add(new Section(n.next(), "비고", "NOTE", null, null, false, null, c.note().strip(), null));
        }

        // 06 회신 방법 — 링크가 있는 판만(스튜디오판 · 대화방으로 보낸 건은 없음)
        if (e.replyUrl() != null) {
            sections.add(new Section(n.next(), "회신 방법", "REPLY", null, null, false, null, null,
                    new Reply(ProposalQrSvg.of(e.replyUrl(), 104), stripScheme(e.replyUrl()), contactLine(c.contact(), true))));
        }

        String replyText = e.replyDeadline() != null ? KstDates.toKstDate(e.replyDeadline()).format(MD) + "까지" : "마감 전까지";
        return new Document(brand == null ? "" : brand.name(), brand == null ? null : inline.apply(brand.logoUrl()), c.name(),
                e.recipient(), e.sentAt() == null ? null : KstDates.toKstDate(e.sentAt()).format(YMD), contactLine(c.contact(), false),
                replyText, e.message() == null || e.message().isBlank() ? null : e.message().strip(), sections);
    }

    private static Kv period(ProposalSnapshotContent c) {
        String text = ProposalCards.periodText(c);
        return text == null ? null : new Kv("희망 공구 기간", text,
                Boolean.TRUE.equals(c.conditions().period().negotiable()) ? "조율할 수 있어요" : null, false);
    }

    private static Kv sample(ProposalSnapshotContent.Conditions cond) {
        ProposalSampleType type = sampleType(cond);
        return type == null ? null : type == ProposalSampleType.NONE ? new Kv("샘플 제공", type.getLabel(), null, false)
                : new Kv("샘플 제공", type.getLabel(), cond.sample().composition(), false);
    }

    /** 샘플을 주지 않으면 줄을 뺀다. */
    private static Kv sampleFee(ProposalSnapshotContent.Conditions cond) {
        ProposalSampleType type = sampleType(cond);
        if (type == null || type == ProposalSampleType.NONE || cond.sample().fee() == null) {
            return null;
        }
        return kv("샘플 비용", cond.sample().fee() == 0 ? "무료" : won(cond.sample().fee()) + "원 · 배송비 포함 · 브랜드에 직접 입금");
    }

    private static ProposalSampleType sampleType(ProposalSnapshotContent.Conditions cond) {
        return cond == null || cond.sample() == null ? null : enumOf(ProposalSampleType.class, cond.sample().type());
    }

    private static List<Kv> shipping(ProposalSnapshotContent.Shipping s) {
        if (s == null) {
            return List.of();
        }
        String fee = null;
        if (s.deliveryFee() != null) {
            fee = s.deliveryFee() <= 0 ? "무료" : won(s.deliveryFee()) + "원";
            if (s.deliveryFee() > 0 && s.freeShippingThreshold() != null && s.freeShippingThreshold() > 0) {
                fee += " · " + won(s.freeShippingThreshold()) + "원 이상 무료";
            }
            String extra = surcharge(s.jejuSurcharge(), s.remoteAreaSurcharge());
            if (extra != null) {
                fee += " (" + extra + ")";
            }
        }
        return kvs(
                kv("배송비", fee),
                kv("발송 기한", s.shippingLeadDays() == null ? null
                        : "공구 종료 후 " + s.shippingLeadDays() + "영업일 이내"),
                kv("준비 물량", s.preparedQuantity() == null ? null : won(s.preparedQuantity()) + "개 (상품 합계)"));
    }

    private static String surcharge(Integer jeju, Integer remote) {
        boolean j = jeju != null && jeju > 0;
        boolean r = remote != null && remote > 0;
        if (j && r && jeju.equals(remote)) return "제주 · 도서산간 " + won(jeju) + "원 추가";
        if (j && r) return "제주 " + won(jeju) + "원 · 도서산간 " + won(remote) + "원 추가";
        if (j) return "제주 " + won(jeju) + "원 추가";
        if (r) return "도서산간 " + won(remote) + "원 추가";
        return null;
    }

    static String optionsText(List<ProposalSnapshotContent.Option> options) {
        List<String> names = options == null ? List.of()
                : options.stream().map(ProposalSnapshotContent.Option::name).filter(n -> n != null && !n.isBlank()).toList();
        if (names.isEmpty()) {
            return null;
        }
        String head = String.join(" · ", names.subList(0, Math.min(3, names.size())));
        return "구성 " + head + (names.size() > 3 ? " 외 " + (names.size() - 3) + "개" : "");
    }

    private static String contactLine(ProposalSnapshotContent.Contact contact, boolean forReply) {
        if (contact == null || contact.name() == null) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        if (contact.email() != null) parts.add(contact.email());
        if (forReply && contact.phone() != null) parts.add(contact.phone());
        if (forReply) {
            return "문의 " + contact.name() + (parts.isEmpty() ? "" : " (" + String.join(" · ", parts) + ")");
        }
        return contact.name() + (contact.email() == null ? "" : " · " + contact.email());
    }

    private static List<Kv> kvs(Kv... rows) {
        List<Kv> list = new ArrayList<>();
        for (Kv r : rows) {
            if (r != null && r.value() != null && !r.value().isBlank()) {
                list.add(r);
            }
        }
        return list;
    }

    private static Kv kv(String label, String value) {
        return value == null || value.isBlank() ? null : new Kv(label, value.strip(), null, false);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    static String cut(String s, int max) {
        if (s == null) return null;
        String t = s.strip();
        return t.codePointCount(0, t.length()) <= max ? t : t.substring(0, t.offsetByCodePoints(0, max)) + "…";
    }

    static String stripScheme(String url) {
        return url == null ? null : url.replaceFirst("^https?://", "").replaceFirst("/$", "");
    }

    private static String range(BigDecimal min, BigDecimal max) {
        String a = pct(min);
        String b = max == null ? a : pct(max);
        return a.equals(b) ? a : a + "~" + b;
    }

    private static String pct(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    private static String won(Number v) {
        return v == null ? "" : String.format("%,d", v.longValue());
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String name) {
        if (name == null) return null;
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static final class Numbering {
        private int n;

        String next() {
            return String.format("%02d", ++n);
        }
    }
}
