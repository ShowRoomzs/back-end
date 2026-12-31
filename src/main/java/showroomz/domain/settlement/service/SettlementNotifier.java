package showroomz.domain.settlement.service;

import showroomz.domain.message.service.ThreadEventPublisher;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.message.type.ThreadEventCode;
import showroomz.global.utils.KoreanJosa;
import java.time.format.DateTimeFormatter;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.service.NotificationCommand;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;

/**
 * 정산 알림 — <b>훅 자리만 두고 발송은 스텁</b>이다(44 어드민 설계서 · 이슈 스레드 설계서 8-2). {@code GroupBuyNotifier}와 같다.
 *
 * <p>채널(메일 / 웹 알림센터)이 정해지지 않았다. 정산 · 조정 이벤트를 전부 이 클래스 하나에 두고 호출 지점만 박는다 — 채널이
 * 정해지면 이 클래스 안쪽만 채운다. 운영자에게 보내는 것은 조치가 필요한 사건(지급 실패 · 세금계산서 대조 대기)뿐이다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SettlementNotifier {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter MD_DAY = DateTimeFormatter.ofPattern("MM.dd (E)", java.util.Locale.KOREAN);
    /** 정산 상세의 증빙 영역으로 가는 알림. */
    private static final java.util.Set<NotificationType> EVIDENCE_TYPES = java.util.EnumSet.of(
            NotificationType.TAX_INVOICE_VERIFIED, NotificationType.CASH_RECEIPT_SUBMITTED,
            NotificationType.CASH_RECEIPT_AUTO_CONFIRMED);

    private final SettlementRepository settlementRepository;
    private final NotificationPublisher publisher;
    private final ThreadEventPublisher threadEvents;

    // ------------------------------------------------------------------ 정산

    /** 생성 — 양측 「{MM.DD} 23:59까지 확인 · 조정 요청 가능」. */
    @Transactional(readOnly = true)
    public void settlementGenerated(Long settlementId) {
        stub("BOTH", "SETTLEMENT_GENERATED", settlementId);
        load(settlementId, s -> {
            toBrand(s, NotificationType.SETTLEMENT_CREATED, "정산 내역이 나왔어요", null,
                    s.getReviewDueAt() == null ? null : reviewDue(s) + "까지 확인해 주세요");
            toCreator(s, NotificationType.SETTLEMENT_CREATED, NotificationActorType.PLATFORM, null,
                    title(s) + " 공구 정산이 생성됐어요" + (s.getReviewDueAt() == null ? ""
                            : " · " + KstDates.toKst(s.getReviewDueAt()).format(MD) + "까지 확인할 수 있어요"));
            if (s.getReviewDueAt() != null) {
                threadEvent(s, ThreadEventCode.SETTLEMENT_CREATED, String.valueOf(s.getId()), groupBuyName(s), reviewDue(s));
            }
        });
    }

    /** 재계산(1021 기-13) — 양측 「환불로 정산 금액이 바뀌었습니다 · {MM.DD}까지 다시 확인」. */
    @Transactional(readOnly = true)
    public void settlementRecalculated(Long settlementId) {
        stub("BOTH", "SETTLEMENT_RECALCULATED", settlementId);
        load(settlementId, s -> {
            toBrand(s, NotificationType.SETTLEMENT_RECALCULATED, "정산 금액이 다시 계산됐어요", null, "확인 기간이 다시 시작돼요");
            toCreator(s, NotificationType.SETTLEMENT_RECALCULATED, NotificationActorType.PLATFORM, null,
                    title(s) + " 공구 정산이 환불로 다시 계산됐어요" + (s.getReviewDueAt() == null ? ""
                            : " · " + KstDates.toKst(s.getReviewDueAt()).format(MD) + "까지 확인할 수 있어요"));
        });
    }

    /** 확정 — 양측 지급 예정일 · 사업자 「세금계산서 발행 요청」. */
    @Transactional(readOnly = true)
    public void settlementConfirmed(Long settlementId) {
        stub("BOTH", "SETTLEMENT_CONFIRMED", settlementId);
        load(settlementId, s -> {
            toBrand(s, NotificationType.SETTLEMENT_CONFIRMED, "정산이 확정됐어요", null,
                    s.getPayoutDueDate() == null ? null : s.getPayoutDueDate().format(MD) + "에 지급돼요");
            toCreator(s, NotificationType.SETTLEMENT_CONFIRMED, NotificationActorType.PLATFORM, null,
                    title(s) + " 공구 정산이 확정됐어요 · 지급 예정 %,d원".formatted(s.getCreatorPayoutAmount()));
            if (s.requiresTaxInvoice()) {
                // 사업자 — 브랜드 앞 세금계산서 파일을 올려 운영팀 확인을 받아야 지급된다(스튜디오 H4 「지급 대기」 · 2026-12-09).
                toCreator(s, NotificationType.TAX_INVOICE_NEEDED, NotificationActorType.PLATFORM, null,
                        title(s) + " 공구 세금계산서를 발행해 주세요 · 파일을 올리면 확인 후 지급돼요");
            }
            // 1:1 스레드 자동 안내(04b E12) — 확정 한 줄, 세금계산서 발행 사업자면 이어서 요청 한 줄(할 일).
            threadEvent(s, ThreadEventCode.SETTLEMENT_CONFIRMED, String.valueOf(s.getId()), groupBuyName(s));
            if (s.requiresTaxInvoice()) {
                threadEvent(s, ThreadEventCode.TAX_INVOICE_REQUESTED, String.valueOf(s.getId()), groupBuyName(s));
            }
        });
    }

    /** 수취자 몫 지급 완료 — 수취자별. */
    @Transactional(readOnly = true)
    public void settlementPaid(Long settlementId, SettlementPayee payee) {
        stub(payee.name(), "SETTLEMENT_PAID", settlementId);
        load(settlementId, s -> {
            if (payee == SettlementPayee.BRAND) {
                String amount = "%,d원".formatted(s.getBrandPayoutAmount());
                toBrand(s, NotificationType.SETTLEMENT_PAID, "정산금 " + amount + "이 지급됐어요", amount, null);
            } else if (payee == SettlementPayee.CREATOR) {
                toCreator(s, NotificationType.REWARD_PAID, NotificationActorType.PLATFORM, null,
                        title(s) + " 공구 리워드 %,d원이 지급됐어요".formatted(s.getCreatorPayoutAmount()));
                threadEvent(s, ThreadEventCode.PAYOUT_COMPLETED, String.valueOf(s.getId()), groupBuyName(s));
            }
        });
    }

    /**
     * 현금영수증 요청(1222 S-4 ② 지급일) — 간이과세자(발급 불가)는 돈을 받은 뒤 발급한다(1220 S-2). 지급 완료 다음 줄. 실제로 요청할 때만 증빙
     * 서비스가 부른다(옛 규칙으로 이미 올린 건에는 나가지 않는다). 3일째 · 마지막 날 안내는 {@code NotificationDeadlineNoticeService}.
     */
    @Transactional(readOnly = true)
    public void cashReceiptRequested(Long settlementId, Long documentId, LocalDate submitDueDate) {
        stub("CREATOR", "CASH_RECEIPT_REQUESTED", settlementId);
        String due = submitDueDate.format(MD) + "까지";
        load(settlementId, s -> {
            // 발급은 입금된 날, 5일은 파일을 올리는 기한(AK-38 · 결정 7-39).
            publisher.publish(NotificationCommand.toCreator(s.getCreatorId(), NotificationType.CASH_RECEIPT_NEEDED)
                    .actorType(NotificationActorType.PLATFORM).title("현금영수증을 오늘 발급해 주세요")
                    .body(title(s) + " · 파일은 " + submitDueDate.format(MD) + "까지 올려요")
                    .targetType(NotificationTargetType.SETTLEMENT).targetId(s.getId())
                    .dedupKey("CASH_RECEIPT_NEEDED:" + documentId).build());
            threadEvent(s, ThreadEventCode.CASH_RECEIPT_REQUESTED, String.valueOf(s.getId()), groupBuyName(s), due);
        });
    }

    /** 지급 실패 — 운영자(재지급 M3)와 그 몫의 수취자에게 「정산금을 지급하지 못했어요」(브랜드 1220 Y-23 · 인플루언서 AI-3). */
    @Transactional(readOnly = true)
    public void payoutFailed(Long settlementId, SettlementPayee payee) {
        stub("ADMIN", "PAYOUT_FAILED:" + payee.name(), settlementId);
        if (payee == SettlementPayee.BRAND) {
            load(settlementId, s -> toBrand(s, NotificationType.SETTLEMENT_PAYOUT_FAILED, "정산금을 지급하지 못했어요", null,
                    "정산 계좌를 확인해 주세요"));
        } else if (payee == SettlementPayee.CREATOR) {
            load(settlementId, s -> toCreator(s, NotificationType.SETTLEMENT_PAYOUT_FAILED,
                    NotificationActorType.PLATFORM, null,
                    title(s) + " 공구 정산금을 지급하지 못했어요 · 정산 계좌를 확인해 주세요"));
        }
    }

    // ------------------------------------------------------------------ PG 지급대행(60 이니시스 전환 계획서 D-6 · D-8 · D-9)

    /** 서브몰 등록 실패로 수취자 행 보류 — 운영자. */
    public void payoutBlocked(Long settlementId, SettlementPayee payee, String reasonCode) {
        stub("ADMIN", "PAYOUT_BLOCKED:" + payee.name() + ":" + reasonCode, settlementId);
    }

    /**
     * 수취자 본인이 풀어야 하는 보류 — 정산 정보 미입력(생년월일 · 휴대폰 · 이메일 등) · 고객확인(AML). 수취자에게 「정산 정보를 입력해
     * 주세요」 · 「고객확인(AML)을 진행해 주세요」(60 이니시스 전환 계획서 D-4 · D-6 · L-6 — 문구는 Q8 답 뒤 확정).
     */
    public void partnerVerificationRequired(Long settlementId, SettlementPayee payee, String reasonCode) {
        stub(payee.name(), "PARTNER_VERIFICATION_REQUIRED:" + reasonCode, settlementId);
    }

    /** 7일 누적이 고객확인 기준을 넘었다 — 지시는 했다. 수취자 · 운영자에게 「고객확인(AML) 대상이 될 수 있음」(60 전환 계획서 D-6 ①). */
    public void payoutAmlThresholdNotice(Long settlementId, SettlementPayee payee) {
        stub(payee.name(), "PAYOUT_AML_THRESHOLD_NOTICE", settlementId);
        stub("ADMIN", "PAYOUT_AML_THRESHOLD_NOTICE:" + payee.name(), settlementId);
    }

    /** 10:00 잔액 부족 — 전부 지시했다. 「{재검사 시각} 재검사 전 입금 · 입금 마감 지급일 전일 18시」(D-9). */
    public void payoutBalanceShortfall(LocalDate payDate, long available, long required, java.time.LocalTime recheckAt) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_BALANCE_SHORTFALL payDate={} available={} required={} shortfall={} "
                + "recheckAt={} depositDeadline=지급일 전일 18:00", payDate, available, required, required - available, recheckAt);
    }

    /** 송금 결과 금액 ≠ 우리가 올린 확정 합계 — 묶음을 닫지 않았다. 상점관리자 확인(D-8). */
    public void payoutAmountMismatch(Long groupId, LocalDate payDate, long confirmed, long pgAmount) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_AMOUNT_MISMATCH groupId={} payDate={} confirmed={} pg={}",
                groupId, payDate, confirmed, pgAmount);
    }

    /** 묶음 없는 지급 요청 행 — 예전 토스 지시의 결과 미수신. 닫는 경로가 없어 토스 대사 후 수동 정리(60 전환 계획서 14-8). */
    public void payoutOrphanRequested(long count) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_ORPHAN_REQUESTED count={}", count);
    }

    /** PG 가 실제로 보낸 계좌(은행 · 끝 4자리)가 지급 당시 계좌 스냅샷과 다르다 — 지급은 닫았다. 수취자 입금 확인 · 이니시스 문의(Q3). */
    public void payoutAccountMismatch(Long groupId, LocalDate payDate, String detail) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_ACCOUNT_MISMATCH groupId={} payDate={} detail={}",
                groupId, payDate, detail);
    }

    /** 마감이 지났는데 PG 에 올라간 합계 ≠ 묶음 행 합계 — 빠진 행이 이전 합계로 나갈 수 있다. 사람 확인(D-7 · D-1 ④). */
    public void payoutGroupOutOfSync(Long groupId, LocalDate payDate, long confirmed, long current) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_GROUP_OUT_OF_SYNC groupId={} payDate={} confirmed={} current={}",
                groupId, payDate, confirmed, current);
    }

    /** 지시 끝 — 「D 일자 지급 N건 · 합계」 · PG 대사 결과 포함(5-3). 사람이 할 일은 없고 어긋날 때만 본다. */
    public void payoutRequestedSummary(LocalDate payoutDate, int ourCount, long ourAmount, Integer pgCount, Long pgAmount) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_REQUESTED_SUMMARY date={} ours={}건/{}원 pg={}건/{}원",
                payoutDate, ourCount, ourAmount, pgCount, pgAmount);
    }

    /** 잔액 부족 — 들어가는 만큼만 지시하고 나머지는 다음 영업일로 연기했다(5-1 ①). */
    public void payoutBalanceInsufficient(LocalDate payoutDate, long available, long required, int deferredCount) {
        log.info("[settlement-notify:stub] to=ADMIN event=PAYOUT_BALANCE_INSUFFICIENT date={} available={} required={} deferred={}",
                payoutDate, available, required, deferredCount);
    }

    /** 지시 뒤 N영업일 — REQUESTED 가 닫히지 않는다(PG 처리 지연). */
    public void payoutStale(Long settlementId) {
        stub("ADMIN", "PAYOUT_STALE", settlementId);
    }

    /** 결과 조회가 사람을 부른다 — PG 보류 · 주당 한도 초과 예상. */
    public void payoutCheckRequired(Long settlementId, SettlementPayee payee, String code) {
        stub("ADMIN", "PAYOUT_CHECK_REQUIRED:" + payee.name() + ":" + code, settlementId);
    }

    @Transactional(readOnly = true)
    public void taxInvoiceSubmitted(Long settlementId) {
        stub("ADMIN", "TAX_INVOICE_SUBMITTED", settlementId);
        load(settlementId, s -> threadEvent(s, ThreadEventCode.TAX_INVOICE_SUBMITTED, perOccurrence(s), groupBuyName(s)));
    }

    @Transactional(readOnly = true)
    public void taxInvoiceVerified(Long settlementId) {
        stub("CREATOR", "TAX_INVOICE_VERIFIED", settlementId);
        load(settlementId, s -> {
            toCreator(s, NotificationType.TAX_INVOICE_VERIFIED, NotificationActorType.PLATFORM,
                    null, title(s) + " 공구 세금계산서가 확인됐어요 · 지급 예정일에 입금돼요");
            // 세금계산서를 받는 쪽은 브랜드다 — 브랜드도 증빙에서 볼 수 있다(1220 Y-23 ③).
            toBrand(s, NotificationType.TAX_INVOICE_VERIFIED, "세금계산서가 확인됐어요", null, "증빙에서 볼 수 있어요");
            threadEvent(s, ThreadEventCode.TAX_INVOICE_VERIFIED, String.valueOf(s.getId()), groupBuyName(s));
        });
    }

    @Transactional(readOnly = true)
    public void taxInvoiceRejected(Long settlementId) {
        stub("CREATOR", "TAX_INVOICE_REJECTED", settlementId);
        load(settlementId, s -> {
            toCreator(s, NotificationType.TAX_INVOICE_REJECTED, NotificationActorType.OPERATOR,
                    null, title(s) + " 공구 세금계산서가 반려됐어요 · 사유를 확인하고 다시 올려 주세요");
            threadEvent(s, ThreadEventCode.TAX_INVOICE_REJECTED, perOccurrence(s), groupBuyName(s));
        });
    }

    /** 현금영수증 제출(2026-12-10 2-2) — 브랜드가 확인한다. 반려가 없으면 2영업일 뒤 자동 확인. */
    @Transactional(readOnly = true)
    public void cashReceiptSubmitted(Long settlementId, java.time.LocalDateTime autoConfirmAt) {
        stub("BRAND", "CASH_RECEIPT_SUBMITTED", settlementId);
        load(settlementId, s -> {
            toBrandByCreator(s, NotificationType.CASH_RECEIPT_SUBMITTED, " 현금영수증을 올렸어요",
                    autoConfirmAt == null ? "확인해 주세요"
                            : KstDates.toKst(autoConfirmAt).format(MD_DAY) + "까지 확인해 주세요");
            // 반려 뒤 다시 제출할 수 있어 제출마다 한 줄.
            threadEvent(s, ThreadEventCode.CASH_RECEIPT_SUBMITTED, perOccurrence(s), groupBuyName(s));
        });
    }

    /** @param auto 브랜드가 2영업일 안에 답하지 않아 자동 확인됐는가 — 그때만 브랜드에게도 알린다(1220 Y-23) */
    @Transactional(readOnly = true)
    public void cashReceiptConfirmed(Long settlementId, boolean auto) {
        stub("CREATOR", "CASH_RECEIPT_CONFIRMED", settlementId);
        load(settlementId, s -> {
            toCreator(s, NotificationType.CASH_RECEIPT_CONFIRMED, NotificationActorType.PLATFORM,
                    null, title(s) + " 공구 현금영수증이 확인됐어요");
            if (auto) {
                toBrand(s, NotificationType.CASH_RECEIPT_AUTO_CONFIRMED, "현금영수증이 자동으로 확인됐어요", null, "2영업일이 지났어요");
            }
            threadEvent(s, ThreadEventCode.CASH_RECEIPT_CONFIRMED, String.valueOf(s.getId()), groupBuyName(s));
        });
    }

    @Transactional(readOnly = true)
    public void cashReceiptRejected(Long settlementId) {
        stub("CREATOR", "CASH_RECEIPT_REJECTED", settlementId);
        load(settlementId, s -> {
            toCreator(s, NotificationType.CASH_RECEIPT_REJECTED, NotificationActorType.SYSTEM,
                    null, title(s) + " 공구 현금영수증이 반려됐어요 · 사유를 확인하고 다시 올려 주세요");
            threadEvent(s, ThreadEventCode.CASH_RECEIPT_REJECTED, perOccurrence(s), groupBuyName(s));
        });
    }

    /** 제출 기한이 지난 현금영수증을 운영자가 요청함(68 계획 · AI-27 ①) — 글은 메시지로 나가고, 알림은 그 정산을 연다. */
    @Transactional(readOnly = true)
    public void cashReceiptRequestedByOperator(Long settlementId, Long documentId, java.time.LocalDateTime requestedAt) {
        stub("CREATOR", "CASH_RECEIPT_REQUESTED_BY_OPERATOR", settlementId);
        load(settlementId, s -> publisher.publish(
                NotificationCommand.toCreator(s.getCreatorId(), NotificationType.CASH_RECEIPT_NEEDED)
                        .actorType(NotificationActorType.PLATFORM).title("현금영수증 파일을 올려 주세요")
                        .body(title(s) + " · 제출 기한이 지났어요")
                        .targetType(NotificationTargetType.SETTLEMENT).targetId(s.getId())
                        .dedupKey("CASH_RECEIPT_NEEDED:" + documentId + ":" + requestedAt.toLocalDate()).build()));
    }

    /** 차감 발생 — 해당 측 「다음 정산에서 {amount}원이 차감됩니다」(§41-7 사전 고지). */
    @Transactional(readOnly = true)
    public void clawbackRegistered(Long originSettlementId, String clawbackNumber, long refundAmount) {
        // 인플루언서 리워드는 차감하지 않는다(12-03_1 G-3) — 브랜드에게만 알린다.
        stub("BRAND", "CLAWBACK_REGISTERED:" + clawbackNumber, originSettlementId);
        load(originSettlementId, s -> toBrand(s, NotificationType.CLAWBACK_APPLIED, "다음 정산에서 빼는 금액이 생겼어요", null,
                "정산 뒤 환불 %,d원".formatted(refundAmount)));
    }

    // ------------------------------------------------------------------ 조정 협의(이슈 스레드 설계서 8-2)

    @Transactional(readOnly = true)
    public void adjustmentRequested(Long settlementId, String to) {
        stub(to, "ADJUSTMENT_REQUESTED", settlementId);
        load(settlementId, s -> {
            boolean toBrand = "SELLER".equals(to) || "BRAND".equals(to);
            // 이슈 스레드가 열렸다(04b E11) — 응답할 쪽에게만 할 일이다. 요청 사유 · 금액은 이슈 스레드에만 있다.
            threadEvents.publishPairFor(s.getMarketId(), s.getCreatorId(), ThreadEventCode.ADJUSTMENT_REQUESTED,
                    toBrand ? ParticipantType.SELLER : ParticipantType.CREATOR, s.getId(), s.getSettlementNumber(),
                    perOccurrence(s));
            if (toBrand) {
                toBrandByCreator(s, NotificationType.ADJUSTMENT_REQUESTED, " 정산 조정을 요청했어요", null);
            } else {
                toCreator(s, NotificationType.ADJUSTMENT_REQUESTED, NotificationActorType.BRAND, s.getMarket().getMarketName(),
                        title(s) + " 공구 정산 조정을 요청했어요 · 응답해 주세요");
            }
        });
    }

    @Transactional(readOnly = true)
    public void adjustmentCountered(Long settlementId, String to, long rewardAmount) {
        stub(to, "ADJUSTMENT_COUNTERED", settlementId);
        load(settlementId, s -> {
            if ("SELLER".equals(to) || "BRAND".equals(to)) {
                toBrandByCreator(s, NotificationType.ADJUSTMENT_COUNTERED, " 다른 금액을 제안했어요", "%,d원".formatted(rewardAmount));
            } else {
                toCreator(s, NotificationType.ADJUSTMENT_COUNTERED, NotificationActorType.BRAND, s.getMarket().getMarketName(),
                        title(s) + " 공구 정산 조정에 다른 금액을 제안했어요");
            }
        });
    }

    @Transactional(readOnly = true)
    public void adjustmentRejected(Long settlementId, String to) {
        stub(to, "ADJUSTMENT_REJECTED", settlementId);
        load(settlementId, s -> {
            // 브랜드에게는 보내지 않는다(1220 Y-23 ④) — 조정 「반대」는 폐기됐고(12-09) 지금은 부르는 곳도 409 로 막혀 있다.
            if (!"SELLER".equals(to) && !"BRAND".equals(to)) {
                toCreator(s, NotificationType.ADJUSTMENT_REJECTED, NotificationActorType.BRAND, s.getMarket().getMarketName(),
                        title(s) + " 공구 정산 조정 제안에 반대했어요");
            }
        });
    }

    @Transactional(readOnly = true)
    public void adjustmentAgreed(Long settlementId) {
        stub("BOTH", "ADJUSTMENT_AGREED", settlementId);
        load(settlementId, s -> {
            toBrand(s, NotificationType.ADJUSTMENT_AGREED, "정산 조정이 합의됐어요", "합의", null);
            toCreator(s, NotificationType.ADJUSTMENT_AGREED, NotificationActorType.PLATFORM, null, title(s) + " 공구 정산 조정이 합의됐어요");
        });
    }

    @Transactional(readOnly = true)
    public void adjustmentDeadlineD1(Long settlementId) {
        stub("BOTH", "ADJUSTMENT_DEADLINE_D1", settlementId);
        load(settlementId, s -> {
            toBrand(s, NotificationType.ADJUSTMENT_DEADLINE_D1, "조정 합의 기한이 내일까지예요", null, null);
            toCreator(s, NotificationType.ADJUSTMENT_DEADLINE_D1, NotificationActorType.PLATFORM, null, title(s) + " 공구 정산 조정 합의 기한이 내일이에요");
        });
    }

    @Transactional(readOnly = true)
    public void adjustmentExpired(Long settlementId) {
        stub("BOTH", "ADJUSTMENT_EXPIRED", settlementId);
        load(settlementId, s -> {
            toBrand(s, NotificationType.ADJUSTMENT_EXPIRED, "합의 기한이 지나 원래 금액으로 확정됐어요", null, null);
            toCreator(s, NotificationType.ADJUSTMENT_EXPIRED, NotificationActorType.PLATFORM, null, title(s) + " 공구 정산 조정 합의 기한이 지나 원래 금액으로 확정됐어요");
        });
    }

    /** 요청 철회(1021 기-14) — 상대에게 「조정 요청이 철회되어 원래 금액으로 확정」. */
    @Transactional(readOnly = true)
    public void adjustmentWithdrawn(Long settlementId, String withdrawnBy) {
        stub("SELLER".equals(withdrawnBy) ? "CREATOR" : "SELLER", "ADJUSTMENT_WITHDRAWN", settlementId);
        load(settlementId, s -> {
            if ("SELLER".equals(withdrawnBy)) {
                toCreator(s, NotificationType.ADJUSTMENT_WITHDRAWN, NotificationActorType.PLATFORM, null,
                        title(s) + " 공구 정산 조정 요청이 철회되어 원래 금액으로 확정됐어요");
            } else {
                toBrandByCreator(s, NotificationType.ADJUSTMENT_WITHDRAWN, " 조정 요청을 거둬들였어요", null);
            }
        });
    }

    /** 1:1 스레드 자동 안내(04b W4 E10 ~ E14) — 문장에 수치를 넣지 않는다. 링크 = 정산. */
    private void threadEvent(Settlement s, ThreadEventCode code, String dedupKey, Object... args) {
        threadEvents.publishPair(s.getMarketId(), s.getCreatorId(), code, s.getId(), s.getSettlementNumber(), dedupKey, args);
    }

    /** 반려 뒤 다시 제출처럼 되풀이될 수 있는 사건 — 일어날 때마다 한 줄. */
    private static String perOccurrence(Settlement s) {
        return s.getId() + "-" + System.currentTimeMillis();
    }

    private static String groupBuyName(Settlement s) {
        return ThreadEventPublisher.groupBuyName(s.getContract() == null ? null : s.getContract().getTitle(),
                s.getSettlementNumber());
    }

    private static String reviewDue(Settlement s) {
        return KstDates.toKst(s.getReviewDueAt()).format(MD);
    }

    private static void stub(String to, String event, Long settlementId) {
        log.info("[settlement-notify:stub] to={} event={} settlementId={}", to, event, settlementId);
    }

    // ------------------------------------------------------------------ 알림함(1017 설계서 1-4 · 1-5)

    private void load(Long settlementId, java.util.function.Consumer<Settlement> action) {
        try {
            settlementRepository.findById(settlementId).ifPresent(action);
        } catch (RuntimeException e) {
            log.warn("정산 알림 조립 실패 - settlementId: {}", settlementId, e);
        }
    }

    /**
     * 브랜드 — 해요체 제목 한 줄 + 보조 줄 「{공구명} · {할 일}」(시안 22 알림 N6 · 1220 Y-23).
     *
     * @param emphasis 제목에서 굵게 할 낱말(금액 · 결과). 없으면 null
     * @param tail     공구명 뒤에 붙일 말. 없으면 null
     */
    private void toBrand(Settlement s, NotificationType type, String title, String emphasis, String tail) {
        publishToBrand(s, type, NotificationActorType.SYSTEM, null, title, emphasis, tail);
    }

    private void toBrandByCreator(Settlement s, NotificationType type, String predicate, String tail) {
        String creator = s.getCreator().getShowroomName();
        publishToBrand(s, type, NotificationActorType.CREATOR, creator, KoreanJosa.iGa(creator) + predicate, creator, tail);
    }

    private void publishToBrand(Settlement s, NotificationType type, NotificationActorType actor, String actorName,
                                String title, String emphasis, String tail) {
        publisher.publish(NotificationCommand.toSeller(s.getMarketId(), type).actorType(actor).actorName(actorName)
                .title(title).emphasis(emphasis).body(tail == null ? title(s) : title(s) + " · " + tail)
                .targetType(target(type)).targetId(s.getId())
                .targetSub(EVIDENCE_TYPES.contains(type) ? "EVIDENCE" : null).build());
    }

    private void toCreator(Settlement s, NotificationType type, NotificationActorType actor, String actorName, String title) {
        publisher.publish(NotificationCommand.toCreator(s.getCreatorId(), type).actorType(actor).actorName(actorName)
                .title(title).targetType(target(type)).targetId(s.getId()).build());
    }

    private static NotificationTargetType target(NotificationType type) {
        return type.name().startsWith("ADJUSTMENT_") ? NotificationTargetType.ADJUSTMENT : NotificationTargetType.SETTLEMENT;
    }

    private static String title(Settlement s) {
        String title = s.getContract() == null ? null : s.getContract().getTitle();
        return title == null || title.isBlank() ? s.getSettlementNumber() : title;
    }
}
