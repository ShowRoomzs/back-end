package showroomz.api.seller.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.settlement.dto.SettlementFile;
import showroomz.api.seller.auth.service.SellerPasswordConfirmService;
import showroomz.api.seller.settlement.dto.SellerTaxReportDto;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.service.ResidentNumberDecryptor;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.TaxDocumentDownloadLog;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.repository.TaxDocumentDownloadLogRepository;
import showroomz.domain.settlement.service.SettlementStatementExcel;
import showroomz.domain.settlement.service.SettlementTableExcel;
import showroomz.domain.settlement.service.WithholdingRateSchedule;
import showroomz.domain.settlement.type.TaxDocumentDownloadKind;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 파트너센터 원천세 신고 자료(68 계획 3-3 · 요청서 AI-32 · 결정 7-40 · 파트너센터 13 W1 ~ W3) — 원천징수의무자는 브랜드다.
 *
 * <p>달 = 인플루언서에게 <b>실제로 지급된 날</b>(인플루언서 몫 지급 행의 완료 시각, 한국 날짜). 한 줄 = 정산 하나. 인원은 같은 인플루언서를
 * 한 번만 센다. 기한 = 다음 달 10일, 토 · 일 · 공휴일이면 다음 영업일. 화면 응답에는 실명 · 주민등록번호를 넣지 않고, <b>엑셀에만</b>
 * 본인인증 실명과 주민등록번호를 넣는다 — 엑셀은 비밀번호를 다시 확인한 토큰이 있어야 하고 받을 때마다 기록을 남긴다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerWithholdingReportService {

    /** 원천징수 업종코드 — 인적용역 기타 모집수당(결정 7-40). */
    public static final String INDUSTRY_CODE = "940306";
    private static final LocalDateTime EPOCH = LocalDateTime.of(2000, 1, 1, 0, 0);

    private final SellerSettlementAccessGuard accessGuard;
    private final SettlementRepository settlementRepository;
    private final SellerPasswordConfirmService passwordConfirm;
    private final ResidentNumberDecryptor residentNumbers;
    private final TaxDocumentDownloadLogRepository downloadLogs;
    private final SettlementTableExcel tableExcel;
    private final BusinessCalendar calendar;

    /** 원천징수한 달 목록 — 최신 달부터. */
    public List<SellerTaxReportDto.WithholdingMonth> months(String sellerEmail) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Map<YearMonth, List<Object[]>> byMonth = new LinkedHashMap<>();
        for (Object[] target : settlementRepository.findWithholdingTargetsForMarket(market.getId(), EPOCH,
                LocalDateTime.now().plusDays(1))) {
            byMonth.computeIfAbsent(YearMonth.from(KstDates.toKstDate((LocalDateTime) target[1])), m -> new ArrayList<>())
                    .add(target);
        }
        return byMonth.entrySet().stream()
                .sorted(Map.Entry.<YearMonth, List<Object[]>>comparingByKey().reversed())
                .map(e -> {
                    SellerTaxReportDto.WithholdingTotals totals = totals(e.getValue());
                    return new SellerTaxReportDto.WithholdingMonth(e.getKey().toString(), totals.peopleCount(),
                            totals.withholdingAmount(), dueDate(e.getKey()));
                }).toList();
    }

    /** 한 달의 자료(W1) — 그 달에 지급이 없으면 빈 줄 · 합계 0(W3 「자료 없음」은 화면이 rows 로 판단). */
    public SellerTaxReportDto.WithholdingReport report(String sellerEmail, YearMonth month) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        List<Object[]> targets = targets(market, month);
        List<SellerTaxReportDto.WithholdingRow> rows = targets.stream().map(t -> {
            Settlement s = (Settlement) t[0];
            return new SellerTaxReportDto.WithholdingRow(s.getId(), s.getSettlementNumber(),
                    s.getCreator().getShowroomName(), INDUSTRY_CODE, s.getContract().getTitle(),
                    KstDates.toKstDate((LocalDateTime) t[1]), s.getRewardAfterClawback(),
                    WithholdingRateSchedule.label(s.getWithholdingIncomeRate().add(s.getWithholdingLocalRate())),
                    s.getWithholdingIncomeRate(), s.getWithholdingLocalRate(), s.getWithholdingIncomeAmount(),
                    s.getWithholdingLocalAmount());
        }).toList();
        return new SellerTaxReportDto.WithholdingReport(month.toString(), dueDate(month), rows, totals(targets));
    }

    /** 엑셀(W2 뒤) — 비밀번호 확인 토큰 필수 · 본인인증 실명 · 주민등록번호 · 맨 아래 합계 줄 · 다운로드 기록. */
    @Transactional
    public SettlementFile excel(String sellerEmail, YearMonth month, String confirmToken, String ipAddress) {
        Seller seller = passwordConfirm.requireConfirmed(sellerEmail, confirmToken);
        Market market = accessGuard.resolveMarket(sellerEmail);
        List<Object[]> targets = targets(market, month);
        List<List<Object>> rows = new ArrayList<>();
        for (Object[] t : targets) {
            Settlement s = (Settlement) t[0];
            Creator creator = s.getCreator();
            String rrn = residentNumbers.forWithholdingReport(creator.getResidentRegistrationNumberEnc());
            rows.add(List.of(s.getSettlementNumber(), nullToEmpty(creator.getRealName()), formatRrn(rrn), INDUSTRY_CODE,
                    s.getContract().getTitle(), KstDates.toKstDate((LocalDateTime) t[1]).toString(),
                    s.getRewardAfterClawback(),
                    WithholdingRateSchedule.label(s.getWithholdingIncomeRate().add(s.getWithholdingLocalRate())),
                    s.getWithholdingIncomeAmount(), s.getWithholdingLocalAmount()));
        }
        SellerTaxReportDto.WithholdingTotals totals = totals(targets);
        downloadLogs.save(TaxDocumentDownloadLog.of(market.getId(), seller.getId(),
                TaxDocumentDownloadKind.WITHHOLDING_REPORT, month.toString(), ipAddress, LocalDateTime.now()));
        SettlementStatementExcel.File file = tableExcel.write("원천세신고자료_%s.xlsx".formatted(month),
                "%s 원천세".formatted(month),
                List.of("정산번호", "실명(본인인증)", "주민등록번호", "업종코드", "공구", "지급일", "리워드", "세율", "소득세", "지방소득세"),
                rows, List.of("합계", "인원 " + totals.peopleCount() + "명", "", "", "", "", totals.rewardAmount(), "",
                        totals.incomeTaxAmount(), totals.localTaxAmount()));
        return new SettlementFile(file.filename(), SettlementFile.XLSX, file.content());
    }

    /** 신고 · 납부 기한 — 지급한 다음 달 10일, 토 · 일 · 공휴일이면 다음 영업일. */
    public LocalDate dueDate(YearMonth paidMonth) {
        LocalDate due = paidMonth.plusMonths(1).atDay(10);
        while (!calendar.isBusinessDay(due)) {
            due = due.plusDays(1);
        }
        return due;
    }

    private List<Object[]> targets(Market market, YearMonth month) {
        return settlementRepository.findWithholdingTargetsForMarket(market.getId(),
                KstDates.startOfDay(month.atDay(1)), KstDates.startOfDay(month.plusMonths(1).atDay(1)));
    }

    static SellerTaxReportDto.WithholdingTotals totals(List<Object[]> targets) {
        Set<Long> people = new HashSet<>();
        long reward = 0;
        long income = 0;
        long local = 0;
        for (Object[] t : targets) {
            Settlement s = (Settlement) t[0];
            people.add(s.getCreatorId());
            reward += s.getRewardAfterClawback();
            income += s.getWithholdingIncomeAmount();
            local += s.getWithholdingLocalAmount();
        }
        return new SellerTaxReportDto.WithholdingTotals(people.size(), reward, income, local, income + local);
    }

    private static String formatRrn(String rrn) {
        if (rrn == null) {
            return "";
        }
        String digits = rrn.replaceAll("\\D", "");
        return digits.length() == 13 ? digits.substring(0, 6) + "-" + digits.substring(6) : digits;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
