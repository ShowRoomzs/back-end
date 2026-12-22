package showroomz.global.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 주문·결제 운영값(결제 계획서 6-2). 잠정값(취소 수렴 간격·상한 — 9-1 ⑪)은 스테이징 관측 뒤 조정한다.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "order")
public class OrderProperties {

    /** 미결제 주문 만료 — 생성 + N분. 공구 재고는 유한하고 마감이 있다(0절). */
    private int paymentTimeoutMinutes = 30;

    /** 만료 스케줄러(1분 주기) 가동 여부. 통합 테스트는 끄고 서비스를 직접 부른다. */
    private boolean expirationSchedulerEnabled = true;

    /** 포트원 PENDING(승인 진행 중)이면 만료를 N분씩 미룬다(4-4). */
    private int expiryDeferralMinutes = 5;

    /** 미루기 상한 — 넘으면 만료하고 2-3 ③(뒤늦은 결제 자동 취소)에 맡긴다. */
    private int expiryMaxDeferrals = 3;

    /** 만료 전 포트원 조회 통신 실패 상한 — 도달하면 조회 없이 만료한다. */
    private int expiryMaxCheckFailures = 3;

    /** 취소 수렴 첫 재시도 간격 — 2·4·8·16·32분(4-4 둘째 단계). */
    private int cancelRetryBaseMinutes = 2;

    /** 취소 수렴 재시도 상한 — 도달 시 CANCEL_FAILED(운영자 처리). */
    private int cancelRetryMaxAttempts = 5;

    /** 일일 대사 05:00 KST(4-8). */
    private boolean reconciliationEnabled = true;

    /** 운영 지표 10분 주기(4-8). */
    private boolean healthCheckEnabled = true;

    /** 포트원 customer 블록에 이메일을 실을지 — 개인정보 제3자 제공 범위(9-1 ②) 법무 결과에 따라 끈다. */
    private boolean customerEmailEnabled = true;

    // ------------------------------------------------------------------ 파트너센터 주문 관리(34 설계서)

    /** 구매확정 — 배송완료 + N일 자동(약관 제19조①). 약관 개정은 배포 없이 따라간다. */
    private int purchaseConfirmDays = 7;

    /**
     * 배송완료 미확인 자동 구매확정 — 송장 등록(발송) + N일(대표 결정 2026-11-10). 배송완료가 끝내 확인되지 않은 배송중 하위주문을
     * 확정한다. 추적이 꺼져 있거나(Noop) 추적이 멈춘 건이 대상이다 — 소비자가 추적 정지 선택(재발송 · 환불)을 했으면 제외한다.
     */
    private int purchaseConfirmUndeliveredDays = 28;

    /** 구매확정 배치(매시) 가동 여부. */
    private boolean purchaseConfirmSchedulerEnabled = true;

    /** 목록 조회 기간 상한(§34-2) — 초과 조회 불가. */
    private int searchRangeMaxDays = 365;

    /** 송장 엑셀 일괄 업로드 행 상한(§34-5). */
    private int shipmentUploadMaxRows = 1000;

    /** 목록 페이지 크기 상한 — 시안은 20건 고정(시안 정정 #22). 넘으면 400. */
    private int listPageSizeMax = 100;

    // ------------------------------------------------------------------ 소비자 앱 주문 내역(C10 설계서)

    /** 주문 내역 조회 범위 — 최근 N개월. 그 이전 주문의 조회 방식은 시안 미결(U7)이라 상수로 박지 않는다. */
    private int userListMonths = 6;

    /** 앱 주문 내역 페이지 크기 상한 — 넘으면 400. */
    private int userListPageSizeMax = 50;

    /** 도착 예정 — 집화일 + N배송일(일요일·공휴일 제외). 택배사별 실측 평균이 쌓이기 전의 기본값. */
    private int arrivalDefaultDays = 3;

    /** 택배사별 소요일 평균의 표본 범위 — 최근 N일의 배송완료. */
    private int arrivalStatsWindowDays = 90;

