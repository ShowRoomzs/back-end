package showroomz.api.admin.contract.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.entity.ContractItemOption;
import showroomz.domain.contract.type.SecondaryUsePeriodType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.entity.MarketSns;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.RewardCalculator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 계약서 생성본 HTML — 양식 v1.8(생성규격 v1.8 §4 치환 변수 · §5 분기 2종). 템플릿은 {@code templates/contracts/draft.html}.
 * 계약의 지연 로딩 값(상품 · 옵션 · 판매자 · 마켓 SNS)을 읽으므로 트랜잭션 안에서 부른다({@link ContractDraftGenerator#prepare}).
 */
@Component
@RequiredArgsConstructor
public class ContractPdfTemplate {
    /** 양식 버전 — 생성본({@code contract_document.template_version})에 남고, 검토 대기 건의 옛 캐시를 무효화한다. 양식을 바꾸면 올린다. */
    public static final String VERSION = "v1.8";
    /** 계약서에 남으면 안 되는 작업용 글자(생성규격 v1.8 · AG-14 ④) — 하나라도 있으면 만들지 않는다. */
    private static final List<String> WORKING_MARKS = List.of("[미확정", "[미입력", "자문대기");
    private static final String SCOPE_IN_NOTE = "제28조 비고에 적은 대로";
    private static final String UNDECIDED = "따로 정하지 않음";
    private static final String DASH = "—";
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("yyyy년 MM월 dd일 HH:mm");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");

    /** 치환 값을 감싸는 표시 — 문안에 나오지 않는 글자(사용자 정의 영역)라 값과 섞이지 않는다. */
    private static final char KEY_OPEN = '\uE000';
    private static final char KEY_CLOSE = '\uE001';
    private static final char VALUE_CLOSE = '\uE002';
    private static final Pattern MARKS = Pattern.compile("[\uE000-\uE002]");
    private static final Pattern KEY = Pattern.compile("\uE000([^\uE001]*)\uE001");

    private final TemplateEngine templates;

    /**
     * 같은 글 두 벌(68 계획 · AG-25).
     *
     * @param html   PDF 로 만드는 글
     * @param marked 치환한 값마다 {@code <span data-k="변수 이름">}으로 감싼 글 — 상품 값은 상품 순서를({@code 리워드율0}), 옵션 값은 상품과
     *               옵션 순서를({@code 옵션명0_1}) 이름 뒤에 붙인다
     */
    public record Rendered(String html, String marked) {}

    public String render(Contract c) {
        return renderBoth(c).html();
    }

    public Rendered renderBoth(Contract c) {
        requireComplete(c);
        Map<String, String> values = new HashMap<>();
        var seller = c.getMarket().getSeller();
        var creator = c.getCreator();
        boolean business = creator.getBusinessType() == CreatorBusinessType.BUSINESS;
        boolean hasFixedFee = c.hasFixedFee();
        boolean secondary = Boolean.TRUE.equals(c.getSecondaryUseAllowed());
        put(values, "계약번호", c.getContractNumber());
        put(values, "제출본일시", format(c.getReviewRequestedAt(), LONG));
        put(values, "브랜드_상호", seller.getCompanyName());
        put(values, "브랜드_대표자", seller.getRepresentativeName());
        put(values, "브랜드_사업자등록번호", seller.getBusinessRegistrationNumber());
        put(values, "브랜드_주소", (text(seller.getBusinessAddress()) + " " + text(seller.getDetailAddress())).trim());
        put(values, "브랜드_SNS", brandSns(c.getMarket()));
        put(values, "브랜드_담당자명", seller.getName());
        put(values, "브랜드_연락처", seller.getPhoneNumber());
        put(values, "브랜드_이메일", seller.getEmail());
        put(values, "인플루언서_성명", creator.getRealName());
        put(values, "인플루언서_활동명", creator.getShowroomName());
        put(values, "인플루언서_사업자등록번호", business ? creator.getBusinessRegistrationNumber() : "해당 없음 (개인)");
        put(values, "인플루언서_인스타그램", instagram(creator.getAccountId(), creator.getInstagramUrl()));
        put(values, "인플루언서_연락처", creator.getPhoneNumber());
        put(values, "인플루언서_이메일", creator.getBusinessEmail());
        put(values, "공구명", c.getTitle());
        put(values, "공구_시작일시", format(c.getGroupBuyStartAt(), LONG));
        put(values, "공구_종료일시", format(c.getGroupBuyEndAt(), LONG));
        put(values, "공구_시작일시_짧게", format(c.getGroupBuyStartAt(), SHORT));
        put(values, "공구_종료일시_짧게", format(c.getGroupBuyEndAt(), SHORT));
        // §5-1 — 0원이면 제7조는 그대로 두고 금액 「없음」(템플릿) · 지급 기준일 「해당 없음」.
        put(values, "고정지급비_금액", number(c.getFixedFeeAmount()));
        put(values, "고정지급비_금액_한글", koreanAmount(c.getFixedFeeAmount() == null ? 0 : c.getFixedFeeAmount()));
        put(values, "고정지급비_지급시점", !hasFixedFee ? "해당 없음"
                : c.getFixedFeeTrigger().getPrintText());
        put(values, "게시_피드수", number(c.getContentFeedCount()));
        put(values, "게시_릴스수", number(c.getContentReelsCount()));
        put(values, "게시_스토리수", number(c.getContentStoryCount()));
        put(values, "게시완료기한", c.getContentDueDate() == null ? "" : c.getContentDueDate().format(DateTimeFormatter.ofPattern("yyyy년 MM월 dd일")));
        put(values, "게시유지기간", c.getPostRetentionDays() + "일");
        put(values, "브랜드사전검수", Boolean.TRUE.equals(c.getBrandPreReview()) ? "있음" : "없음");
        put(values, "샘플제공", Boolean.TRUE.equals(c.getSampleProvided()) ? "제공" : "제공 안 함");
        put(values, "샘플구성", !Boolean.TRUE.equals(c.getSampleProvided()) ? DASH : orUndecided(c.getSampleComposition()));
        put(values, "샘플비용", sampleFee(c));
        put(values, "2차활용권", secondary ? "허용" : "불허");
        put(values, "2차활용기간", !secondary ? DASH
                : c.getSecondaryUsePeriodType() == SecondaryUsePeriodType.FIXED ? c.getSecondaryUseMonths() + "개월" : "무기한");
        // 범위 입력칸은 없다 — 비고에 적은 내용을 가리킨다(생성규격 §4-4).
        boolean hasNote = c.getNote() != null && !c.getNote().isBlank();
        put(values, "2차활용범위", !secondary ? DASH : hasNote ? SCOPE_IN_NOTE : UNDECIDED);
        put(values, "비고", hasNote ? c.getNote() : "없음");
        Context context = new Context(Locale.KOREAN);
        context.setVariable("values", values);
        List<Map<String, Object>> items = new ArrayList<>();
        for (ContractItem contractItem : c.getItems()) items.add(item(contractItem, items.size()));
        context.setVariable("items", items);
        context.setVariable("hasFixedFee", hasFixedFee);
        String marked = templates.process("contracts/draft", context);
        String html = MARKS.matcher(KEY.matcher(marked).replaceAll("")).replaceAll("");
        if (WORKING_MARKS.stream().anyMatch(html::contains)) {
            throw new BusinessException(ErrorCode.CONTRACT_PDF_INCOMPLETE);
        }
        return new Rendered(html, KEY.matcher(marked).replaceAll("<span data-k=\"$1\">")
                .replace(String.valueOf(VALUE_CLOSE), "</span>"));
    }

    /** 제12조 「비용」(결정 7-111) — 「무료」 · 「30,000원」 · 제공 안 함이면 「—」. 값이 없는 예전 계약은 무료다. */
    private static String sampleFee(Contract c) {
        if (!Boolean.TRUE.equals(c.getSampleProvided())) {
            return DASH;
        }
        return c.getSampleFee() == null || c.getSampleFee() == 0 ? "무료" : number(c.getSampleFee()) + "원";
    }

    /** 새 칸이 생기기 전에 제출된 계약은 값이 비어 있다 — 빈칸이 찍힌 계약서가 서명으로 나가지 않게 만들지 않고 알린다. */
    private static void requireComplete(Contract c) {
        List<String> missing = new ArrayList<>();
        if (c.hasFixedFee() && c.getFixedFeeTrigger() == null) {
            missing.add("고정 지급비 지급 시점");
        }
        if (c.getPostRetentionDays() == null) {
            missing.add("게시 유지 기간");
        }
        if (c.getSampleProvided() == null) {
            missing.add("샘플 제공");
        }
        if (!missing.isEmpty()) {
            throw new BusinessException(ErrorCode.CONTRACT_PDF_INCOMPLETE,
                    "계약서에 비어 있는 칸이 있어 만들 수 없습니다: " + String.join(", ", missing) + ". 반려한 뒤 다시 제출받아 주세요.");
        }
    }

    /**
     * 제5조 — 상품 열(상품명 · 정가 · 공구가 · 리워드율)은 옵션 행 수만큼 rowspan, 옵션마다 1개당 리워드 · 옵션명(+추가금) · 최소 물량.
     * 1개당 리워드 = ⌊(공구가 + 옵션 추가금) × 리워드율⌋(생성규격 §4-3 · ⓒ) — 정산의 주문 단가 계산과 같은 값.
     * 옵션 행이 없는 옛 행도 상품 줄이 빠지지 않게 빈 옵션 한 줄을 둔다.
     */
    private Map<String, Object> item(ContractItem i, int index) {
        List<Map<String, String>> options = new ArrayList<>();
        for (ContractItemOption option : i.getOptions()) options.add(option(option, index + "_" + options.size()));
        if (options.isEmpty()) {
            Map<String, String> blank = new HashMap<>();
            put(blank, "옵션명", index + "_0", "단품");
            put(blank, "개당리워드", index + "_0", number(RewardCalculator.calcUnitReward(i.getGroupBuyPrice(), i.getRewardRate())));
            put(blank, "최소물량", index + "_0", number(i.getMinQuantity()));
            options.add(blank);
        }
        return Map.of("상품명", mark("상품명" + index, i.getProductName()), "정가", mark("정가" + index, number(i.getRegularPrice())),
                "공구가", mark("공구가" + index, number(i.getGroupBuyPrice())), "리워드율", mark("리워드율" + index, rate(i.getRewardRate())),
                "옵션", options, "행수", options.size());
    }

    private Map<String, String> option(ContractItemOption option, String index) {
        Map<String, String> row = new HashMap<>();
        put(row, "옵션명", index, optionName(option));
        Integer extra = option.optionExtraPrice();
        // 0원이면 생략(생성규격 §4-3). 음수(옵션 정가가 상품 정가보다 낮음)는 부호를 붙여 그대로 보인다.
        if (extra != null && extra != 0) {
            put(row, "옵션추가금", index, (extra > 0 ? "+" : "−") + number(Math.abs(extra)));
        }
        put(row, "개당리워드", index, number(option.unitReward()));
        put(row, "최소물량", index, number(option.getMinQuantity()));
        return row;
    }

    /** 옵션 없는 상품은 variant 이름이 없다 — 단일 상품이라는 뜻으로 「단품」을 쓴다. */
    private String optionName(ContractItemOption option) {
        return option.getVariantName() == null || option.getVariantName().isBlank() ? "단품" : option.getVariantName();
    }

    /**
     * 브랜드 SNS(생성규격 §4-2) — 인스타그램을 먼저, 없으면 등록한 첫 채널. 인스타그램 주소는 「@아이디」로 줄인다. 없으면 「—」.
     */
    static String brandSns(Market market) {
        List<MarketSns> links = market.getSnsLinks() == null ? List.of() : market.getSnsLinks();
        return links.stream().filter(l -> l.getSnsUrl() != null && !l.getSnsUrl().isBlank())
                .min(Comparator.comparing((MarketSns l) -> l.getSnsType() == SnsType.INSTAGRAM ? 0 : 1))
                .map(l -> l.getSnsType() == SnsType.INSTAGRAM ? instagram(null, l.getSnsUrl()) : l.getSnsUrl().trim())
                .orElse(DASH);
    }

    /** 「@아이디」 — 계정 아이디가 있으면 그것, 없으면 인스타그램 주소의 첫 경로. 둘 다 못 읽으면 주소 그대로. */
    static String instagram(String accountId, String url) {
        if (accountId != null && !accountId.isBlank()) {
            return "@" + accountId.trim().replaceFirst("^@+", "");
        }
        if (url == null || url.isBlank()) {
            return DASH;
        }
        Matcher m = INSTAGRAM_PATH.matcher(url.trim());
        return m.find() ? "@" + m.group(1) : url.trim();
    }

    private static final Pattern INSTAGRAM_PATH = Pattern.compile("instagram\\.com/@?([A-Za-z0-9._]+)", Pattern.CASE_INSENSITIVE);

    private static String orUndecided(String value) { return value == null || value.isBlank() ? UNDECIDED : value.trim(); }
    private static void put(Map<String, String> values, String key, Object value) { values.put(key, mark(key, value)); }
    private static void put(Map<String, String> row, String key, String index, Object value) { row.put(key, mark(key + index, value)); }
    /** 값 앞뒤에 변수 이름 표시를 붙인다 — 값에 같은 글자가 있으면 지운다. */
    private static String mark(String key, Object value) {
        return KEY_OPEN + key + KEY_CLOSE + MARKS.matcher(text(value)).replaceAll("") + VALUE_CLOSE;
    }
    private static String text(Object value) { return value == null ? "" : value.toString(); }
    private static String number(Number value) { return value == null ? "0" : NumberFormat.getIntegerInstance(Locale.KOREA).format(value); }
    /** 리워드율 — 소수 1자리(「12.0」). */
    private static String rate(BigDecimal value) { return value == null ? "" : value.setScale(1, RoundingMode.HALF_UP).toPlainString(); }
    /** 저장 시각은 서버 벽시계(운영 UTC)다 — 서명하는 문서라 한국 시각으로 바꿔 찍는다. */
    private static String format(LocalDateTime time, DateTimeFormatter pattern) { return time == null ? "" : KstDates.toKst(time).format(pattern); }

    static String koreanAmount(long amount) {
        if (amount == 0) return "영";
        String[] digits = {"", "일", "이", "삼", "사", "오", "육", "칠", "팔", "구"};
        String[] units = {"", "십", "백", "천"};
        String[] groups = {"", "만", "억", "조", "경"};
        StringBuilder result = new StringBuilder();
        for (int group = 0; amount > 0; group++, amount /= 10000) {
            int part = (int) (amount % 10000);
            if (part == 0) continue;
            StringBuilder text = new StringBuilder();
            for (int pos = 0; part > 0; pos++, part /= 10) if (part % 10 != 0) text.insert(0, digits[part % 10] + units[pos]);
            result.insert(0, text + groups[group]);
        }
        return result.toString();
    }
}
