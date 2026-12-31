package showroomz.domain.groupbuy.type;

import lombok.Getter;

import java.util.EnumSet;
import java.util.Set;

/**
 * 어드민 목록 탭(32 설계 2-2 · 뒤의 셋은 68 계획 AG-27 첫 화면의 글자 줄). 파트너·스튜디오와 구성이 달라 따로 둔다.
 *
 * <p>{@link #ACTION_REQUIRED}는 상태 탭이 아니라 <b>술어 탭</b>이다 — 상태 집합은 전체이고 조치 큐 판정식이 거른다.
 * {@link #ENDED}와 {@link #SETTLED}를 가른다 — 정산 지연 감시는 종료 탭에서 본다(§32-6).
 */
@Getter
public enum AdminGroupBuyTab {

    ALL(EnumSet.allOf(GroupBuyStatus.class)),
    ACTION_REQUIRED(EnumSet.allOf(GroupBuyStatus.class)),
    PREPARING(EnumSet.of(GroupBuyStatus.PREPARING)),
    READY(EnumSet.of(GroupBuyStatus.READY)),
    /** 중단 예정은 진행중 탭에 배지로만 들어간다(§29-2). */
    IN_PROGRESS(EnumSet.of(GroupBuyStatus.IN_PROGRESS, GroupBuyStatus.SUSPENSION_SCHEDULED)),
    ENDED(EnumSet.of(GroupBuyStatus.ENDED)),
    SETTLED(EnumSet.of(GroupBuyStatus.SETTLED)),
    SUSPENDED(EnumSet.of(GroupBuyStatus.SUSPENDED, GroupBuyStatus.TERMINATED)),
    /** 첫 화면 글자 줄(68 계획 · AG-27) — 시작 전 = 준비 중 · 준비 완료 */
    BEFORE_OPEN(EnumSet.of(GroupBuyStatus.PREPARING, GroupBuyStatus.READY)),
    /** 첫 화면 글자 줄 — 판매 중 = 판매 중 · 중단 예정 */
    SELLING(EnumSet.of(GroupBuyStatus.IN_PROGRESS, GroupBuyStatus.SUSPENSION_SCHEDULED)),
    /** 첫 화면 글자 줄 — 종료 = 종료 · 정산 완료 · 중단 · 해지(판매가 끝난 공구 모두) */
    FINISHED(EnumSet.of(GroupBuyStatus.ENDED, GroupBuyStatus.SETTLED, GroupBuyStatus.SUSPENDED, GroupBuyStatus.TERMINATED));

    private final Set<GroupBuyStatus> statuses;

    AdminGroupBuyTab(Set<GroupBuyStatus> statuses) {
        this.statuses = statuses;
    }

    public boolean isActionRequiredOnly() {
        return this == ACTION_REQUIRED;
    }
}
