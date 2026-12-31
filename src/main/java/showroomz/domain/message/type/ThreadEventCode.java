package showroomz.domain.message.type;

import lombok.Getter;

/**
 * 소통 스레드 자동 안내(개편정리 업데이트 2026-12-10 2-4 · 시안 04b W4 표 E1 ~ E16) — 도메인 상태 전이가 1:1 스레드(또는 운영팀 채널)에 남기는
 * 시스템 메시지의 종류. 저장 값은 이름이고 표의 번호는 {@link #eventNumber}다.
 *
 * <p>문장 규칙: 양쪽에 같은 문장(E16 콘텐츠 초안 회신만 쪽마다 다르다) · 금액 · 계좌 · 세금 수치를 넣지 않는다. 할 일이 있는 쪽
 * ({@link #todoFor})만 안 읽음 수에 센다 — 알림 벨은 각 도메인의 알림(NotificationType)이 맡는다(같은 사건을 두 번 울리지 않는다).
 *
 * <p>E1(연결 수락)은 연결 요청 첫 카드({@link MessageCardType#CONNECTION_REQUEST_ACCEPTED})가 맡고, E15(고정 지급비 지급 기록)는 쓰지 않는다.
 */
@Getter
public enum ThreadEventCode {
    /** 계약서 도착 — 검토 통과 · 서명 요청 발송. */
    CONTRACT_ARRIVED("E2", MessageRefType.CONTRACT, ParticipantType.CREATOR, "%s 계약서가 도착했어요"),
    /** 계약 체결(양측 서명 완료). */
    CONTRACT_SIGNED("E3", MessageRefType.CONTRACT, null, "%s 계약이 체결되었어요"),
    CONTRACT_CANCELED("E4", MessageRefType.CONTRACT, null, "%s 계약이 취소되었어요"),
    CONTRACT_DECLINED("E4", MessageRefType.CONTRACT, null, "%s 계약이 거절되었어요"),
    CONTRACT_EXPIRED("E4", MessageRefType.CONTRACT, null, "%s 계약의 서명 기한이 지났어요"),
    CONTRACT_TERMINATED("E5", MessageRefType.CONTRACT, null, "%s 계약이 해지되었어요"),
    /** 오픈 확정 — 공구가 만들어져 여는 날이 정해졌다. */
    GROUP_BUY_SCHEDULED("E6", MessageRefType.GROUP_BUY, null, "%s %s에 열려요"),
    GROUP_BUY_STARTED("E7", MessageRefType.GROUP_BUY, null, "%s 시작되었어요"),
    GROUP_BUY_ENDED("E7", MessageRefType.GROUP_BUY, null, "%s 종료되었어요"),
    GROUP_BUY_SUSPENDED("E8", MessageRefType.GROUP_BUY, null, "%s 중단되었어요"),
    /** 게시물 운영팀 반려 — 인플루언서가 다시 올릴 차례. */
    POST_REJECTED("E9", MessageRefType.GROUP_BUY, ParticipantType.CREATOR, "%s 게시물이 운영팀 검토에서 반려되었어요"),
    SETTLEMENT_CREATED("E10", MessageRefType.SETTLEMENT, null, "%s 정산이 만들어졌어요 · %s까지 확인할 수 있어요"),
    /** 정산 조정 요청 — 할 일은 요청받은 쪽이라 발행할 때 정한다. */
    ADJUSTMENT_REQUESTED("E11", MessageRefType.SETTLEMENT, null, "정산 조정 요청이 들어와 이슈 스레드가 열렸어요"),
    SETTLEMENT_CONFIRMED("E12", MessageRefType.SETTLEMENT, null, "%s 정산이 확정되었어요"),
    TAX_INVOICE_REQUESTED("E12", MessageRefType.SETTLEMENT, ParticipantType.CREATOR, "%s 세금계산서를 올려 주세요"),
    TAX_INVOICE_SUBMITTED("E13", MessageRefType.SETTLEMENT, null, "%s 세금계산서가 제출되었어요"),
    TAX_INVOICE_VERIFIED("E13", MessageRefType.SETTLEMENT, null, "%s 세금계산서가 확인되었어요"),
    TAX_INVOICE_REJECTED("E13", MessageRefType.SETTLEMENT, ParticipantType.CREATOR, "%s 세금계산서가 반려되었어요"),
    /** 현금영수증 제출 — 브랜드가 확인할 차례. */
    CASH_RECEIPT_SUBMITTED("E13", MessageRefType.SETTLEMENT, ParticipantType.SELLER,
            "%s 현금영수증이 제출되었어요 · 브랜드가 2영업일 안에 확인해요"),
    CASH_RECEIPT_CONFIRMED("E13", MessageRefType.SETTLEMENT, null, "%s 현금영수증이 확인되었어요"),
    CASH_RECEIPT_REJECTED("E13", MessageRefType.SETTLEMENT, ParticipantType.CREATOR, "%s 현금영수증이 반려되었어요"),
    /** 지급 완료(인플루언서 몫). */
    PAYOUT_COMPLETED("E14", MessageRefType.SETTLEMENT, null, "%s 리워드 지급이 완료되었어요"),
    /** 현금영수증 요청 — 두 번째 값은 「MM.DD까지」(1222 S-4). 3일째 · 마지막 날 안내는 스레드에 쌓지 않는다. */
    CASH_RECEIPT_REQUESTED("E14", MessageRefType.SETTLEMENT, ParticipantType.CREATOR, "%s 현금영수증을 %s 올려 주세요"),
    /** 콘텐츠 초안 회신 — 첫 번째가 인플루언서 쪽 문장(브랜드명 포함), 두 번째가 브랜드 쪽 문장. */
    DRAFT_APPROVED("E16", MessageRefType.CONTRACT, null, "%s '%s'%s 승인했어요", "'%2$s'%3$s 승인했어요"),
    DRAFT_REVISION_REQUESTED("E16", MessageRefType.CONTRACT, ParticipantType.CREATOR, "%s '%s' 수정을 요청했어요",
            "'%2$s' 수정을 요청했어요"),
    DRAFT_DEEMED_APPROVED("E16", MessageRefType.CONTRACT, null, "회신 기한이 지나 '%s'%s 승인된 것으로 처리됐어요"),

