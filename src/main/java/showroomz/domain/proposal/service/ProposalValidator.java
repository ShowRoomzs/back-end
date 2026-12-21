package showroomz.domain.proposal.service;

import showroomz.domain.market.service.MarketDescriptionPolicy;
import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.type.ProposalPeriodType;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 제안서 저장 검증(61 설계서 3-2 · P2a) — 칸 단위 오류를 <b>한 번에</b> 모아 400 {@code PROPOSAL_VALIDATION_FAILED}({@code violations})로 돌려준다.
 * 비고의 연락처만 걸렸으면 400 {@code PROPOSAL_NOTE_CONTACT_NOT_ALLOWED}. 상품 판정(내 마켓 · 진열 · 정가 이하 · 10원 단위 · 리워드율 0 ~ 90)은
 * 계약 작성과 같은 식이다({@link ProposalItemRules}).
 */
public final class ProposalValidator {

    public static final int TITLE_MIN = 2;
    public static final int TITLE_MAX = 30;
    public static final Set<Integer> REPLY_DAYS = Set.of(7, 14, 30);
    public static final int MAX_ITEMS = 10;
    public static final int MIN_PERIOD_DAYS = 3;
    public static final int MAX_PERIOD_DAYS = 30;
    /** 공구 시작일은 회신 기한 7일 뒤부터(계약 LEAD_TIME_DAYS 와 같음). */
    public static final int LEAD_DAYS_AFTER_REPLY = 7;
    public static final int FIXED_FEE_MAX = 10_000_000;
    public static final Set<Integer> RETENTION_DAYS = Set.of(30, 60, 90);

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^[0-9][0-9-]{7,18}[0-9]$");

    /** 비고 연락처(3-2) — 전화 · 이메일 · 카카오톡 아이디 · URL. 꼭 넣어 주세요의 @계정 · #태그는 보지 않는다. */
    private static final List<Pattern> NOTE_CONTACT = List.of(
            Pattern.compile("(?<![0-9])(?:[0-9][\\s-]?){8,10}[0-9](?![0-9])"),
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+\\.[A-Za-z0-9.-]+"),
            Pattern.compile("(카톡|카카오톡|카카오|kakao)\\s*(id|아이디|ID)?\\s*[:：]?\\s*[A-Za-z0-9_.-]{3,}", Pattern.CASE_INSENSITIVE),
            Pattern.compile("https?://|www\\.|[A-Za-z0-9-]+\\.(com|co\\.kr|kr|net|org|io|me|shop|store|link|ly)(?![A-Za-z])",
                    Pattern.CASE_INSENSITIVE));

    private ProposalValidator() {
    }

    /** 앞뒤 공백 정리 · 빈 문자열 → null · 특장점 빈 줄 제거. */
    public static ProposalForm normalize(ProposalForm f) {
        List<ProposalForm.Item> items = f.items() == null ? List.of() : f.items().stream()
                .map(i -> i == null ? null : new ProposalForm.Item(i.productId(), i.groupBuyPrice(), i.rewardRate(),
                        i.features() == null ? List.of() : i.features().stream().map(ProposalValidator::trim)
                                .filter(java.util.Objects::nonNull).toList()))
                .toList();
        return new ProposalForm(f.version(), trim(f.title()), f.replyDays(), trim(f.contactName()), trim(f.contactEmail()),
                trim(f.contactPhone()), f.contactPhoneVisible(), f.brandIntro(), f.brandIntroBase(), trim(f.achievements()),
                items, f.priceNegotiable(), trim(f.consumerBenefit()), f.fixedFeeAmount(), f.periodType(), f.periodStartDate(),
                f.periodEndDate(), f.periodDays(), f.periodNegotiable(), f.sampleType(), trim(f.sampleComposition()),
                f.schedSampleOffsetDays(), f.schedDraftDaysBefore(), f.schedContractDaysBefore(), f.contentFeedCount(),
                f.contentReelsCount(), f.contentStoryCount(), f.postTiming(), f.teaserStory(), f.postRetentionDays(),
                trim(f.highlights()), trim(f.mustInclude()), trim(f.avoidExpressions()), f.preReview(), f.revisionCount(),
                f.priceDisclosure(), f.secondaryUse(), f.secondaryUseMonths(), f.preparedQuantity(), trimKeepLines(f.note()));
    }

