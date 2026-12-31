package showroomz.api.admin.metrics.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 그래프 막대 단위(AI-40 ①). */
@Getter
@RequiredArgsConstructor
public enum MetricsUnit {
    DAY("일별"),
    /** 월요일부터 — 기간의 처음과 끝에서 잘린 주는 잘린 만큼만. */
    WEEK("주별"),
    MONTH("월별"),
    /** 고른 기간이 한 주(직접 선택은 14일까지)일 때 비율 · 가끔 생기는 일 — 기간의 마지막 주까지 8주. */
    RECENT_WEEKS("최근 8주"),
    /** 첫날부터 더한 값(일별). */
    CUMULATIVE("누적");

    private final String label;
}
