package showroomz.domain.message.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 시스템 카드 종류(36 설계 4절). 제목은 카드 머리줄이자 목록 미리보기 · 구 FE의 대체 텍스트다. */
@Getter
@AllArgsConstructor
public enum MessageCardType {
    /** 계약 관리의 [서명 안내 다시 받기] — 요청자의 운영팀 채널에 자동 등록된다. */
    CONTRACT_RESEND_REQUEST("요청 · 서명 안내 다시 받기"),
    /** 계약 관리의 운영자 [계약 취소] 결과 — 요청이 들어온 채널에 자동 등록된다. */
    CONTRACT_ADMIN_CANCELED("계약 취소 처리됨"),
    /** 계약 취소 · 해지 요청이 들어와 상대방 동의를 확인하는 카드(1021 기-06 · 어드민 20a A8 ②) — 요청하지 않은 쪽 채널. 버튼 없음. */
    CONTRACT_CLOSE_CONSENT_REQUEST("계약 취소 · 해지 동의 확인"),
    /** 운영자 [해지 처리] 결과(1021 기-05) — 양측 채널. */
    CONTRACT_TERMINATED("계약 해지 처리됨"),
    /** 직권 중단 사전 통지 · 소명 요청(1021 기-21 · 어드민 20a A8 ①) — 양측 채널. 버튼 없음(의견은 답글). */
    GROUP_BUY_SUSPENSION_NOTICE("공구 중단 예고"),

    // 정산 조정 협의(44 이슈 스레드 설계서 5-1) — 이슈 스레드에만 등록된다. 상태는 참조 제안 행에서 읽는다.
    /** 시스템 — 조정 요청 접수 · 정산 보류 · 이슈 스레드 개설. */
    SETTLEMENT_ADJUSTMENT_OPENED("정산 조정 요청 접수 · 정산 보류 · 이슈 개설"),
    /** 요청자 — 첫 제안(seq 1). */
    SETTLEMENT_ADJUSTMENT_REQUEST("정산 조정 요청"),
    /** 제안자 — 다른 금액 제안(seq n). */
    SETTLEMENT_ADJUSTMENT_COUNTER("다른 금액 제안"),
    /** 동의한 쪽 — 「누가 언제 무엇에 동의했는지」. */
    SETTLEMENT_ADJUSTMENT_ACCEPTED("동의"),
    /** 반대한 쪽 — 사유 없음(§42-2). */
    SETTLEMENT_ADJUSTMENT_REJECTED("반대"),
    /** 시스템 — 합의 기한 D-1 안내. */
    SETTLEMENT_ADJUSTMENT_DEADLINE_NOTICE("합의 기한 D-1 안내"),
    /** 시스템 — 합의 결과. */
    SETTLEMENT_ADJUSTMENT_AGREED("합의 완료 · 정산 금액 변경 · 이슈 종료"),
    /** 시스템 — 기한 만료 결과. */
    SETTLEMENT_ADJUSTMENT_EXPIRED("합의 기한 지남 · 원래 금액 확정 · 이슈 종료"),
    /** 요청자 철회(1021 기-14). */
    SETTLEMENT_ADJUSTMENT_WITHDRAWN("요청 철회 · 원래 금액 확정 · 이슈 종료"),

    // 계정 이용 정지(§51-4 · 52 설계서 0-12) — 회원 유형에 중립이다. 브랜드 · 인플루언서의 운영팀 채널에 붙고 그 아래 답글이 곧 소명이다.
    /** 운영자 정지 — 사유 · 일시. */
    ACCOUNT_SUSPENDED("이용 정지"),
    /** 운영자 정지 해제. */
    ACCOUNT_SUSPENSION_RELEASED("정지 해제"),

    // 연결 요청 · 제안서(61 설계서 5-6) — 이름은 CONNECTION_REQUEST_ · PROPOSAL_ 로 시작한다(isSettlementAdjustment 의 앞부분 판정과 겹치지 않게).
    /**
     * 연결 요청 수락 — 연결된 대화방의 첫 카드(04 A12 · 스튜디오 S14). 요청 메시지 · 첨부 · 수락 시각을 스냅샷({@code detail.connectionRequest})으로 남긴다.
     * 버튼 없음. 붙은 제안서의 상태 줄은 P2 에서 참조 행으로 붙는다.
     */
    CONNECTION_REQUEST_ACCEPTED("연결 요청 수락"),
    /** 제안서 카드(04 A16 · 스튜디오 S14) — 사본 요약(detail.proposalSend) + 상태 줄 · 버튼은 조회 때 보낸 건 행에서 붙는다. */
    PROPOSAL_SENT("제안서"),
    /** 회색 한 줄(버튼 없음) — 수락 · 거절 · 보내기 취소 · 제안서 수정(건마다 하루 하나). */
    PROPOSAL_ACCEPTED("제안 수락"),
    PROPOSAL_REJECTED("제안 거절"),
    PROPOSAL_CANCELED("제안 보내기 취소"),
    PROPOSAL_MODIFIED("제안서를 수정했어요"),

    // 운영팀 채널(68 계획 3-17) — 브랜드 · 인플루언서의 운영팀 채널에만 붙는다.
    /** 운영자가 상품을 다시 진열함(AJ-58) — 버튼 없음. */
    PRODUCT_RELISTED("상품을 다시 진열했어요"),
    /** 소비자 1:1 문의를 브랜드에 확인(AK-44) — 브랜드 채널만. 카드의 [답변 쓰기]로 한 번 답한다. */
    CONSUMER_INQUIRY_CHECK("소비자 문의 확인"),
    /** 운영팀 전체 메시지(AJ-52) — 제목 · 내용은 전체 메시지 행에서 읽는다. 채널의 순서 · 미리보기 · 「답할 것」을 바꾸지 않는다. */
    OPERATOR_BROADCAST("공지"),

    /**
     * 소통 스레드 자동 안내(개편정리 12-10 2-4) — 계약 · 공구 · 정산 이벤트를 1:1 스레드에, 플랫폼 이벤트(과세유형 · 사업자 전환)를 운영팀 채널에.
     * 종류는 {@code event_code}, 문장은 {@code content} · {@code detail.event.text}. 버튼 없음 · 링크만.
     */
    THREAD_EVENT("자동 안내");

    private final String title;

    /** 제안서 카드 · 회색 한 줄(61 설계서 5-6). */
    public boolean isProposal() {
        return name().startsWith("PROPOSAL_");
    }

    public boolean isSettlementAdjustment() {
        return name().startsWith("SETTLEMENT_ADJUSTMENT_");
    }

    /** 제안 카드 — 버튼(동의 · 반대 · 다른 금액 제안)이 붙을 수 있는 카드. */
    public boolean isAdjustmentProposal() {
        return this == SETTLEMENT_ADJUSTMENT_REQUEST || this == SETTLEMENT_ADJUSTMENT_COUNTER;
    }

    /** 제안 순번 → 카드 종류 — seq 1 은 요청, 그 뒤는 다른 금액 제안. 카드 등록과 목록 줄 배지가 같이 쓴다(55 계획서 S5). */
    public static MessageCardType forProposalSeq(int seq) {
        return seq == 1 ? SETTLEMENT_ADJUSTMENT_REQUEST : SETTLEMENT_ADJUSTMENT_COUNTER;
    }
}