    // ── 플랫폼 ↔ 인플루언서 — 인플루언서 운영팀 채널(04b W3). 반려도 경고색을 쓰지 않아 할 일로 세지 않는다. ──────────────
    TAX_TYPE_CHANGE_RECEIVED("과세유형 변경 요청을 받았어요 · 영업일 3일 안에 확인해요"),
    TAX_TYPE_CHANGE_APPROVED("과세유형 변경이 승인되었어요"),
    TAX_TYPE_CHANGE_REJECTED("과세유형 변경 요청이 반려되었어요"),
    BUSINESS_TYPE_CHANGE_RECEIVED("사업자 여부 변경 요청을 받았어요 · 영업일 3일 안에 확인해요"),
    BUSINESS_TYPE_CHANGE_APPROVED("사업자 여부 변경이 승인되었어요"),
    BUSINESS_TYPE_CHANGE_REJECTED("사업자 여부 변경 요청이 반려되었어요"),
    ACCOUNT_CHANGE_RECEIVED("계좌 변경 요청을 받았어요 · 영업일 3일 안에 확인해요"),
    ACCOUNT_CHANGE_APPROVED("계좌 변경이 승인되었어요"),
    ACCOUNT_CHANGE_REJECTED("계좌 변경 요청이 반려되었어요"),
    WITHDRAWAL_REJECTED("탈퇴 신청이 반려되었어요"),
    /** 브랜드 해지 요청을 운영팀이 반려 — 「계약 해지 동의 확인」 카드의 결과(04b W3a). */
    CONTRACT_TERMINATION_REJECTED("계약 해지 요청이 반려되었어요 · 계약이 그대로 이어져요");

    /** 04b W4 표의 번호 — 운영팀 채널 안내는 null. */
    private final String eventNumber;
    private final Scope scope;
    /** 링크 대상 — 운영팀 채널 안내는 null(기본정보 탭으로 간다). */
    private final MessageRefType linkType;
    /** 할 일이 있는 쪽 — null 이면 할 일 없는 안내. */
    private final ParticipantType todoFor;
    /** 문장 틀 — 양쪽 공통(E16 은 인플루언서 쪽). */
    private final String template;
    /** 브랜드 쪽 문장 틀 — 공통과 다를 때만. */
    private final String sellerTemplate;

    ThreadEventCode(String eventNumber, MessageRefType linkType, ParticipantType todoFor, String template) {
        this(eventNumber, linkType, todoFor, template, null);
    }

    ThreadEventCode(String eventNumber, MessageRefType linkType, ParticipantType todoFor, String template,
                    String sellerTemplate) {
        this.eventNumber = eventNumber;
        this.scope = Scope.PAIR;
        this.linkType = linkType;
        this.todoFor = todoFor;
        this.template = template;
        this.sellerTemplate = sellerTemplate;
    }

    ThreadEventCode(String text) {
        this.eventNumber = null;
        this.scope = Scope.OPERATOR;
        this.linkType = null;
        this.todoFor = null;
        this.template = text;
        this.sellerTemplate = null;
    }

    /** 변경 요청 접수 · 결과 안내인가 — 어드민에서 그 요청으로 잇는다(1226 AJ-18). */
    public boolean isChangeRequest() {
        return switch (this) {
            case ACCOUNT_CHANGE_RECEIVED, ACCOUNT_CHANGE_APPROVED, ACCOUNT_CHANGE_REJECTED,
                 BUSINESS_TYPE_CHANGE_RECEIVED, BUSINESS_TYPE_CHANGE_APPROVED, BUSINESS_TYPE_CHANGE_REJECTED,
                 TAX_TYPE_CHANGE_RECEIVED, TAX_TYPE_CHANGE_APPROVED, TAX_TYPE_CHANGE_REJECTED -> true;
            default -> false;
        };
    }

    public String text(Object... args) {
        return args.length == 0 ? template : template.formatted(args);
    }

    /** 브랜드 쪽 문장 — 공통 문장과 같으면 null. */
    public String sellerText(Object... args) {
        return sellerTemplate == null ? null : sellerTemplate.formatted(args);
    }

    public enum Scope {
        /** 그 브랜드 ↔ 인플루언서 1:1 스레드 한 곳. */
        PAIR,
        /** 플랫폼 ↔ 인플루언서 — 인플루언서 운영팀 채널. */
        OPERATOR
    }
}
