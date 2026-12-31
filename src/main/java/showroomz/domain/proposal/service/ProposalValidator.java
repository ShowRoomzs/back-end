package showroomz.domain.proposal.service;

import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.product.entity.Product;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.math.BigDecimal;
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
    public static final int PERIOD_TEXT_MAX = 30;
    public static final int BRAND_INTRO_MAX = 300;
    public static final int INTRODUCTION_MAX = 100;
    public static final int SAMPLE_FEE_MAX = 100_000_000;
    public static final int FIXED_FEE_MAX = 10_000_000;

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^[0-9][0-9-]{7,18}[0-9]$");

    /** 비고 연락처(3-2) — 전화 · 이메일 · 카카오톡 아이디 · URL. */
    private static final List<Pattern> NOTE_CONTACT = List.of(
            Pattern.compile("(?<![0-9])(?:[0-9][\\s-]?){8,10}[0-9](?![0-9])"),
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+\\.[A-Za-z0-9.-]+"),
            Pattern.compile("(카톡|카카오톡|카카오|kakao)\\s*(id|아이디|ID)?\\s*[:：]?\\s*[A-Za-z0-9_.-]{3,}", Pattern.CASE_INSENSITIVE),
            Pattern.compile("https?://|www\\.|[A-Za-z0-9-]+\\.(com|co\\.kr|kr|net|org|io|me|shop|store|link|ly)(?![A-Za-z])",
                    Pattern.CASE_INSENSITIVE));

    private ProposalValidator() {
    }

    /** 앞뒤 공백 정리 · 빈 문자열 → null · 한 줄 칸의 줄바꿈 → 공백. */
    public static ProposalForm normalize(ProposalForm f) {
        List<ProposalForm.Item> items = f.items() == null ? List.of() : f.items().stream()
                .map(i -> i == null ? null : new ProposalForm.Item(i.productId(), i.groupBuyPrice(), i.rewardRate(),
                        trimKeepLines(i.introduction())))
                .toList();
        return new ProposalForm(f.version(), trim(f.title()), f.replyDeadlineType(), f.replyDays(), trim(f.contactName()),
                trim(f.contactEmail()), trim(f.contactPhone()), f.contactPhoneVisible(), trimKeepLines(f.brandIntro()),
                trim(f.achievements()), items, f.priceNegotiable(), trim(f.consumerBenefit()), f.fixedFeeAmount(),
                f.periodText() == null ? null : trim(f.periodText().replaceAll("\\s+", " ")), f.periodNegotiable(), f.saleMethod(),
                f.sampleType(), trim(f.sampleComposition()), f.sampleFeeType(), f.sampleFee(), f.preparedQuantity(),
                trimKeepLines(f.note()));
    }

    /**
     * @param products            폼의 상품 id → 상품(없는 id 는 빠진다)
     * @param externalLinkAllowed 「공구 전용 링크로 판매」를 저장할 수 있는가 — 연락처 받기를 열기 전에는 새로 고를 수 없다(69 계획 Q7)
     */
    public static void validate(ProposalForm f, Long marketId, Map<Long, Product> products, boolean externalLinkAllowed) {
        List<ProposalViolation> v = new ArrayList<>();
        length(v, "title", f.title(), TITLE_MIN, TITLE_MAX, true);
        if (!f.isReplyUntilClosed() && (f.replyDays() == null || !REPLY_DAYS.contains(f.replyDays()))) {
            v.add(new ProposalViolation("replyDays", "INVALID", "회신 기한을 골라 주세요."));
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
        length(v, "brandIntro", f.brandIntro(), 0, BRAND_INTRO_MAX, false);
        length(v, "achievements", f.achievements(), 0, 60, false);
        length(v, "consumerBenefit", f.consumerBenefit(), 0, 60, false);
        validateItems(v, f.items(), marketId, products);
        if (f.fixedFeeAmount() != null && (f.fixedFeeAmount() < 0 || f.fixedFeeAmount() > FIXED_FEE_MAX)) {
            v.add(new ProposalViolation("fixedFeeAmount", "OUT_OF_RANGE", "고정 지급비는 0 ~ 1,000만 원이에요."));
        }
        if (f.periodText() == null) {
            v.add(new ProposalViolation("periodText", "REQUIRED", "희망 공구 기간을 적어 주세요."));
        }
        length(v, "periodText", f.periodText(), 0, PERIOD_TEXT_MAX, false);
        if (f.saleMethod() == null) {
            v.add(new ProposalViolation("saleMethod", "REQUIRED", "판매 방식을 골라 주세요."));
        } else if (f.saleMethod() == ProposalSaleMethod.EXTERNAL_LINK && !externalLinkAllowed) {
            v.add(new ProposalViolation("saleMethod", "NOT_AVAILABLE", "공구 전용 링크로 판매는 아직 고를 수 없어요."));
        }
        validateSample(v, f);
        if (f.preparedQuantity() != null && (f.preparedQuantity() < 1 || f.preparedQuantity() > 10_000_000)) {
            v.add(new ProposalViolation("preparedQuantity", "OUT_OF_RANGE", "준비 물량을 확인해 주세요."));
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
            length(v, prefix + ".introduction", item.introduction(), 0, INTRODUCTION_MAX, false);
        }
    }

    /** 샘플을 주지 않으면 구성 · 비용은 보지 않는다(저장도 하지 않는다). */
    private static void validateSample(List<ProposalViolation> v, ProposalForm f) {
        if (f.sampleType() == null) {
            v.add(new ProposalViolation("sampleType", "REQUIRED", "샘플 제공을 골라 주세요."));
            return;
        }
        if (f.sampleType() == ProposalSampleType.NONE) {
            return;
        }
        if (f.sampleType() == ProposalSampleType.AFTER_CONFIRM && f.saleMethod() == ProposalSaleMethod.EXTERNAL_LINK) {
            v.add(new ProposalViolation("sampleType", "NOT_ALLOWED", "공구 전용 링크로 판매하면 「계약 후」를 고를 수 없어요."));
        }
        length(v, "sampleComposition", f.sampleComposition(), 0, 40, false);
        Integer fee = SampleFeeType.feeToStore(f.sampleFeeType(), f.sampleFee());
        if (fee == null) {
            v.add(new ProposalViolation("sampleFee", "REQUIRED", "샘플 비용을 1원 이상 적어 주세요."));
        } else if (fee > SAMPLE_FEE_MAX) {
            v.add(new ProposalViolation("sampleFee", "OUT_OF_RANGE", "샘플 비용을 확인해 주세요."));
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
