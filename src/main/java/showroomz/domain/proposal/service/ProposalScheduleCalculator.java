package showroomz.domain.proposal.service;

import showroomz.domain.proposal.type.ProposalPostTiming;
import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.domain.proposal.type.ProposalTeaserStory;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 진행 일정(61 설계서 3-3) — 사본에는 간격만 있고, 회신 줄은 건의 기한을 끼운다. 공구 기간이 DATES 일 때만 날짜가 나오고 DAYS 면 간격 문구.
 */
public final class ProposalScheduleCalculator {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    private ProposalScheduleCalculator() {
    }

    public record Row(String label, String when, String note) {
    }

    /**
     * @param replyDeadline 건의 회신 기한 — 없으면(공용 링크 · 미리보기) 「받은 날부터 N일」
     */
    public static List<Row> rows(ProposalSnapshotContent c, LocalDateTime replyDeadline) {
        List<Row> rows = new ArrayList<>();
        ProposalSnapshotContent.Schedule s = c.schedule();
        ProposalSnapshotContent.Conditions cond = c.conditions();
        ProposalSnapshotContent.Period p = cond == null ? null : cond.period();
        LocalDate start = p != null && "DATES".equals(p.type()) ? p.start() : null;
        LocalDate end = p != null && "DATES".equals(p.type()) ? p.end() : null;

        rows.add(new Row("제안 검토 · 회신", replyDeadline != null ? KstDates.toKstDate(replyDeadline).format(MD) + "까지"
                : c.replyDays() == null ? "협의" : "받은 날부터 " + c.replyDays() + "일", ""));

        ProposalSampleType sample = sampleType(cond);
        if (sample != null && sample != ProposalSampleType.NONE) {
            int offset = s == null || s.sampleOffsetDays() == null ? ProposalSnapshotFactory.DEFAULT_SAMPLE_OFFSET_DAYS : s.sampleOffsetDays();
            String composition = cond.sample().composition();
            rows.add(new Row("샘플 발송", (sample == ProposalSampleType.ADVANCE ? "회신 뒤 " : "계약 뒤 ") + offset + "일 안",
                    composition == null ? "" : composition));
        }
        boolean preReview = c.content() != null && Boolean.TRUE.equals(c.content().preReview());
        if (preReview) {
            int before = s == null || s.draftDaysBefore() == null ? ProposalSnapshotFactory.DEFAULT_DRAFT_DAYS_BEFORE : s.draftDaysBefore();
            rows.add(new Row("콘텐츠 초안 공유", beforeOpen(start, before), "올리기 전에 보내 주세요"));
        }
        int contractBefore = s == null || s.contractDaysBefore() == null ? ProposalSnapshotFactory.DEFAULT_CONTRACT_DAYS_BEFORE
                : s.contractDaysBefore();
        rows.add(new Row("계약", beforeOpen(start, contractBefore), "전자 서명"));
        rows.add(new Row("콘텐츠 게시", posting(c.content(), start), teaser(c.content(), start)));
        if (p != null) {
            String when = start != null && end != null ? start.format(MD) + " ~ " + end.format(MD) : "날짜는 협의";
            Integer days = start != null && end != null ? (int) (end.toEpochDay() - start.toEpochDay() + 1) : p.days();
            rows.add(new Row("공구 오픈 ~ 마감", when, days == null ? "" : days + "일"));
        }
        rows.add(new Row("리워드 지급", "공구 마감 뒤", "정산이 확정되면 지급"));
        return rows;
    }

    private static String beforeOpen(LocalDate start, int days) {
        return start != null ? start.minusDays(days).format(MD) + "까지" : "오픈 " + days + "일 전까지";
    }

    private static String posting(ProposalSnapshotContent.Content content, LocalDate start) {
        ProposalPostTiming timing = content == null ? null : enumOf(ProposalPostTiming.class, content.postTiming());
        if (timing == null) {
            return "협의";
        }
        return switch (timing) {
            case OPEN_DAY -> start != null ? start.format(MD) + " 오픈 당일" : "오픈 당일";
            case DAY_BEFORE -> start != null ? start.minusDays(1).format(MD) + " 오픈 하루 전" : "오픈 하루 전";
            case FREE -> "공구 기간 안에";
        };
    }

    private static String teaser(ProposalSnapshotContent.Content content, LocalDate start) {
        ProposalTeaserStory teaser = content == null ? null : enumOf(ProposalTeaserStory.class, content.teaserStory());
        if (teaser == null || teaser == ProposalTeaserStory.NONE) {
            return "";
        }
        int days = teaser == ProposalTeaserStory.TWO_DAYS_BEFORE ? 2 : 1;
        return start != null ? "예고 스토리 " + start.minusDays(days).format(MD) : "예고 스토리 " + teaser.getLabel();
    }

    static ProposalSampleType sampleType(ProposalSnapshotContent.Conditions cond) {
        return cond == null || cond.sample() == null ? null : enumOf(ProposalSampleType.class, cond.sample().type());
    }

    static <E extends Enum<E>> E enumOf(Class<E> type, String name) {
        if (name == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