    /** 이 건수 미만인 택배사는 평균으로 보정하지 않고 기본값을 쓴다. */
    private int arrivalStatsMinSamples = 30;

    /** 평균 재집계 주기(시간). */
    private int arrivalStatsRefreshHours = 6;

    /** 발주서 1회 대상 하위주문 상한 — 넘으면 조용히 자르지 않고 400 으로 나눠 받게 한다. */
    private int purchaseOrderMaxGroups = 2000;

    // ------------------------------------------------------------------ 환불 집행(1009 기획 수정본 2-4)

    /** 환불 재시도 배치(10분) — 커밋 뒤 집행을 놓친 대기 건 · 실패 건 재시도 · 결과 미확인 건 정리. */
    private boolean refundRetrySchedulerEnabled = true;

    /** PG 자동 환불의 자동 시도 상한 — 넘으면 어드민 환불 관리 「실패」 탭에서 운영자가 재시도한다(시안 1회 재시도). */
    private int refundAutoMaxAttempts = 2;

    /** 결과 미확인으로 집행 중에 머문 건을 포트원 조회로 정리하기까지의 대기(분). */
    private int refundStaleMinutes = 30;

    // ------------------------------------------------------------------ 취소 요청(1009 기획 수정본 3절)

    /**
     * 취소 요청 응답 기한 — 요청 + N영업일. 자동 승인은 없다(대표 결정 2026-11-10) — 지나면 어드민 예외 관리 처리 지연에 올라오고,
     * 운영자가 브랜드에 확인한 뒤 취소(승인)한다.
     */
    private int cancelRequestRespondBusinessDays = 2;

    // ------------------------------------------------------------------ 처리 지연 자동 알림(1009 기획 수정본 8-4)

    private boolean overdueNoticeSchedulerEnabled = true;

    /** 자동 알림 N회 무응답이면 어드민 대행(송장 대행 · 직권 취소)이 열린다 — 근거 대기(시안 3회). */
    private int actOnBehalfNoticeThreshold = 3;

    // ------------------------------------------------------------------ 어드민 예외 관리(06d · 40 설계서 1-4)

    private ExceptionMonitor exception = new ExceptionMonitor();

    /** {@code order.exception.*} — 근거 대기 값이라 전부 설정값이다. 확정되면 yml 한 줄이다. */
    @Getter
    @Setter
    public static class ExceptionMonitor {

        /** 재발송 지연 — 검수 통과 · 재발송비 결제 + N영업일(§40-4 A-4 · 근거 대기). 자동 알림은 없다. */
        private int reshipDueBusinessDays = 2;

        /** 회수 송장 미조회 — 소비자 입력 송장도 집화 확인과 같은 N시간. */
        private int collectionUnscannedHours = 24;

        /** 사이드바 배지 범위 — ALL(처리 지연 + 배송 예외 · 시안 7) · DELAY(처리 지연만). §40-4 B-5 확정 대기. */
        private String badgeScope = "ALL";

        /** 원천 조회 상한(유형별) — 예외는 작은 집합이다. 닿으면 배치 장애 신호라 경고 로그를 남긴다(40 설계서 0-3). */
        private int fetchLimit = 1000;

        /**
         * 추적 정지 종결(41 보고 3번 · 권고 3) — 마지막 추적(없으면 발송)으로부터 N일이 지나면 운영자가 분실 · 배송완료를 판정할 수
         * 있다(조건 · 자동 처리 없음). §34-13 #4 의 +28일 폴백 값 · 법무 확정 대기.
         */
        private int stalledResolveDays = 28;
    }

    // ------------------------------------------------------------------ 반품·교환(35 설계서 · 앱 클레임 설계서)

    private Claim claim = new Claim();

    /** {@code order.claim.*} — 기한·횟수는 약관·기획 미결이 많아 전부 설정값이다. 이미 발급된 기한은 소급해 움직이지 않는다. */
    @Getter
    @Setter
    public static class Claim {

