package showroomz.domain.settlement.adjustment.service;

import showroomz.domain.settlement.adjustment.type.AdjustmentStatus;
import showroomz.domain.settlement.adjustment.type.AdjustmentTurn;
import showroomz.domain.settlement.adjustment.type.ProposalStatus;
import showroomz.domain.settlement.adjustment.type.SettlementParty;

import java.time.LocalDateTime;

/**
 * 차례 · 버튼 권한(44 이슈 스레드 설계서 1-5 · 3-8) — 서버가 전부 정한다. FE 는 식을 들지 않는다.
 *
 * <pre>
 * latest = seq 최대 제안
 * 협의 종결                         → CLOSED
 * latest PENDING · 뷰어가 제안자     → THEIR_TURN 「상대 응답 대기」
 * latest PENDING · 뷰어가 상대       → MY_TURN 「내 응답 필요」
 * latest REJECTED                   → OPEN_FLOOR 「협의 중」 — 양측 모두 제안 가능 · 반대한 쪽은 동의도 가능(§46 A-9 잠정)
 * </pre>
 * <b>「반대」 응답은 폐기됐다(개편정리 2026-12-09 2-2)</b> — 응답은 동의 · 다른 금액 제안뿐이고 {@code canReject} 는 항상 false 다. 폐기 전에 남은
 * REJECTED 제안(OPEN_FLOOR)은 그대로 읽힌다. 폐기 전 판정식은 {@link #wouldReject}. 뷰어가 운영자면(null) 버튼이 전부 닫힌다.
 */
public final class AdjustmentPermissionPolicy {

    /** [기획 제외] 「반대」 응답 — 기획 복귀가 확정되면 true 로 되돌린다(2026-12-09 폐기). */
    public static final boolean REJECT_ENABLED = false;

    private AdjustmentPermissionPolicy() {
    }

    public record Permissions(boolean canAccept, boolean canReject, boolean canCounter, boolean canSend,
                              boolean canWithdraw) {
        public static final Permissions NONE = new Permissions(false, false, false, false, false);

        public Permissions(boolean canAccept, boolean canReject, boolean canCounter, boolean canSend) {
            this(canAccept, canReject, canCounter, canSend, false);
        }

        public boolean canRespond() {
            return canAccept || canReject || canCounter;
        }
    }

    public static AdjustmentTurn turnFor(AdjustmentStatus status, ProposalStatus latestStatus,
                                         SettlementParty latestProposer, SettlementParty viewer) {
        if (status != AdjustmentStatus.OPEN || latestStatus == null) {
            return AdjustmentTurn.CLOSED;
        }
        if (latestStatus == ProposalStatus.PENDING) {
            return viewer == latestProposer ? AdjustmentTurn.THEIR_TURN : AdjustmentTurn.MY_TURN;
        }
        return AdjustmentTurn.OPEN_FLOOR;
    }

    /**
     * [요청 철회](1021 기-14) 까지 — 협의 중 ∧ 기한 전 ∧ 뷰어 = 처음 요청한 쪽이면 <b>언제든</b>(대표 결정 2026-11-10). 「최신 제안이 내 것이고
     * 응답 대기」 조건은 지웠다 — 상대가 반대 · 수정 제안을 낸 뒤에도 철회할 수 있다. 상대의 동의와 겹치면 먼저 반영된 쪽만 남는다(잠금 +
     * 협의 중 조건부 UPDATE · {@code SettlementAdjustmentService#withdraw}).
     */
    public static Permissions permissions(AdjustmentStatus status, LocalDateTime deadlineAt, ProposalStatus latestStatus,
                                          SettlementParty latestProposer, SettlementParty requester,
                                          SettlementParty viewer, LocalDateTime now) {
        Permissions base = permissions(status, deadlineAt, latestStatus, latestProposer, viewer, now);
        boolean canWithdraw = viewer != null && status == AdjustmentStatus.OPEN && !now.isAfter(deadlineAt)
                && viewer == requester;
        return new Permissions(base.canAccept(), base.canReject(), base.canCounter(), base.canSend(), canWithdraw);
    }

    /** 전부 {@code OPEN ∧ now ≤ deadline_at} 전제. 「내가 보낸 요청 카드에는 처음부터 버튼이 없다」(T1)가 뷰어 = 제안자에서 나온다. */
    public static Permissions permissions(AdjustmentStatus status, LocalDateTime deadlineAt, ProposalStatus latestStatus,
                                          SettlementParty latestProposer, SettlementParty viewer, LocalDateTime now) {
        if (viewer == null || status != AdjustmentStatus.OPEN) {
            return new Permissions(false, false, false, viewer != null && status == AdjustmentStatus.OPEN);
        }
        boolean open = !now.isAfter(deadlineAt) && latestStatus != null;
        boolean otherSide = viewer != latestProposer;
        boolean pending = latestStatus == ProposalStatus.PENDING;
        boolean rejected = latestStatus == ProposalStatus.REJECTED;
        return new Permissions(
                open && (pending || rejected) && otherSide,
                REJECT_ENABLED && wouldReject(open, pending, otherSide),
                open && ((pending && otherSide) || rejected),
                true);
    }

    /** [기획 제외] 「반대」 폐기 전 판정식(2026-12-09) — 응답 대기 중인 상대 제안에만. 기획 복귀에 대비해 남긴다. */
    static boolean wouldReject(boolean open, boolean pending, boolean otherSide) {
        return open && pending && otherSide;
    }
}
