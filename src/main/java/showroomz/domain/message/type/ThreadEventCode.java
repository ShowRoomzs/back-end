package showroomz.domain.message.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 소통 스레드 자동 안내(개편정리 업데이트 2026-12-10 2-4) — 도메인 상태 전이가 1:1 스레드(또는 운영팀 채널)에 남기는 시스템 메시지의 종류.
 *
 * <p><b>틀만 먼저</b>: 기준 문서(04b W4 표 · E1 ~ E15)가 아직 저장소에 없어 이름은 의미로 짓고, 표의 번호는 {@link #eventNumber}로 따로 둔다
 * (표가 오면 번호 · 문장만 채운다 — 저장 값은 이름이라 이미 쌓인 행은 그대로 읽힌다). 문장은 <b>잠정</b>이다.
 *
 * <p>문장 규칙(2-4): 양쪽에 같은 문장 · 금액 · 계좌 · 세금 수치를 넣지 않는다. {@code actionable} 인 것만 안 읽음 수에 들어간다 —
 * 알림 벨은 각 도메인의 기존 알림(NotificationType)이 맡는다(같은 사건을 두 번 울리지 않는다).
 */
@Getter
@RequiredArgsConstructor
public enum ThreadEventCode {
    /** 계약 체결(양측 서명 완료). */
    CONTRACT_SIGNED(null, Scope.PAIR, MessageRefType.CONTRACT, false, "계약이 체결됐어요."),
    /** 공구 시작. */
    GROUP_BUY_STARTED(null, Scope.PAIR, MessageRefType.GROUP_BUY, false, "공구가 시작됐어요."),
    /** 정산 확정 — 인플루언서 증빙(세금계산서 · 현금영수증)이 남으면 actionable. */
    SETTLEMENT_CONFIRMED(null, Scope.PAIR, MessageRefType.SETTLEMENT, false, "정산이 확정됐어요."),
    /** 지급 완료(인플루언서 몫). */
    PAYOUT_COMPLETED(null, Scope.PAIR, MessageRefType.SETTLEMENT, false, "정산 지급이 완료됐어요."),
    /** 현금영수증 제출 — 브랜드가 확인할 차례. */
    CASH_RECEIPT_SUBMITTED(null, Scope.PAIR, MessageRefType.SETTLEMENT, true,
            "현금영수증이 제출됐어요. 브랜드 확인 후 지급이 진행돼요."),
    /** 현금영수증 확인(브랜드 · 자동). */
    CASH_RECEIPT_CONFIRMED(null, Scope.PAIR, MessageRefType.SETTLEMENT, false, "현금영수증 확인이 끝났어요."),
    /** 현금영수증 반려 — 인플루언서가 다시 제출할 차례. */
    CASH_RECEIPT_REJECTED(null, Scope.PAIR, MessageRefType.SETTLEMENT, true,
            "현금영수증이 반려됐어요. 다시 제출해 주세요."),
    /** 과세유형 변경 승인 — 운영팀 채널. */
    TAX_TYPE_CHANGE_APPROVED(null, Scope.OPERATOR, null, false, "과세유형 변경 요청이 승인됐어요."),
    /** 과세유형 변경 반려 — 운영팀 채널. */
    TAX_TYPE_CHANGE_REJECTED(null, Scope.OPERATOR, null, true, "과세유형 변경 요청이 반려됐어요. 사유를 확인해 주세요."),
    /** 사업자 여부 변경 승인 — 운영팀 채널. */
    BUSINESS_TYPE_CHANGE_APPROVED(null, Scope.OPERATOR, null, false, "사업자 여부 변경 요청이 승인됐어요."),
    /** 사업자 여부 변경 반려 — 운영팀 채널. */
    BUSINESS_TYPE_CHANGE_REJECTED(null, Scope.OPERATOR, null, true, "사업자 여부 변경 요청이 반려됐어요. 사유를 확인해 주세요.");

    /** 04b W4 표의 번호(E1 ~ E15) — 표가 들어오기 전에는 null. */
    private final String eventNumber;
    private final Scope scope;
    /** 링크 대상 — 운영팀 채널 이벤트는 null(기본정보 탭으로 간다). */
    private final MessageRefType linkType;
    private final boolean actionable;
    /** 잠정 문장 — 양쪽 같은 문장 · 수치 없음. */
    private final String text;

    public enum Scope {
        /** 그 브랜드 ↔ 인플루언서 1:1 스레드 한 곳. */
        PAIR,
        /** 플랫폼 ↔ 인플루언서 — 인플루언서 운영팀 채널. */
        OPERATOR
    }
}