    /**
     * @param before   고칠 때 원래 원본(새로 만들면 null) — 공구 기간을 건드리지 않은 저장은 시작일 하한을 보지 않는다
     * @param products 폼의 상품 id → 상품(없는 id 는 빠진다)
     */
    public static void validate(ProposalForm f, Long marketId, Map<Long, Product> products, Proposal before, LocalDate today) {
        List<ProposalViolation> v = new ArrayList<>();
        length(v, "title", f.title(), TITLE_MIN, TITLE_MAX, true);
        if (f.replyDays() == null || !REPLY_DAYS.contains(f.replyDays())) {
            v.add(new ProposalViolation("replyDays", "INVALID", "회신 기한은 7 · 14 · 30일 중에서 골라 주세요."));
        }
        length(v, "contactName", f.contactName(), 1, 30, true);
        if (f.contactEmail() == null || f.contactEmail().length() > 100 || !EMAIL.matcher(f.contactEmail()).matches()) {
            v.add(new ProposalViolation("contactEmail", "INVALID", "이메일을 확인해 주세요."));
        }
        if (f.contactPhone() != null && (f.contactPhone().length() > 20 || !PHONE.matcher(f.contactPhone()).matches())) {
            v.add(new ProposalViolation("contactPhone", "INVALID", "전화번호를 확인해 주세요."));
        }
        if (ProposalForm.isTrue(f.contactPhoneVisible()) && f.contactPhone() == null) {
            v.add(new ProposalViolation("contactPhone", "REQUIRED", "보여 줄 전화번호를 적어 주세요."));
        }
        if (f.brandIntro() != null && MarketDescriptionPolicy.isTooLong(MarketDescriptionPolicy.normalize(f.brandIntro()))) {
            v.add(new ProposalViolation("brandIntro", "TOO_LONG", "브랜드 소개는 1,000자까지 쓸 수 있어요."));
        }
        length(v, "achievements", f.achievements(), 0, 60, false);
        length(v, "consumerBenefit", f.consumerBenefit(), 0, 60, false);
        validateItems(v, f.items(), marketId, products);
        if (f.fixedFeeAmount() != null && (f.fixedFeeAmount() < 0 || f.fixedFeeAmount() > FIXED_FEE_MAX)) {
            v.add(new ProposalViolation("fixedFeeAmount", "OUT_OF_RANGE", "고정 지급비는 0 ~ 1,000만 원이에요."));
        }
        validatePeriod(v, f, before, today);
        if (f.sampleType() == null) {
            v.add(new ProposalViolation("sampleType", "REQUIRED", "샘플을 골라 주세요."));
        }
        length(v, "sampleComposition", f.sampleComposition(), 0, 40, false);
        range(v, "schedSampleOffsetDays", f.schedSampleOffsetDays(), 0, 30);
        range(v, "schedDraftDaysBefore", f.schedDraftDaysBefore(), 0, 30);
        range(v, "schedContractDaysBefore", f.schedContractDaysBefore(), 3, 30);
        int feed = nz(f.contentFeedCount()), reels = nz(f.contentReelsCount()), story = nz(f.contentStoryCount());
        if (feed < 0 || reels < 0 || story < 0 || feed > 99 || reels > 99 || story > 99) {
            v.add(new ProposalViolation("contentFeedCount", "OUT_OF_RANGE", "콘텐츠 수량을 확인해 주세요."));
        } else if (feed + reels + story < 1) {
            v.add(new ProposalViolation("contentFeedCount", "REQUIRED", "콘텐츠를 1개 이상 골라 주세요."));
        }
        if (f.postTiming() == null) {
            v.add(new ProposalViolation("postTiming", "REQUIRED", "게시 시점을 골라 주세요."));
        }
        if (f.teaserStory() == null) {
            v.add(new ProposalViolation("teaserStory", "REQUIRED", "예고 스토리를 골라 주세요."));
        }
        if (f.postRetentionDays() != null && !RETENTION_DAYS.contains(f.postRetentionDays())) {
            v.add(new ProposalViolation("postRetentionDays", "INVALID", "게시 유지는 30 · 60 · 90일 중에서 골라 주세요."));
        }
        length(v, "highlights", f.highlights(), 0, 100, false);
        length(v, "mustInclude", f.mustInclude(), 0, 100, false);
        length(v, "avoidExpressions", f.avoidExpressions(), 0, 100, false);
        if (ProposalForm.isTrue(f.preReview()) && f.revisionCount() != null && f.revisionCount() != 1 && f.revisionCount() != 2) {
            v.add(new ProposalViolation("revisionCount", "INVALID", "수정 요청은 1회 · 2회 중에서 골라 주세요."));
        }
        if (f.priceDisclosure() == null) {
            v.add(new ProposalViolation("priceDisclosure", "REQUIRED", "가격 공개를 골라 주세요."));
        }
        if (ProposalForm.isTrue(f.secondaryUse())
                && (f.secondaryUseMonths() == null || f.secondaryUseMonths() < 1 || f.secondaryUseMonths() > 99)) {
            v.add(new ProposalViolation("secondaryUseMonths", "REQUIRED", "2차 활용 기간(개월)을 적어 주세요."));
        }
        if (f.preparedQuantity() != null && (f.preparedQuantity() < 1 || f.preparedQuantity() > 10_000_000)) {
            v.add(new ProposalViolation("preparedQuantity", "OUT_OF_RANGE", "준비 수량을 확인해 주세요."));
        }
        length(v, "note", f.note(), 0, 500, false);
        boolean noteContact = f.note() != null && NOTE_CONTACT.stream().anyMatch(p -> p.matcher(f.note()).find());
        if (noteContact) {
            v.add(new ProposalViolation("note", "CONTACT_NOT_ALLOWED", "연락처 · 외부 링크는 담당자 칸에 적어 주세요."));
        }
        if (!v.isEmpty()) {
            ErrorCode code = noteContact && v.size() == 1 ? ErrorCode.PROPOSAL_NOTE_CONTACT_NOT_ALLOWED
                    : ErrorCode.PROPOSAL_VALIDATION_FAILED;
            throw new DetailedBusinessException(code, code == ErrorCode.PROPOSAL_VALIDATION_FAILED
                    ? "고칠 곳이 " + v.size() + "개 있어요." : code.getMessage(), Map.of("violations", v));
        }
    }

