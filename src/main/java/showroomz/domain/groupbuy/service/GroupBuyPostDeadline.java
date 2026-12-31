package showroomz.domain.groupbuy.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.config.properties.GroupBuyProperties;
import showroomz.global.utils.KstDates;

/**
 * 공구 게시물 등록 마감일(31 설계 4-4 · 1226 AK-7) — 승인이 시작일 전날까지 나야 하므로, 제출 뒤 심사 영업일 안에 끝나는 가장 늦은 제출일이다.
 * 공구 상세 · 홈 할 일 · 홈 달력이 같은 값을 쓴다.
 */
@Component
@RequiredArgsConstructor
public class GroupBuyPostDeadline {

    private final BusinessCalendar businessCalendar;
    private final GroupBuyProperties properties;

    public LocalDate dateOf(GroupBuy groupBuy) {
        return businessCalendar.latestStartToFinishBefore(KstDates.toKstDate(groupBuy.getStartAt()),
                properties.getOpenReview().getSlaBusinessDays());
    }

    /** 그날 23:59:59 — 지나면 더는 할 일이 아니다. */
    public LocalDateTime dueAt(GroupBuy groupBuy) {
        return KstDates.endOfDay(dateOf(groupBuy));
    }
}
