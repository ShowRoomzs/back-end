package showroomz.domain.contract.service;

import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.service.ThreadEventPublisher;
import showroomz.domain.message.type.ThreadEventCode;
import showroomz.global.utils.KoreanJosa;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;

/**
 * 계약 상태 전이 알림 — 파트너센터 · 쇼룸 스튜디오 알림함으로 보낸다(1017 설계서 1-4 · 1-5). 어드민 통지는 여전히 로그다(어드민
 * 알림함은 범위 밖 — 어드민 홈의 할 일 큐가 그 역할을 한다).
 *
 * <p>호출 지점의 이벤트 문자열을 알림 유형 · 문장으로 옮긴다. 모르는 이벤트는 조용히 넘긴다(알림 대상이 아닌 전이).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractNotifier {

    private final NotificationPublisher publisher;
    private final ThreadEventPublisher threadEvents;
    private final MessageRepository messages;

    public void notifyBothParties(Contract contract, String event) {
        notifySeller(contract, event);
        notifyCounterparty(contract, event);
    }

    /** 브랜드 — 해요체 제목 한 줄 + 보조 줄(대상 · 할 일)(시안 22 알림 N6 · 1220 Y-23). */
    public void notifySeller(Contract contract, String event) {
        threadEvent(contract, event);
        String title = titleOf(contract);
        String creator = creatorName(contract);
        SellerLine line = switch (event) {
            case "REVIEW_APPROVED" -> operator(NotificationType.CONTRACT_REVIEW_PASSED, "계약 검토가 끝났어요", null,
                    title + " · 이제 서명할 수 있어요");
            case "REVIEW_REJECTED" -> operator(NotificationType.CONTRACT_REVIEW_REJECTED, "계약이 반려됐어요", "반려",
                    title + " · 사유를 확인해 주세요");
            case "CONCLUDED" -> operator(NotificationType.CONTRACT_CONCLUDED, "공구가 만들어졌어요", null,
                    title + " · 게시물 등록과 오픈 승인 뒤 열려요");
            case "ESTABLISHED" -> operator(NotificationType.CONTRACT_ESTABLISHED, "양측 서명이 끝나 계약이 성립했어요", null,
                    title + " · 운영팀이 공구를 만들어요");
            case "TERMINATED" -> operator(NotificationType.CONTRACT_TERMINATED, "계약이 해지됐어요", "해지",
                    title + " · 운영팀 채널에서 내용을 확인해 주세요");
            case "TERMINATION_REQUEST_REJECTED" -> operator(NotificationType.CONTRACT_TERMINATION_REJECTED,
                    "해지 요청이 반려됐어요", "반려", title + " · 계약이 그대로 이어져요");
            case "EXPIRED" -> operator(NotificationType.CONTRACT_EXPIRED, "서명 기한이 지나 계약이 만료됐어요", "만료", title);
            case "CANCELED" -> operator(NotificationType.CONTRACT_CANCELED_BY_ADMIN, "운영팀이 계약을 취소했어요", "취소",
                    title + " · 사유를 확인해 주세요");
            case "RESEND_HANDLED" -> operator(NotificationType.CONTRACT_RESEND_HANDLED, "서명 안내를 다시 보냈어요", null,
                    title + " · 메일 · 문자를 확인해 주세요");
            case "DECLINED" -> new SellerLine(NotificationType.CONTRACT_DECLINED, NotificationActorType.CREATOR, creator,
                    KoreanJosa.iGa(creator) + " 서명을 거절했어요", creator, title + " · 사유를 확인해 주세요");
            case "CREATOR_SIGNED" -> new SellerLine(NotificationType.CONTRACT_COUNTERPARTY_SIGNED,
                    NotificationActorType.CREATOR, creator, KoreanJosa.iGa(creator) + " 계약에 서명했어요", creator, title);
            case "DRAFT_DEEMED_APPROVED" -> new SellerLine(NotificationType.CONTRACT_DRAFT_DEEMED_APPROVED,
                    NotificationActorType.SYSTEM, null, "콘텐츠 초안이 승인된 것으로 처리됐어요", null,
                    title + " · 3영업일 동안 회신이 없었어요");
            default -> null;
        };
        if (line == null) {
            return;
        }
        publisher.publish(NotificationCommand.toSeller(contract.getMarket().getId(), line.type())
                .actorType(line.actor()).actorName(line.actorName()).title(line.title()).emphasis(line.emphasis())
                .body(line.body())
                .targetType(NotificationTargetType.CONTRACT).targetId(contract.getId())
                .targetSub(switch (line.type()) {
                    case CONTRACT_COUNTERPARTY_SIGNED -> "SIGNATURE";
                    case CONTRACT_DRAFT_DEEMED_APPROVED -> "DRAFT_APPROVAL";
                    default -> null;
                })
                .build());
    }

    /** 콘텐츠 초안 도착(브랜드) — 누르면 대화방의 초안 카드로 간다. 대화방 메시지 없이 낸 초안은 그 계약으로. */
    public void notifyDraftSubmitted(Contract contract, Long threadMessageId) {
        String creator = creatorName(contract);
        Long threadId = threadMessageId == null ? null
                : messages.findById(threadMessageId).map(m -> m.getThread().getId()).orElse(null);
        publisher.publish(NotificationCommand.toSeller(contract.getMarket().getId(), NotificationType.CONTRACT_DRAFT_SUBMITTED)
                .actorType(NotificationActorType.CREATOR).actorName(creator)
                .title(KoreanJosa.iGa(creator) + " 콘텐츠 초안을 보냈어요").emphasis(creator)
                .body(titleOf(contract) + " · 3영업일 안에 회신해 주세요")
                .targetType(threadId == null ? NotificationTargetType.CONTRACT : NotificationTargetType.THREAD)
                .targetId(threadId == null ? contract.getId() : threadId)
                .targetSub(threadId == null ? null : String.valueOf(threadMessageId))
                .build());
    }

    /**
     * 콘텐츠 초안 회신의 회색 한 줄(04b E16) — 그날 대화에 남는다. 쪽마다 문장이 다르다(인플루언서에게는 브랜드명이 붙는다).
     *
     * @param code DRAFT_APPROVED · DRAFT_REVISION_REQUESTED · DRAFT_DEEMED_APPROVED
     */
    public void draftReplyEvent(Contract contract, ThreadEventCode code, Long submissionId, String draftTitle) {
        if (contract.getCreator() == null) {
            return;
        }
        Object[] args = switch (code) {
            case DRAFT_APPROVED -> new Object[]{KoreanJosa.iGa(contract.getMarket().getMarketName()), draftTitle,
                    KoreanJosa.eulReulOnly(draftTitle)};
            case DRAFT_REVISION_REQUESTED -> new Object[]{KoreanJosa.iGa(contract.getMarket().getMarketName()), draftTitle};
            default -> new Object[]{draftTitle, KoreanJosa.iGaOnly(draftTitle)};
        };
        threadEvents.publishPair(contract.getMarket().getId(), contract.getCreator().getId(), code, contract.getId(),
                contract.getContractNumber(), String.valueOf(submissionId), args);
    }

    /** 1:1 스레드 자동 안내(04b W4 E2 ~ E5) — 양쪽이 같은 한 줄을 본다. */
    private void threadEvent(Contract contract, String event) {
        ThreadEventCode code = switch (event) {
            case "REVIEW_APPROVED" -> ThreadEventCode.CONTRACT_ARRIVED;
            case "ESTABLISHED" -> ThreadEventCode.CONTRACT_SIGNED;
            case "DECLINED" -> ThreadEventCode.CONTRACT_DECLINED;
            case "CANCELED" -> ThreadEventCode.CONTRACT_CANCELED;
            case "EXPIRED" -> ThreadEventCode.CONTRACT_EXPIRED;
            case "TERMINATED" -> ThreadEventCode.CONTRACT_TERMINATED;
            default -> null;
        };
        if (code == null || contract.getCreator() == null) {
            return;
        }
        threadEvents.publishPair(contract.getMarket().getId(), contract.getCreator().getId(), code, contract.getId(),
                contract.getContractNumber(), String.valueOf(contract.getId()),
                ThreadEventPublisher.groupBuyName(contract.getTitle(), contract.getContractNumber()));
    }

    /** @param emphasis 제목에서 굵게 할 낱말 — 상대 이름 · 결과 낱말. 없으면 null */
    private record SellerLine(NotificationType type, NotificationActorType actor, String actorName, String title,
                              String emphasis, String body) {
    }

    private static SellerLine operator(NotificationType type, String title, String emphasis, String body) {
        return new SellerLine(type, NotificationActorType.OPERATOR, null, title, emphasis, body);
    }

    /** 검토 요청 · 요청 취소 → 어드민(어드민 알림함은 없다 — 홈 할 일 큐가 맡는다). */
    public void notifyAdmin(Contract contract, String event) {
        log.info("[contract-notify] to=ADMIN event={} contractId={} number={}",
                event, contract.getId(), contract.getContractNumber());
    }

    /** 상대(인플루언서) — 서명 요청 도착 · 브랜드 서명 · 체결 · 만료 · 취소 · 고정 지급비 지급 기록. */
    public void notifyCounterparty(Contract contract, String event) {
        if (contract.getCreator() == null) {
            return;
        }
        String brand = contract.getMarket().getMarketName();
        String title = titleOf(contract);
        NotificationType type;
        NotificationActorType actor = NotificationActorType.OPERATOR;
        String actorName = null;
        String sentence;
        switch (event) {
            case "REVIEW_APPROVED" -> {
                type = NotificationType.CONTRACT_SIGNATURE_REQUESTED;
                actor = NotificationActorType.BRAND;
                actorName = brand;
                sentence = brand + "가 「" + title + "」 계약서를 보냈어요 · 메일 · 문자로 받은 링크에서 서명해 주세요";
            }
            case "BRAND_SIGNED" -> {
                type = NotificationType.CONTRACT_COUNTERPARTY_SIGNED;
                actor = NotificationActorType.BRAND;
                actorName = brand;
                sentence = brand + "가 「" + title + "」 계약에 서명했어요 · 이제 내 서명만 남았어요";
            }
            case "CONCLUDED" -> {
                type = NotificationType.CONTRACT_CONCLUDED;
                sentence = "「" + title + "」 공구가 생성됐어요 · 공구 게시물을 작성할 수 있어요";
            }
            case "ESTABLISHED" -> {
                type = NotificationType.CONTRACT_ESTABLISHED;
                sentence = "「" + title + "」 양측 서명이 끝나 계약이 성립했어요 · 운영팀이 공구를 생성해요";
            }
            case "TERMINATION_REQUESTED" -> {
                type = NotificationType.CONTRACT_TERMINATION_REQUESTED;
                actor = NotificationActorType.BRAND;
                actorName = brand;
                sentence = brand + "가 「" + title + "」 계약 해지를 요청했어요 · 의견은 운영팀 채널에 남겨 주세요";
            }
            case "TERMINATED" -> {
                type = NotificationType.CONTRACT_TERMINATED;
                sentence = "「" + title + "」 계약이 해지됐어요 · 사유는 운영팀 채널에서 확인할 수 있어요";
            }
            case "EXPIRED" -> {
                type = NotificationType.CONTRACT_EXPIRED;
                sentence = "「" + title + "」 계약이 서명 기한이 지나 만료됐어요";
            }
            case "CANCELED" -> {
                type = NotificationType.CONTRACT_CANCELED_BY_ADMIN;
                sentence = "「" + title + "」 계약이 운영팀에 의해 취소됐어요";
            }
            case "RESEND_HANDLED" -> {
                type = NotificationType.CONTRACT_RESEND_HANDLED;
                sentence = "「" + title + "」 서명 안내가 다시 발송됐어요";
            }
            case "FIXED_FEE_PAID" -> {
                type = NotificationType.CONTRACT_FIXED_FEE_PAID;
                actor = NotificationActorType.BRAND;
                actorName = brand;
                sentence = brand + "가 「" + title + "」 고정 지급비 지급을 기록했어요";
            }
            case "TERMINATION_REQUEST_REJECTED" -> {
                type = NotificationType.CONTRACT_TERMINATION_REJECTED;
                sentence = "「" + title + "」 계약 해지 요청이 반려됐어요 · 계약이 그대로 이어져요";
            }
            case "DRAFT_APPROVED" -> {
                type = NotificationType.CONTRACT_DRAFT_APPROVED;
                actor = NotificationActorType.BRAND;
                actorName = brand;
                sentence = brand + "가 「" + title + "」 콘텐츠 초안을 승인했어요";
            }
            case "DRAFT_REVISION_REQUESTED" -> {
                type = NotificationType.CONTRACT_DRAFT_REVISION_REQUESTED;
                actor = NotificationActorType.BRAND;
                actorName = brand;
                sentence = brand + "가 「" + title + "」 콘텐츠 초안 수정을 요청했어요";
            }
            case "DRAFT_DEEMED_APPROVED" -> {
                type = NotificationType.CONTRACT_DRAFT_DEEMED_APPROVED;
                actor = NotificationActorType.SYSTEM;
                sentence = "「" + title + "」 초안이 3영업일 무회신으로 승인 간주됐어요";
            }
            default -> {
                return;
            }
        }
        publisher.publish(NotificationCommand.toCreator(contract.getCreator().getId(), type)
                .actorType(actor).actorName(actorName).title(sentence)
                .targetType(NotificationTargetType.CONTRACT).targetId(contract.getId())
                .build());
    }

    private static String titleOf(Contract contract) {
        return contract.getTitle() == null || contract.getTitle().isBlank() ? "공구명 미입력" : contract.getTitle();
    }

    private static String creatorName(Contract contract) {
        return contract.getCreator() == null ? null : contract.getCreator().getShowroomName();
    }
}