    private static void validateItems(List<ProposalViolation> v, List<ProposalForm.Item> items, Long marketId,
                                      Map<Long, Product> products) {
        if (items == null || items.isEmpty()) {
            v.add(new ProposalViolation("items", "REQUIRED", "상품을 1개 이상 골라 주세요."));
            return;
        }
        if (items.size() > MAX_ITEMS) {
            v.add(new ProposalViolation("items", "TOO_MANY", "상품은 10개까지 담을 수 있어요."));
        }
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            ProposalForm.Item item = items.get(i);
            String prefix = "items[" + i + "]";
            if (item == null || item.productId() == null) {
                v.add(new ProposalViolation(prefix + ".productId", "REQUIRED", "상품을 골라 주세요."));
                continue;
            }
            if (!seen.add(item.productId())) {
                v.add(new ProposalViolation(prefix + ".productId", "DUPLICATE", "같은 상품을 두 번 담았어요."));
            }
            Product product = products.get(item.productId());
            String productProblem = ProposalItemRules.productProblem(product, marketId);
            if (productProblem != null) {
                v.add(new ProposalViolation(prefix + ".productId", productProblem, ProposalItemRules.messageOf(productProblem)));
            }
            String priceProblem = ProposalItemRules.priceProblem(item.groupBuyPrice(), product == null ? null : product.getRegularPrice());
            if (priceProblem != null) {
                v.add(new ProposalViolation(prefix + ".groupBuyPrice", priceProblem, ProposalItemRules.messageOf(priceProblem)));
            }
            String rateProblem = ProposalItemRules.rewardRateProblem(item.rewardRate());
            if (rateProblem != null) {
                v.add(new ProposalViolation(prefix + ".rewardRate", rateProblem, ProposalItemRules.messageOf(rateProblem)));
            }
            List<String> features = item.features() == null ? List.of() : item.features();
            if (features.size() > 3 || features.stream().anyMatch(s -> s.codePointCount(0, s.length()) > 30)) {
                v.add(new ProposalViolation(prefix + ".features", "INVALID", "특장점은 3줄 · 한 줄 30자까지예요."));
            }
        }
    }

    private static void validatePeriod(List<ProposalViolation> v, ProposalForm f, Proposal before, LocalDate today) {
        if (f.periodType() == null) {
            v.add(new ProposalViolation("periodType", "REQUIRED", "공구 기간을 골라 주세요."));
            return;
        }
        if (f.periodType() == ProposalPeriodType.DAYS) {
            if (f.periodDays() == null || f.periodDays() < MIN_PERIOD_DAYS || f.periodDays() > MAX_PERIOD_DAYS) {
                v.add(new ProposalViolation("periodDays", "OUT_OF_RANGE", "공구 기간은 3 ~ 30일이에요."));
            }
            return;
        }
        LocalDate start = f.periodStartDate();
        LocalDate end = f.periodEndDate();
        if (start == null || end == null) {
            v.add(new ProposalViolation("periodStartDate", "REQUIRED", "공구 시작일과 끝일을 골라 주세요."));
            return;
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (end.isBefore(start) || days < MIN_PERIOD_DAYS || days > MAX_PERIOD_DAYS) {
            v.add(new ProposalViolation("periodEndDate", "OUT_OF_RANGE", "공구 기간은 3 ~ 30일이에요."));
        }
        boolean changed = before == null || before.getPeriodType() != ProposalPeriodType.DATES
                || !start.equals(before.getPeriodStartDate()) || !end.equals(before.getPeriodEndDate())
                || (f.replyDays() != null && !f.replyDays().equals(before.getReplyDays()));
        if (changed && f.replyDays() != null) {
            LocalDate earliest = today.plusDays(f.replyDays() + LEAD_DAYS_AFTER_REPLY);
            if (start.isBefore(earliest)) {
                v.add(new ProposalViolation("periodStartDate", "TOO_EARLY",
                        "시작일은 회신 기한 7일 뒤(" + earliest + ")부터 고를 수 있어요."));
            }
        }
    }

    private static void length(List<ProposalViolation> v, String field, String value, int min, int max, boolean required) {
        if (value == null) {
            if (required) {
                v.add(new ProposalViolation(field, "REQUIRED", "입력해 주세요."));
            }
            return;
        }
        int len = value.codePointCount(0, value.length());
        if (len < min || len > max) {
            v.add(new ProposalViolation(field, "LENGTH", (min > 0 ? min + " ~ " : "") + max + "자까지 쓸 수 있어요."));
        }
    }

    private static void range(List<ProposalViolation> v, String field, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            v.add(new ProposalViolation(field, "OUT_OF_RANGE", min + " ~ " + max + "일 사이로 골라 주세요."));
        }
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    private static String trim(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }

    private static String trimKeepLines(String s) {
        return s == null ? null : trim(s.replace("\r\n", "\n"));
    }

    public static boolean rewardRateHasOneDecimal(BigDecimal rate) {
        return rate.stripTrailingZeros().scale() <= 1;
    }
}
