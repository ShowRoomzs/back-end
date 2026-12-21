package showroomz.api.common.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import showroomz.domain.proposal.service.ProposalScheduleCalculator;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalPostTiming;
import showroomz.domain.proposal.type.ProposalPriceDisclosure;
import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.global.utils.KstDates;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * 제안서 PDF 본문(61 설계서 8-1) — 견본 v0.7 의 겉모양 · 화면 rev.9 의 문구. 비운 줄 · 섹션은 빼고 번호를 당긴다.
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

    public record ProductCard(String name, String image, List<String> features) {
    }

    public record PriceRow(String name, String options, String regular, String groupBuy, boolean star, String discount,
                           String rewardRate, String unitReward) {
    }

    public record Reply(String qrSvg, String urlText, String contact) {
    }

    public record Section(String number, String title, String kind, List<Kv> kv, List<ProductCard> products,
                          List<PriceRow> prices, boolean priceStar, List<Kv> kvAfter, List<ProposalScheduleCalculator.Row> schedule,
                          String note, Reply reply) {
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
            sections.add(new Section(n.next(), "브랜드 소개", "KV", brandKv, null, null, false, null, null, null, null));
        }

        // 02 상품 소개 · 03 상품 · 공구가
        List<ProposalSnapshotContent.Item> items = c.items() == null ? List.of() : c.items();
        if (!items.isEmpty()) {
            List<ProductCard> cards = items.stream().map(i -> new ProductCard(i.name(), inline.apply(i.thumbnailUrl()),
                    i.features() == null ? List.of() : i.features().stream().filter(f -> f != null && !f.isBlank()).toList())).toList();
            sections.add(new Section(n.next(), "상품 소개", "PRODUCTS", null, cards, null, false, null, null, null, null));
            boolean star = items.stream().anyMatch(i -> Boolean.TRUE.equals(i.optionPricesDiffer()));
            List<PriceRow> prices = items.stream().map(i -> new PriceRow(i.name(), optionsText(i.options()), won(i.regularPrice()),
                    won(i.groupBuyPrice()), Boolean.TRUE.equals(i.optionPricesDiffer()),
                    i.discountRate() == null ? "" : i.discountRate() + "%", i.rewardRate() == null ? "" : pct(i.rewardRate()) + "%",
                    won(i.unitReward()))).toList();
            List<Kv> after = kvs(
                    kv("가격 조건", Boolean.TRUE.equals(c.priceNegotiable()) ? "공구가 · 리워드율은 협의할 수 있어요" : null),
                    kv("소비자 혜택", c.consumerBenefit()));
            sections.add(new Section(n.next(), "상품 · 공구가", "PRICES", null, null, prices, star, after, null, null, null));
        }

        // 04 진행 조건
        ProposalSnapshotContent.Conditions cond = c.conditions();
        List<Kv> condKv = kvs(
                cond == null || cond.rewardRateMin() == null ? null
                        : new Kv("리워드율", "공구가의 " + range(cond.rewardRateMin(), cond.rewardRateMax()) + "%", "상품별 리워드율은 위 표",
                        true),
                cond == null || cond.fixedFeeAmount() == null || cond.fixedFeeAmount() <= 0 ? null
                        : new Kv("고정 지급비", won(cond.fixedFeeAmount()) + "원", "판매 리워드와 별도로 드려요", true),
                period(cond),
                sample(cond),
                new Kv("판매 방식", "쇼룸 링크로 판매", "결제 · 주문 수집 · 교환 · 반품 응대는 브랜드가 해요", false));
        sections.add(new Section(n.next(), "진행 조건", "KV", condKv, null, null, false, null, null, null, null));

        // 05 진행 일정(예정)
        sections.add(new Section(n.next(), "진행 일정(예정)", "SCHEDULE", null, null, null, false, null,
                ProposalScheduleCalculator.rows(c, e.replyDeadline()), null, null));

        // 06 콘텐츠 가이드
        List<Kv> contentKv = contentGuide(c.content());
        if (!contentKv.isEmpty()) {
            sections.add(new Section(n.next(), "콘텐츠 가이드", "KV", contentKv, null, null, false, null, null, null, null));
        }

        // 07 배송
        List<Kv> shippingKv = shipping(c.shipping());
        if (!shippingKv.isEmpty()) {
            sections.add(new Section(n.next(), "배송", "KV", shippingKv, null, null, false, null, null, null, null));
        }

        // 08 비고
        if (c.note() != null && !c.note().isBlank()) {
            sections.add(new Section(n.next(), "비고", "NOTE", null, null, null, false, null, null, c.note().strip(), null));
        }

        // 09 회신 방법 — 링크가 있는 판만(스튜디오판 · 대화방으로 보낸 건은 없음)
        if (e.replyUrl() != null) {
            sections.add(new Section(n.next(), "회신 방법", "REPLY", null, null, null, false, null, null, null,
                    new Reply(ProposalQrSvg.of(e.replyUrl(), 104), stripScheme(e.replyUrl()), contactLine(c.contact(), true))));
        }

        String replyText = e.replyDeadline() != null ? KstDates.toKstDate(e.replyDeadline()).format(MD) + "까지"
                : c.replyDays() == null ? "협의" : "받은 날부터 " + c.replyDays() + "일";
        return new Document(brand == null ? "" : brand.name(), brand == null ? null : inline.apply(brand.logoUrl()), c.title(),
                e.recipient(), e.sentAt() == null ? null : KstDates.toKstDate(e.sentAt()).format(YMD), contactLine(c.contact(), false),
                replyText, e.message() == null || e.message().isBlank() ? null : e.message().strip(), sections);
    }

    private static Kv period(ProposalSnapshotContent.Conditions cond) {
        if (cond == null || cond.period() == null) {
            return null;
        }
        ProposalSnapshotContent.Period p = cond.period();
        String sub = Boolean.TRUE.equals(p.negotiable()) ? "조율할 수 있어요" : null;
        if ("DATES".equals(p.type()) && p.start() != null && p.end() != null) {
            long days = p.end().toEpochDay() - p.start().toEpochDay() + 1;
            String end = p.end().getYear() == p.start().getYear() ? p.end().format(MD) : p.end().format(YMD);
            return new Kv("공구 기간", p.start().format(YMD) + " ~ " + end + " (" + days + "일)", sub, false);
        }
        return p.days() == null ? null : new Kv("공구 기간", p.days() + "일 · 날짜는 협의", sub, false);
    }

    private static Kv sample(ProposalSnapshotContent.Conditions cond) {
        if (cond == null || cond.sample() == null || cond.sample().type() == null) {
            return null;
        }
        ProposalSampleType type;
        try {
            type = ProposalSampleType.valueOf(cond.sample().type());
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return type == ProposalSampleType.NONE ? new Kv("샘플", "없어요", null, false)
                : new Kv("샘플", type.getLabel(), cond.sample().composition(), false);
    }

    private static List<Kv> contentGuide(ProposalSnapshotContent.Content ct) {
        if (ct == null) {
            return List.of();
        }
        List<String> counts = new ArrayList<>();
        if (ct.feed() != null && ct.feed() > 0) counts.add("피드 " + ct.feed());
        if (ct.reels() != null && ct.reels() > 0) counts.add("릴스 " + ct.reels());
        if (ct.story() != null && ct.story() > 0) counts.add("스토리 " + ct.story());
        ProposalPostTiming timing = enumOf(ProposalPostTiming.class, ct.postTiming());
        ProposalPriceDisclosure disclosure = enumOf(ProposalPriceDisclosure.class, ct.priceDisclosure());
        return kvs(
                counts.isEmpty() ? null : new Kv("콘텐츠 · 수량", String.join(" · ", counts), null, false),
                kv("게시 시점", timing == null ? null : timing.getLabel()),
                kv("게시 유지", ct.postRetentionDays() == null ? null : "공구 마감 뒤 " + ct.postRetentionDays() + "일"),
                kv("강조할 점", ct.highlights()),
                kv("꼭 넣어 주세요", ct.mustInclude()),
                kv("초안 수정", Boolean.TRUE.equals(ct.preReview())
                        ? "초안 확인 뒤 수정 요청 " + (ct.revisionCount() == null ? 1 : ct.revisionCount()) + "회" : null),
                kv("피해야 할 표현", ct.avoidExpressions()),
                kv("가격 공개", disclosure == null ? null : disclosure.getLabel()),
                kv("2차 활용", Boolean.TRUE.equals(ct.secondaryUse())
                        ? (ct.secondaryUseMonths() == null ? "원해요" : ct.secondaryUseMonths() + "개월") : null),
                kv("광고 표기", "게시물 첫 줄에 「유료광고 포함」"));
    }

    private static List<Kv> shipping(ProposalSnapshotContent.Shipping s) {
        if (s == null) {
            return List.of();
        }
        String fee = null;
        if (s.deliveryFee() != null) {
            fee = s.deliveryFee() <= 0 ? "무료" : won(s.deliveryFee()) + "원";
            if (s.deliveryFee() > 0 && s.freeShippingThreshold() != null && s.freeShippingThreshold() > 0) {
                fee += " (" + won(s.freeShippingThreshold()) + "원 이상 무료)";
            }
            String extra = surcharge(s.jejuSurcharge(), s.remoteAreaSurcharge());
            if (extra != null) {
                fee += " · " + extra;
            }
        }
        return kvs(
                kv("배송비", fee),
                kv("발송 기한", s.shippingLeadDays() == null ? null
                        : "공구 마감 후 " + s.shippingLeadDays() + "영업일 이내 (주말 · 공휴일 빼고)"),
                kv("준비 수량", s.preparedQuantity() == null ? null : won(s.preparedQuantity()) + "개 (상품 합계)"));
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
        if (options == null || options.size() <= 1) {
            return null;
        }
        List<String> names = options.stream().map(ProposalSnapshotContent.Option::name).filter(Objects::nonNull).toList();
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