        /**
         * 반품 배송비(편도) — 플랫폼 고정 금액(요청 W-1 · 기준서 8-5). 주문 결제 때 주문에 복사하므로 바꾸면 그 뒤 결제분부터 적용된다.
         * {@code ClaimFeePolicy}만 읽는다 — 브랜드 · 카테고리별 값이 생기면 그 한 곳에서 고른다.
         */
        private int returnDeliveryFee = 3000;

        /** 교환 배송비(왕복) — 플랫폼 고정 금액. 반품 배송비보다 작을 수 없다(차액이 재발송 편도다). */
        private int exchangeDeliveryFee = 6000;

        /** 기한 ① 회수 대기 방치 — 신청 + N영업일. 지나면 파트너센터에 「지연」으로 보인다(자동 취소와 다른 기한). */
        private int collectDueBusinessDays = 2;

        /**
         * 기한 ② 검수 — <b>반품을 돌려받은 날(회수 배송완료)</b> + N영업일(대표 결정 2026-11-10). 추적상 도착이 없으면(추적 꺼짐)
         * 입고 확인 시각이 기산점이다. 반품은 기한 안에 판정이 없으면 자동 승인되고 PG 가 즉시 환불한다.
         */
        private int inspectDueBusinessDays = 2;

        /** 검수 승인 후 PG 환불 기한 — N영업일(대표 결정 2026-11-10 · 총 3영업일). 환불 큐는 승인 즉시 PG 자동 집행한다(표시값). */
        private int refundDueBusinessDays = 1;

        /** 반품 검수 기한 경과 자동 승인 배치(매시) 가동 여부. */
        private boolean inspectAutoApproveSchedulerEnabled = true;

        /** 회수 송장 등록 기한 — 접수 + N일의 끝. 지나면 요청이 자동 취소된다. 송장 수정 기한도 같다. */
        private int invoiceDueDays = 7;

        /** 반려 상품 재발송비 결제 기한 — 판정 종료 + N일. 지나면 미결제 고지가 시작된다. */
        private int reshipPayDueDays = 14;

        /** 교환 재발송비 결제 대기 — N분 안에 결제되지 않으면 요청 초안을 지운다. */
        private int paymentPendingMinutes = 30;

        /** 보관 기한이 생기는 최소 고지 횟수. */
        private int storageRequiredNotices = 2;

        /** 보관 기간 — 최종 고지일 + N개월. */
        private int storageMonths = 3;

        /**
         * 미결제 고지 간격 — 직전 고지 + N일이 지나면 다음 회차를 보낸다(12-03_1 수정요청 C). 1회차는 결제 기한이 지난 뒤 첫 배치에서 나가고,
         * {@link #storageRequiredNotices}회를 채우면 멈춘다(보관 기한이 더 밀리지 않게).
         */
        private int storageNoticeIntervalDays = 7;

        /** 반려 상품 재발송비 미결제 고지 배치(매일 10시) 가동 여부. */
        private boolean storageNoticeSchedulerEnabled = true;

        /** 소비자 상세 내용 글자 수 상한. */
        private int detailMaxLength = 250;

        /** 소비자 첨부 사진 상한. */
        private int photoMax = 10;

        /** 검수 거절 증빙 사진 상한. */
        private int evidenceMax = 5;

        /** 추적상 도착 전에도 입고 확인을 받을지 — 택배 추적이 꺼져 있는 동안의 출구(35 설계서 0-7). */
        private boolean receiveBeforeArrival = true;

        /** 회수 송장 미등록 자동 취소 배치 가동 여부. */
        private boolean invoiceExpirySchedulerEnabled = true;

        /** 클레임 결제 정리 배치(5분) 가동 여부 — 미확정 결제 수렴 · 결제 없는 초안 삭제 · 취소 재시도. */
        private boolean paymentReconcileSchedulerEnabled = true;

    }
}
