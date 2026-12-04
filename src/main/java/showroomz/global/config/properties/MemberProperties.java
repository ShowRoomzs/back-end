package showroomz.global.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 회원 제재 정책값(§51 · §55 B-11 미정 항목) — 서비스에 {@code @Value} 로 흩지 않고 한 곳에 둔다(정합 계획서 R1-9 · {@link PostProperties}와
 * 같은 관례). 미확정 값의 기본은 「막지 않는 쪽」이다.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "member")
public class MemberProperties {

    private Sanction sanction = new Sanction();

    private CreatorSettlementPurge creatorSettlementPurge = new CreatorSettlementPurge();

    /** 인플루언서 정산 정보 보존 기간 경과 파기(2026-11-29 수정 요청 4 · 개인정보 처리방침 4장). */
    @Getter
    @Setter
    public static class CreatorSettlementPurge {
        /** 매일 04:20 배치 — 끄면 파기하지 않는다. */
        private boolean schedulerEnabled = true;
        /** 보존 기간(년) — 탈퇴 승인 시각 + N년이 지나면 파기한다. */
        private int retentionYears = 5;
    }

    @Getter
    @Setter
    public static class Sanction {
        /**
         * 인플루언서 정지 시 공구 게시물 등록(검토 요청)까지 막을지(§55 B-11) — ui-studio-13 rev.1 이 「등록 차단 · 작성 · 임시저장 허용」으로
         * 확정했다(1017 설계서 8-2). 끌 수 있게 플래그는 남긴다.
         */
        private boolean blockGroupBuyPost = true;

        /** 이의 신청 기한(브랜드 · 인플루언서) — 통지 + N영업일(1021 기-02 【잠정】 · 표시용 · 접수는 막지 않는다). */
        private int appealBusinessDays = 3;

        /**
         * 소비자 이의 신청 기한 — 통지받은 날부터 N일(달력일 · 첫날 불산입 → 통지일 + N일 23:59:59). 소비자 이용약관 제32조①
         * (2026-11-29 수정 요청 1). 표시용 · 접수는 막지 않는다.
         */
        private int userAppealDays = 7;

        /** 소명 검토 N영업일 — 운영자 처리 기한 · 표시만. 미정이면 null(1021 기-02 [정책값 미정]). */
        private Integer appealReviewBusinessDays;

        /** 정지 기간 종료 자동 해제 배치(매일 00:05 · 기동 시 1회). */
        private boolean autoReleaseEnabled = true;

        /**
         * 정지 중 탈퇴 신청을 받을지(1021 기-03 【잠정】 · 설계서 7-3 · 14-A · 55 계획서 S11) — 브랜드 · 인플루언서 · 소비자 공통. 끄면 정지 중
         * 신청이 409 이고 탈퇴 화면이 「신청 불가」다. 판정은 {@code SuspendedWithdrawalPolicy} 하나.
         */
        private boolean allowWithdrawalWhileSuspended = true;
    }
}
