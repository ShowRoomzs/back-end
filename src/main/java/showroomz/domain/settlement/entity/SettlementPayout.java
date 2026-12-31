package showroomz.domain.settlement.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 3자 분배 — 수취자 1행(44 어드민 설계서 1-4). 정산 상태(지급 실패 · 지급 완료)는 이 행들에서 파생한다(0-4).
 *
 * <p><b>상태 · 계좌 · 결과는 리포지토리 조건부 UPDATE 로만 바꾼다</b>({@code SettlementPayoutRepository}) — 이 클래스에는
 * 생성 외의 쓰기 메서드가 없다. 계좌는 회원 정보의 스냅샷이다(운영자가 계좌를 입력하지 않는다 · 0-5) — 브랜드는 <b>확정 시점</b>
 * (「이미 확정된 정산 회차는 기존 계좌로 지급」 · 기본정보 §16-4), 인플루언서는 지급 <b>지시 시점</b>.
 */
@Entity
@Table(name = "settlement_payout")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementPayout {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "payout_id")
    private Long id;

    @Column(name = "settlement_id", nullable = false)
    private Long settlementId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payee", nullable = false, length = 10)
    private SettlementPayee payee;

    /** BRAND = brand_payout_amount · CREATOR = creator_payout_amount · PLATFORM = platform_share_amount. */
    @Column(name = "amount", nullable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PayoutStatus status;

    /** 수취자별 지급 예정일 — 사업자 인플루언서는 대조 확인일 + N영업일이라 정산의 지급 예정일과 다르다(5-4). */
    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "bank_name", length = 50)
    private String bankName;

    /** {@code PersonalDataCipher} 암호문. */
    @Column(name = "account_number_enc", length = 255)
    private String accountNumberEnc;

    @Column(name = "account_holder", length = 64)
    private String accountHolder;

    @Column(name = "pg_reference", length = 100)
    private String pgReference;

    @Column(name = "requested_at")
    private LocalDateTime requestedAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "failed_at")
    private LocalDateTime failedAt;

    @Column(name = "fail_code", length = 50)
    private String failCode;

    @Column(name = "fail_reason", length = 500)
    private String failReason;

    /** 재지급 횟수 — 상한 {@code settlement.payout-retry-limit}. */
    @Column(name = "attempt", nullable = false)
    private int attempt;

    /** 지급 실패 뒤 수취자 계좌가 바뀐 시각(V275) — 기한과 다시 보내기 횟수를 이때부터 다시 센다. */
    @Column(name = "account_changed_at")
    private LocalDateTime accountChangedAt;

    /**
     * PG 지급 참조 — 토스: {@code refPayoutId}(우리 발급 · 지시 때 · 결과 조회 · 멱등 키의 원본). 묶음 지급(이니시스 · 시뮬레이터): 묶음 키 표시값
     * {@code {idMall}:{dtPay}:{차수}}(시뮬레이터 {@code G{묶음 id}}) — <b>PG 가 이 행이 든 합계를 받았을 때</b> 적는다(합류 거절 때 새로 붙은 행을
     * 가르는 표시 · 60 이니시스 전환 계획서 5절).
     */
    @Column(name = "pg_transfer_id", length = 64)
    private String pgTransferId;

    /** PG 지급 id(토스 발급 · 요청 응답 즉시) — {@code pg_reference} 와 같은 값. 이니시스는 지급 id 가 없어 NULL. */
    @Column(name = "pg_payout_id", length = 64)
    private String pgPayoutId;

    /** 토스 {@code EXPRESS | SCHEDULED}(44 토스 설계서 0-4) · 이니시스 {@code NEXT_DAY | SAME_DAY} · 시뮬레이터 {@code IMMEDIATE}. */
    @Column(name = "pg_schedule_type", length = 10)
    private String pgScheduleType;

    /** PG 지급일(이니시스 {@code dtPay}) — 수취자 화면 「{날짜} 지급 예정」. */
    @Column(name = "pg_payout_date")
    private LocalDate pgPayoutDate;

    /** 지시한 PG — {@code TOSS | INICIS}. 시뮬레이터는 NULL(60 이니시스 전환 계획서 D-12). */
    @Column(name = "pg_provider", length = 16)
    private String pgProvider;

    /** 속한 지급 묶음({@code settlement_payout_group.id}) — 묶음 지급 경로만 · 묶음에서 빠지면 NULL(D-1 · D-7). */
    @Column(name = "payout_group_id")
    private Long payoutGroupId;

    /** 생성(2-7) — 금액은 2-4 값 · 확정 전 WAITING. */
    public static SettlementPayout waiting(Long settlementId, SettlementPayee payee, long amount) {
        SettlementPayout payout = new SettlementPayout();
        payout.settlementId = settlementId;
        payout.payee = payee;
        payout.amount = amount;
        payout.status = PayoutStatus.WAITING;
        payout.attempt = 0;
        return payout;
    }

    public boolean hasAccountSnapshot() {
        return accountNumberEnc != null;
    }
}
