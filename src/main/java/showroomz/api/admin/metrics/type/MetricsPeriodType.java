package showroomz.api.admin.metrics.type;

/** 운영 지표 기간 단위(AI-39 ②) — 기준 날짜가 든 주 · 월 · 분기 · 연, 또는 직접 고른 from ~ to. */
public enum MetricsPeriodType {
    /** 월요일 ~ 일요일. */
    WEEK,
    /** 기본 — 어제가 든 달. */
    MONTH,
    QUARTER,
    YEAR,
    /** from ~ to(최대 1년). */
    CUSTOM
}
