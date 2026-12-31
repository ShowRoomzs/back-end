package showroomz.api.admin.metrics.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 거래액 · 주문 · 반품·교환율 표의 줄 기준(AI-40 ②). */
@Getter
@RequiredArgsConstructor
public enum MetricsTableBy {
    GROUP_BUY("공구별"),
    BRAND("브랜드별"),
    CREATOR("인플루언서별");

    private final String label;
}
