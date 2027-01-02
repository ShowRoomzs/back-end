package showroomz.domain.groupbuy.service;

import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.service.ThreadEventPublisher;
import showroomz.domain.message.type.ThreadEventCode;
import showroomz.global.utils.KoreanJosa;
import showroomz.global.utils.KstDates;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;

/**
 * 공구 알림 — 파트너센터 · 쇼룸 스튜디오 알림함(1017 설계서 1-4 · 1-5). 어드민 통지는 로그다(어드민 홈 할 일 큐가 맡는다).
 *
 * <p>「내가 한 일은 알리지 않는다」 — 호출 지점이 이미 상대에게만 보내도록 나뉘어 있다(연장 요청 → 인플루언서 · 연장 수락 → 브랜드).
 * 운영자 · 시스템 사건은 양쪽에 간다. 알림 대상이 아닌 이벤트(생성 · 준비완료 · 이슈 · 이행)는 넘긴다.
 * 1:1 스레드의 자동 안내도 여기서 함께 남긴다(04b W4).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GroupBuyNotifier {

    /** 「08.24(월) 10:00」 — 대화방 안내 문장. */
    private static final DateTimeFormatter OPEN_AT = DateTimeFormatter.ofPattern("MM.dd(E) HH:mm", Locale.KOREAN);
    /** 「08.24 (월) 10:00」 — 알림 보조 줄. */
    private static final DateTimeFormatter OPEN_AT_SPACED = DateTimeFormatter.ofPattern("MM.dd (E) HH:mm", Locale.KOREAN);

    private final NotificationPublisher publisher;
    private final ThreadEventPublisher threadEvents;
    private final MessageRepository messages;

    public void notifyBothParties(GroupBuy groupBuy, String event) {
        notifySeller(groupBuy, event);
        notifyCreator(groupBuy, event);
    }

    /** 브랜드 — 해요체 제목 한 줄 + 보조 줄(공구명 · 할 일)(시안 22 알림 N6 · 1220 Y-23). */
    public void notifySeller(GroupBuy groupBuy, String event) {
        threadEvent(groupBuy, event);
        SellerLine line = sellerLine(groupBuy, event);
        if (line == null) {
            return;
        }
        NotificationCommand.NotificationCommandBuilder command = NotificationCommand
                .toSeller(groupBuy.getMarket().getId(), line.type())
                .actorType(line.actor()).actorName(line.actorName()).title(line.title()).emphasis(line.emphasis())
                .body(line.body())
                .targetType(NotificationTargetType.GROUP_BUY).targetId(groupBuy.getId());
        if (line.type() == NotificationType.GROUP_BUY_ADMIN_SUSPENSION_NOTICED
                || line.type() == NotificationType.GROUP_BUY_ADMIN_SUSPENSION_WITHDRAWN) {
            // 소명은 운영팀 채널에서 한다 — 통지 카드로 바로 간다. 카드가 없는 옛 통지는 그 공구로.
            messages.findSuspensionNoticeCards(groupBuy.getMarket().getId(), groupBuy.getId()).stream().findFirst()
                    .ifPresent(card -> command.targetType(NotificationTargetType.THREAD)
                            .targetId(card.getThread().getId()).targetSub(String.valueOf(card.getId())));
        }
        publisher.publish(command.build());
    }

    /**
     * 1:1 스레드 자동 안내(04b W4 E6 ~ E9) — 양쪽이 같은 한 줄을 본다. 조기 마감은 「종료」다. 계약 해지로 끝난 공구는 계약 쪽 안내(E5)가
     * 대신한다.
     */
    private void threadEvent(GroupBuy g, String event) {
        ThreadEventCode code = switch (event) {
            case "CREATED" -> ThreadEventCode.GROUP_BUY_SCHEDULED;
            case "OPENED" -> ThreadEventCode.GROUP_BUY_STARTED;
            case "ENDED", "EARLY_CLOSED" -> ThreadEventCode.GROUP_BUY_ENDED;
            case "SUSPENDED", "SUSPENDED_BY_ADMIN", "SUSPENDED_EMERGENCY" -> ThreadEventCode.GROUP_BUY_SUSPENDED;
            case "OPEN_REJECTED" -> ThreadEventCode.POST_REJECTED;
            default -> null;
        };
        if (code == null || g.getCreator() == null) {
            return;
        }
        String name = ThreadEventPublisher.groupBuyName(g.getContract() == null ? null : g.getContract().getTitle(),
                g.getGroupBuyNumber());
        Object[] args = switch (code) {
            case GROUP_BUY_SCHEDULED -> new Object[]{KoreanJosa.iGa(name), KstDates.toKst(g.getStartAt()).format(OPEN_AT)};
            case POST_REJECTED -> new Object[]{name};
            default -> new Object[]{KoreanJosa.iGa(name)};
        };
        // 반려는 다시 올리면 또 날 수 있다 — 반려마다 한 줄.
        String key = code == ThreadEventCode.POST_REJECTED ? g.getId() + "-" + System.currentTimeMillis()
                : String.valueOf(g.getId());
        threadEvents.publishPair(g.getMarket().getId(), g.getCreator().getId(), code, g.getId(), g.getGroupBuyNumber(),
                key, args);
    }

    public void notifyCreator(GroupBuy groupBuy, String event) {
        Line line = creatorLine(groupBuy, event);
        if (line != null) {
            publisher.publish(NotificationCommand.toCreator(groupBuy.getCreator().getId(), line.type())
                    .actorType(line.actor()).actorName(line.actorName()).title(line.sentence())
                    .targetType(NotificationTargetType.GROUP_BUY).targetId(groupBuy.getId()).build());
        }
    }

    /** 노출 중지 유지(1226 AG-7) — 인플루언서에게만. 보조 줄은 새 사유다. */
    public void notifyPostHideKept(GroupBuy groupBuy, String reason) {
        publisher.publish(NotificationCommand.toCreator(groupBuy.getCreator().getId(), NotificationType.GROUP_BUY_POST_HIDDEN)
                .actorType(NotificationActorType.OPERATOR).title(title(groupBuy) + " 공구 게시물 노출 중지가 이어져요").body(reason)
                .targetType(NotificationTargetType.GROUP_BUY).targetId(groupBuy.getId()).build());
    }

    public void notifyAdmin(GroupBuy groupBuy, String event) {
        log.info("[group-buy-notify] to=ADMIN event={} groupBuyId={} number={}",
                event, groupBuy.getId(), groupBuy.getGroupBuyNumber());
    }

    private record Line(NotificationType type, NotificationActorType actor, String actorName, String sentence) {
    }

    /** @param emphasis 제목에서 굵게 할 낱말 — 상대 이름 · 결과 낱말. 없으면 null */
    private record SellerLine(NotificationType type, NotificationActorType actor, String actorName, String title,
                              String emphasis, String body) {
    }

    private static SellerLine byCreator(NotificationType type, String creator, String predicate, String body) {
        return new SellerLine(type, NotificationActorType.CREATOR, creator, KoreanJosa.iGa(creator) + predicate, creator, body);
    }

    private static SellerLine byOperator(NotificationType type, String title, String emphasis, String body) {
        return new SellerLine(type, NotificationActorType.OPERATOR, null, title, emphasis, body);
    }

    private static SellerLine bySystem(NotificationType type, String title, String body) {
        return new SellerLine(type, NotificationActorType.SYSTEM, null, title, null, body);
    }

    private static SellerLine sellerLine(GroupBuy g, String event) {
        String t = title(g);
        String creator = g.getCreator().getShowroomName();
        return switch (event) {
            case "POST_SUBMITTED" -> byCreator(NotificationType.GROUP_BUY_POST_SUBMITTED, creator,
                    " 공구 게시물을 올렸어요", t + " · 운영팀 오픈 승인을 기다려요");
            case "OPEN_APPROVED" -> byOperator(NotificationType.GROUP_BUY_POST_APPROVED, "게시물이 승인돼 공구가 오픈돼요", null,
                    t + " · " + KstDates.toKst(g.getStartAt()).format(OPEN_AT_SPACED) + " 오픈");
            case "OPEN_REJECTED" -> byOperator(NotificationType.GROUP_BUY_POST_REJECTED, "게시물이 반려됐어요", "반려",
                    t + " · 인플루언서가 고쳐서 다시 올려요");
            case "POST_HIDDEN" -> byOperator(NotificationType.GROUP_BUY_POST_HIDDEN, "게시물이 노출 중지됐어요", "노출 중지",
                    t + " · 사유를 확인해 주세요");
            case "POST_UNHIDDEN" -> byOperator(NotificationType.GROUP_BUY_POST_UNHIDDEN, "게시물이 다시 노출돼요", null, t);
            case "EXTENSION_ACCEPTED" -> byCreator(NotificationType.GROUP_BUY_EXTENSION_ACCEPTED, creator,
                    " 기간 연장을 수락했어요", t + " · 종료일이 바뀌었어요");
            case "EXTENSION_REJECTED" -> byCreator(NotificationType.GROUP_BUY_EXTENSION_REJECTED, creator,
                    " 기간 연장을 거절했어요", t + " · 원래 종료일에 끝나요");
            case "EXTENSION_EXPIRED" -> bySystem(NotificationType.GROUP_BUY_EXTENSION_EXPIRED,
                    "답이 없어 연장 요청이 거절됐어요", t + " · 원래 종료일에 끝나요");
            case "SUSPENSION_REQUESTED" -> byCreator(NotificationType.GROUP_BUY_SUSPENSION_REQUESTED, creator,
                    " 공구 중단을 요청했어요", t + " · 운영팀이 검토해요");
            case "EARLY_CLOSED", "SUSPENDED" -> byOperator(NotificationType.GROUP_BUY_REQUEST_APPROVED,
                    ("EARLY_CLOSED".equals(event) ? "조기 마감" : "중단") + " 요청이 승인됐어요", null, t);
            case "EARLY_CLOSE_REJECTED", "SUSPENSION_REJECTED" -> byOperator(NotificationType.GROUP_BUY_REQUEST_REJECTED,
                    ("EARLY_CLOSE_REJECTED".equals(event) ? "조기 마감" : "중단") + " 요청이 반려됐어요", "반려",
                    t + " · 사유를 확인해 주세요");
            case "SUSPENSION_NOTICED" -> byOperator(NotificationType.GROUP_BUY_ADMIN_SUSPENSION_NOTICED,
                    "공구 운영팀 중단 예정이에요", "운영팀 중단", t + " · 운영팀 스레드에서 의견을 남겨 주세요");
            case "SUSPENSION_WITHDRAWN" -> byOperator(NotificationType.GROUP_BUY_ADMIN_SUSPENSION_WITHDRAWN,
                    "운영팀 중단 예정이 취소됐어요", null, t + " · 공구가 그대로 이어져요");
            case "SUSPENDED_BY_ADMIN", "SUSPENDED_EMERGENCY" -> byOperator(NotificationType.GROUP_BUY_SUSPENDED_BY_ADMIN,
                    "공구가 운영팀 중단됐어요", "운영팀 중단", t + " · 사유를 확인해 주세요");
            case "OPENED" -> bySystem(NotificationType.GROUP_BUY_OPENED, "공구가 열렸어요", t);
            case "ENDED" -> bySystem(NotificationType.GROUP_BUY_ENDED, "공구가 끝났어요", t);
            default -> null;
        };
    }

    private static Line creatorLine(GroupBuy g, String event) {
        String t = title(g) + " 공구";
        String brand = g.getMarket().getMarketName();
        return switch (event) {
            case "OPEN_APPROVED" -> operator(NotificationType.GROUP_BUY_POST_APPROVED,
                    t + " 게시물이 승인됐어요 · 시작 시각에 공개돼요");
            case "OPEN_REJECTED" -> operator(NotificationType.GROUP_BUY_POST_REJECTED,
                    t + " 게시물이 반려됐어요 · 사유를 확인해 주세요");
            case "POST_HIDDEN" -> operator(NotificationType.GROUP_BUY_POST_HIDDEN, t + " 게시물 노출이 중지됐어요");
            case "POST_UNHIDDEN" -> operator(NotificationType.GROUP_BUY_POST_UNHIDDEN, t + " 게시물 노출 중지가 해제됐어요");
            case "EXTENSION_REQUESTED" -> new Line(NotificationType.GROUP_BUY_EXTENSION_REQUESTED,
                    NotificationActorType.BRAND, brand, KoreanJosa.iGa(brand) + " " + t + " 기간 연장을 요청했어요");
            case "SUSPENSION_REQUESTED" -> new Line(NotificationType.GROUP_BUY_SUSPENSION_REQUESTED,
                    NotificationActorType.BRAND, brand, KoreanJosa.iGa(brand) + " " + t + " 중단을 요청했어요 · 운영팀이 검토해요");
            case "EARLY_CLOSE_REQUESTED" -> new Line(NotificationType.GROUP_BUY_EARLY_CLOSE_REQUESTED,
                    NotificationActorType.BRAND, brand, KoreanJosa.iGa(brand) + " " + t + " 조기 마감을 요청했어요 · 운영팀이 검토해요");
            case "EARLY_CLOSED", "SUSPENDED" -> operator(NotificationType.GROUP_BUY_REQUEST_APPROVED,
                    t + ("EARLY_CLOSED".equals(event) ? "이 조기 마감됐어요" : "이 중단됐어요"));
            case "EARLY_CLOSE_REJECTED", "SUSPENSION_REJECTED" -> operator(NotificationType.GROUP_BUY_REQUEST_REJECTED,
                    t + ("EARLY_CLOSE_REJECTED".equals(event) ? " 조기 마감 요청이 반려됐어요" : " 중단 요청이 반려됐어요"));
            case "SUSPENSION_NOTICED" -> operator(NotificationType.GROUP_BUY_ADMIN_SUSPENSION_NOTICED,
                    t + " 운영팀 중단 예고가 도착했어요 · 의견은 운영팀 채널에 남겨 주세요");
            case "SUSPENSION_WITHDRAWN" -> operator(NotificationType.GROUP_BUY_ADMIN_SUSPENSION_WITHDRAWN,
                    t + " 운영팀 중단 예정이 취소됐어요");
            case "SUSPENDED_BY_ADMIN", "SUSPENDED_EMERGENCY" -> operator(NotificationType.GROUP_BUY_SUSPENDED_BY_ADMIN,
                    t + "이 운영팀에 의해 중단됐어요");
            case "OPENED" -> platform(NotificationType.GROUP_BUY_OPENED, t + "이 오픈됐어요 · 판매가 시작됐어요");
            case "ENDED" -> platform(NotificationType.GROUP_BUY_ENDED, t + "이 종료됐어요 · 주문이 끝나면 정산이 생성돼요");
            default -> null;
        };
    }

    private static Line operator(NotificationType type, String sentence) {
        return new Line(type, NotificationActorType.OPERATOR, null, sentence);
    }

    private static Line system(NotificationType type, String sentence) {
        return new Line(type, NotificationActorType.SYSTEM, null, sentence);
    }

    private static Line platform(NotificationType type, String sentence) {
        return new Line(type, NotificationActorType.PLATFORM, null, sentence);
    }

    private static String title(GroupBuy g) {
        String title = g.getContract() == null ? null : g.getContract().getTitle();
        return title == null || title.isBlank() ? g.getGroupBuyNumber() : title;
    }
}
