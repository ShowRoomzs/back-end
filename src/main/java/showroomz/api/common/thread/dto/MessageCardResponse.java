package showroomz.api.common.thread.dto;

import showroomz.domain.inquiry.type.InquiryBrandCheckCloseReason;
import showroomz.domain.inquiry.type.InquiryBrandCheckState;
import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.message.service.MessageCardReader;
import showroomz.domain.proposal.type.ProposalSendStatus;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.member.common.service.SanctionTermPolicy;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.service.MessageCardReader.AdjustmentCard;
import showroomz.domain.message.service.MessageCardReader.CardView;
import showroomz.domain.message.type.MessageCardActionState;
import showroomz.domain.message.type.MessageCardTone;
import showroomz.domain.message.type.MessageCardType;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 시스템 카드 — <b>파트너센터 · 쇼룸 스튜디오 응답용</b>(36 설계 4절 · 7절).
 *
 * <p>운영자 개인을 가리키는 값이 <b>하나도 없다</b> — 처리자 이름도, 운영자 id도 싣지 않는다. 화면에서 가리는 것으로는
 * 부족하므로 필드 자체를 두지 않는다(§36-4). 어드민 응답은 {@code AdminThreadDto.Card}가 따로 만든다 —
 * 두 DTO를 합치지 않는다.
 *
 * <p>정산 조정 카드(44 이슈 스레드 설계서 5-4)는 {@code detail.adjustment}에 사실을, {@code action}에 버튼 상태
 * ({@code ADJUSTMENT_RESPOND} · 결과 문구 · 뷰어가 지금 답할 수 있는지)를 싣는다.
 */
@Schema(description = "시스템 카드 — 절차의 기록(요청 · 처리 결과). messageType = SYSTEM일 때만 내려온다")
public record MessageCardResponse(
        @Schema(description = "카드 종류 — 계약(CONTRACT_*) · 정산 조정(SETTLEMENT_ADJUSTMENT_* 8종)", example = "CONTRACT_RESEND_REQUEST")
        MessageCardType cardType,
        @Schema(description = "카드 제목", example = "요청 · 서명 안내 다시 받기") String title,
        @Schema(description = "카드 톤 — 조치가 남은 요청은 WARNING, 끝났거나 결과 카드는 NEUTRAL. 정산 조정 카드는 전부 NEUTRAL",
                example = "WARNING")
        MessageCardTone tone,
        @Schema(description = "계약 ID — 계약 상세 링크용", example = "41") Long contractId,
        @Schema(description = "계약번호", example = "CTR-20260813-041") String contractNumber,
        @Schema(description = "공구명", example = "겨울 리페어 크림 공구") String groupBuyTitle,
        @Schema(description = "카드 종류별 내용") Detail detail,
        @Schema(description = "카드의 액션 상태 — 재발송 요청 카드 · 정산 조정 제안 카드(요청 · 다른 금액 제안)만", nullable = true)
        Action action,
        @Schema(description = "[스레드 자동 안내 · cardType = THREAD_EVENT](12-10 2-4) — 이벤트 코드 · 할 일 여부 · 링크 대상. 그 밖의 카드는 null",
                nullable = true)
        EventDetail event,
        @Schema(description = "[연결 요청 수락 · cardType = CONNECTION_REQUEST_ACCEPTED](61 설계서 5-6) — 연결된 스레드의 첫 카드. "
                + "요청 메시지 · 첨부 · 보낸 때 · 수락 때. 그 밖의 카드는 null", nullable = true)
        ConnectionRequestDetail connectionRequest,
        @Schema(description = "[제안서 카드 · PROPOSAL_*] 사본 요약 + 상태 줄 · [연결 요청 수락 첫 카드] 붙은 제안서(없으면 null)(61 설계서 5-6)",
                nullable = true)
        ProposalDetail proposal) {

    @Schema(name = "ProposalCardDetail", description = "제안서 카드 — 요약은 지금 내용(보낸 뒤 고쳤으면 고친 내용), 상태는 지금 보낸 건에서. 회색 한 줄(수락 · 거절 · 취소 · 수정 PROPOSAL_MODIFIED)은 state 가 없다")
    public record ProposalDetail(
            @Schema(example = "88") Long sendId,
            @Schema(example = "12") Long proposalId,
            @Schema(description = "제안서 이름 — 담은 상품으로 만든다", example = "수분 크림 60ml 외 2종 공구 제안") String name,
            @Schema(example = "3") Integer productCount,
            @Schema(description = "판매 방식 — 옛 카드는 null(쇼룸에서 판매)", nullable = true) ProposalSaleMethod saleMethod,
            @Schema(description = "희망 공구 기간 — 브랜드가 적은 글", example = "1월 12일 ~ 1월 18일 (7일)") String periodText,
            @Schema(description = "회색 한 줄의 주어 — 수락 · 거절은 쇼룸명, 취소 · 수정은 브랜드명", nullable = true) String responderName,
            @Schema(description = "상태 줄 · 버튼 — 제안서 카드 · 첫 카드에만", nullable = true) State state) {

        public static ProposalDetail of(MessageCardPayload.ProposalSendCard c, MessageCardReader.ProposalCardState st) {
            if (c == null && st == null) {
                return null;
            }
            State state = st == null ? null : new State(st.status(), st.replyDeadlineAt(), st.respondedAt(), st.canRespond(),
                    st.canCancel(), st.canCreateContract(), st.replyUntilClosed(), st.snapshotId(), st.contentModifiedAt());
            return c == null ? new ProposalDetail(st.sendId(), null, null, null, null, null, null, state)
                    : new ProposalDetail(c.sendId(), c.proposalId(), c.name(), c.productCount(), c.saleMethod(), c.periodText(), c.responderName(), state);
        }
    }

    @Schema(name = "ProposalCardState")
    public record State(
            @Schema(description = "PENDING · ACCEPTED · REJECTED · EXPIRED · CANCELED — 기한이 지났는데 배치가 아직이면 EXPIRED") ProposalSendStatus status,
            @Schema(description = "회신 기한(「MM.DD까지」 — FE 가 KST 로)") LocalDateTime replyDeadlineAt,
            @Schema(nullable = true) LocalDateTime respondedAt,
            @Schema(description = "[스튜디오] [거절] [수락] 버튼") boolean canRespond,
            @Schema(description = "[파트너센터] 「보내기 취소」") boolean canCancel,
            @Schema(description = "[파트너센터] [이 조건으로 계약 작성] — 공구 전용 링크로 판매하는 제안은 false") boolean canCreateContract,
            @Schema(description = "회신 기한이 「링크를 닫을 때까지」인가 — true 면 「마감 전까지」") boolean replyUntilClosed,
            @Schema(description = "지금 내용의 사본 번호 — 수락할 때 그대로 보낸다", example = "512") Long snapshotId,
            @Schema(description = "보낸 뒤 브랜드가 내용을 고친 때 — 카드 오른쪽 위 「12.15 수정」. 없으면 null", nullable = true) LocalDateTime contentModifiedAt) {
    }

    @Schema(name = "ConnectionRequestCardDetail", description = "연결 요청 수락 첫 카드 — 「MM.DD ○○님이 연결 요청을 수락했어요」")
    public record ConnectionRequestDetail(
            @Schema(description = "연결 요청 id", example = "31") Long requestId,
            @Schema(description = "요청 메시지 — 없으면 null", nullable = true) String message,
            @Schema(description = "요청 첨부 — 받기는 GET /v1/{seller|creator}/connection-requests/attachments/{attachmentId}/download")
            java.util.List<AttachmentItem> attachments,
            @Schema(description = "요청 보낸 시각") LocalDateTime requestedAt,
            @Schema(description = "수락 시각") LocalDateTime acceptedAt,
            @Schema(description = "브랜드명", example = "퓨어랩") String brandName,
            @Schema(description = "쇼룸명", example = "뷰티 소연") String showroomName) {

        public static ConnectionRequestDetail of(MessageCardPayload.ConnectionRequestCard c) {
            return c == null ? null : new ConnectionRequestDetail(c.requestId(), c.message(),
                    c.attachments() == null ? java.util.List.of() : c.attachments().stream()
                            .map(a -> new AttachmentItem(a.attachmentId(), a.name(), a.sizeBytes(), a.contentType())).toList(),
                    c.requestedAt(), c.acceptedAt(), c.brandName(), c.showroomName());
        }
    }

    @Schema(name = "ConnectionRequestCardAttachment")
    public record AttachmentItem(Long attachmentId,
                                 @Schema(example = "브랜드소개서.pdf") String name,
                                 @Schema(example = "2483011") Long sizeBytes,
                                 @Schema(example = "application/pdf") String contentType) {
    }

    @Schema(name = "ThreadEventDetail", description = "스레드 자동 안내 — 금액 · 계좌 · 세금 수치 없음. 콘텐츠 초안 회신(E16)만 보는 쪽마다 문장이 다르다")
    public record EventDetail(
            @Schema(description = "이벤트 코드(ThreadEventCode)", example = "SETTLEMENT_CONFIRMED") String eventCode,
            @Schema(description = "기획 표 번호(E1 ~ E16) — 운영팀 채널 안내는 null", nullable = true) String eventNumber,
            @Schema(description = "보는 쪽에 할 일이 남은 안내 — true 만 안 읽음 수에 든다. 상대의 할 일이면 false") boolean actionable,
            @Schema(description = "안내 문장(보는 쪽 기준)", example = "「겨울 보습 라인」 정산이 확정됐어요") String text,
            @Schema(description = "링크 대상 — CONTRACT · GROUP_BUY · SETTLEMENT · CHANGE_REQUEST(어드민 응답만 — 변경 요청 id). 그 밖의 운영팀 채널 안내는 null", nullable = true) String linkType,
            @Schema(description = "링크 대상 id", nullable = true) Long linkId,
            @Schema(description = "링크 대상 표기 번호(계약번호 · 공구번호 · 정산번호)", nullable = true) String linkNumber,
            @Schema(description = "대상 이름 — 문장 앞에 나오는 공구 이름과 같은 글자(콘텐츠 초안 회신은 문장이 초안 이름을 말하므로 계약 이름만 따로 온다). 운영팀 채널 안내는 null", example = "겨울 보습 라인 공구", nullable = true)
            String targetName,
            @Schema(description = "[정산 조정 요청] 이슈 스레드 id — 있으면 정산 상세 대신 이 스레드로 잇는다. 그 밖은 null", example = "318", nullable = true)
            Long issueThreadId) {

        /** @param viewer 보는 쪽 — 어드민은 null(공통 문장 · 어느 쪽이든 할 일이면 true) */
        public static EventDetail of(MessageCardPayload.ThreadEvent event, ParticipantType viewer) {
            if (event == null) {
                return null;
            }
            boolean adminOnlyLink = viewer != null && MessageCardPayload.ThreadEvent.CHANGE_REQUEST.equals(event.linkType());
            return new EventDetail(event.eventCode(), event.eventNumber(), event.actionableFor(viewer), event.textFor(viewer),
                    adminOnlyLink ? null : event.linkType(), adminOnlyLink ? null : event.linkId(), event.linkNumber(),
                    event.targetName(), event.issueThreadId());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(
            @Schema(description = "[재발송 요청] 요청자 — SELLER(브랜드) · CREATOR(인플루언서)", example = "CREATOR")
            String requesterType,
            @Schema(description = "[재발송 요청] 요청자 이름(브랜드명 · 쇼룸명)", example = "뷰티 소연") String requesterName,
            @Schema(description = "[재발송 요청] 요청 시각", example = "2026-08-14T08:50:00") LocalDateTime requestedAt,
            @Schema(description = "[운영팀 취소] 사유 — 사유 라벨 + 운영자가 적은 메모", example = "공구 일정 변경 — 조건 재협의")
            String reasonLabel,
            @Schema(description = "[운영팀 취소] 처리 시각", example = "2026-08-14T10:40:00") LocalDateTime processedAt,
            @Schema(description = "[운영팀 취소] 양측 통지 여부", example = "true") Boolean notifiedBothParties,
            @Schema(description = "[정산 조정] 카드의 사실 — 정산 조정 카드에만") AdjustmentDetail adjustment,
            @Schema(description = "[이용 정지 · 해제] 사유 코드 · 라벨 · 상세 · 지급 정지 여부 — 1017 이후 카드에만(옛 카드는 reasonLabel 한 줄). "
                    + "정지 카드는 정지 기간 · 이의 신청 기한도(1021 이후)")
            SanctionDetail sanction,
            @Schema(description = "[취소 · 해지 동의 확인 · 해지 결과 · 운영팀 중단 예고] 안내 카드의 사실(1021) — 버튼 없음 · 답글로 의견")
            NoticeDetail notice,
            @Schema(description = "[상품 다시 진열 · cardType = PRODUCT_RELISTED] 처리한 상품 — 처리 시각은 processedAt", nullable = true)
            ProductDetail product,
            @Schema(description = "[소비자 문의 확인 · cardType = CONSUMER_INQUIRY_CHECK](68 계획 AK-44)", nullable = true)
            InquiryCheckDetail inquiryCheck,
            @Schema(description = "[공지 · cardType = OPERATOR_BROADCAST](68 계획 AJ-52) — 제목은 카드의 title, 첨부는 메시지의 attachments", nullable = true)
            BroadcastDetail broadcast) {

        public Detail(String requesterType, String requesterName, LocalDateTime requestedAt, String reasonLabel,
                      LocalDateTime processedAt, Boolean notifiedBothParties, AdjustmentDetail adjustment, SanctionDetail sanction,
                      NoticeDetail notice) {
            this(requesterType, requesterName, requestedAt, reasonLabel, processedAt, notifiedBothParties, adjustment, sanction,
                    notice, null, null, null);
        }
    }

    @Schema(name = "BroadcastCardDetail", description = "운영팀 공지의 내용")
    public record BroadcastDetail(
            @Schema(description = "[어드민] 전체 메시지 id — 파트너센터 · 스튜디오에는 없다", nullable = true) Long broadcastId,
            @Schema(description = "내용 — 줄바꿈 그대로") String content) {
    }

    /**
     * 「소비자 문의 확인」 카드(68 계획 AK-44). 소비자의 이름 · 연락처는 없다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "InquiryCheckCardDetail", description = "소비자 문의 확인 — 답은 메시지 전송 API에 이 카드의 messageId를 `replyToMessageId`로 넣어 한 번 보낸다")
    public record InquiryCheckDetail(
            @Schema(description = "[어드민] 1:1 문의 id — 파트너센터에는 없다", nullable = true) Long inquiryId,
            @Schema(example = "ORD-24162") String orderNumber,
            @Schema(description = "공구 이름", nullable = true) String groupBuyTitle,
            @Schema(description = "그 주문의 이 브랜드 상품") java.util.List<InquiryCheckItem> items,
            @Schema(description = "운영자가 쓴 글") String body,
            @Schema(description = "REQUESTED([답변 쓰기]) · ANSWERED(「답변함」) · CLOSED(답하지 않아도 됨)", example = "REQUESTED")
            InquiryBrandCheckState state,
            @Schema(nullable = true) LocalDateTime answeredAt,
            @Schema(description = "CLOSED일 때 — CONSUMER_ANSWERED(「운영팀이 소비자에게 답변했어요. 답변하지 않아도 돼요.」) · "
                    + "INQUIRY_DELETED(소비자가 문의를 지움)", nullable = true) InquiryBrandCheckCloseReason closeReason) {

        public static InquiryCheckDetail of(MessageCardReader.InquiryCheckCardState c, boolean admin) {
            MessageCardPayload.InquiryCheckCard s = c.snapshot();
            return new InquiryCheckDetail(s == null || !admin ? null : s.inquiryId(), s == null ? null : s.orderNumber(),
                    s == null ? null : s.groupBuyTitle(), s == null || s.items() == null ? java.util.List.of() : s.items().stream()
                            .map(i -> new InquiryCheckItem(i.deliveryGroupId(), i.productName(), i.optionName(), i.quantity())).toList(),
                    s == null ? null : s.body(), c.state(), c.answeredAt(), c.closeReason());
        }
    }

    @Schema(name = "InquiryCheckCardItem")
    public record InquiryCheckItem(
            @Schema(description = "주문 상세로 가는 id — 파트너센터 판매 관리의 하위주문", example = "412") Long deliveryGroupId,
            @Schema(example = "데일리 선크림 50ml") String productName,
            @Schema(nullable = true) String optionName,
            @Schema(example = "1") Integer quantity) {
    }

    @Schema(name = "ProductCardDetail", description = "상품 처리 결과 카드의 상품 — 처리할 때의 이름")
    public record ProductDetail(
            @Schema(example = "1024") Long productId,
            @Schema(example = "수분진정 세럼 30ml") String name,
            @Schema(description = "상품번호", nullable = true) String number) {

        public static ProductDetail of(MessageCardPayload.ProductCard p) {
            return p == null ? null : new ProductDetail(p.productId(), p.name(), p.number());
        }
    }

    /**
     * 안내 카드(1021 설계서 1-6 · 2-3). 「동의하시면 이 채널에 답해 주세요」 · 「통지만으로 판매는 멈추지 않습니다」 같은 고정 문구는 FE 가 {@code kind}로 고른다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoticeDetail(
            @Schema(description = "CANCEL(계약 취소 동의) · TERMINATE(계약 해지 동의 · 해지 결과) · ADMIN_SUSPENSION(운영팀 중단 예고)",
                    example = "TERMINATE") String kind,
            @Schema(description = "당사자에게 그대로 보이는 설명 — 요청 메모 · 해지 설명 · 통지 본문") String body,
            @Schema(description = "[해지 결과] 생성된 공구가 함께 종료됐는가") Boolean groupBuyClosed,
            Long groupBuyId,
            @Schema(example = "GRB-20260901-012") String groupBuyNumber,
            @Schema(description = "[운영팀 중단] 근거 호", example = "ART17_1_LAW") String reasonClause,
            @Schema(description = "[운영팀 중단] 근거 호 라벨") String reasonClauseLabel,
            @Schema(description = "[운영팀 중단] 중단 예정 시각") LocalDateTime executeScheduledAt,
            @Schema(description = "[운영팀 중단] 이의 신청 · 의견 기한 — 양측 같은 기한") LocalDateTime appealDeadlineAt,
            @Schema(description = "[운영팀 중단] 상대 당사자에게도 같은 통지가 갔는가") Boolean counterpartyNoticed,
            @Schema(description = "[운영팀 중단] 이 채널의 상대 당사자 — SELLER(브랜드) · CREATOR(인플루언서). 상대에게 통지가 가지 않았거나 "
                    + "옛 카드면 null", example = "SELLER", nullable = true) String counterpartyType,
            @Schema(description = "[운영팀 중단] 상대 당사자 이름(브랜드명 · 쇼룸명) — 「브랜드(퓨어랩)에도 같은 통지가 갔습니다」. 옛 카드면 null",
                    example = "퓨어랩", nullable = true) String counterpartyName,
            @Schema(description = "[해지 동의] 계약 체결일", nullable = true) LocalDateTime contractEstablishedAt,
            @Schema(description = "[해지 동의] 해지 사유 코드", example = "MUTUAL_AGREEMENT", nullable = true) String reasonCode,
            @Schema(description = "[해지 동의] 공구의 지금 상태 — 공구가 아직 만들어지지 않았으면 없음", example = "READY", nullable = true)
            GroupBuyStatus groupBuyStatus,
            @Schema(description = "[해지 동의] 공구 상태 이름", example = "준비 완료", nullable = true) String groupBuyStatusLabel,
            @Schema(description = "[해지 동의] 공구 시작 시각", nullable = true) LocalDateTime groupBuyStartAt) {

        /** @param state 공구의 지금 상태 — 해지 동의 카드만, 그 밖은 null */
        public static NoticeDetail of(MessageCardPayload.Notice n, MessageCardReader.GroupBuyCardState state) {
            return n == null ? null : new NoticeDetail(n.kind(), n.body(), n.groupBuyClosed(), n.groupBuyId(),
                    n.groupBuyNumber(), n.reasonClause(), n.reasonClauseLabel(), n.executeScheduledAt(),
                    n.appealDeadlineAt(), n.counterpartyNoticed(), n.counterpartyType(), n.counterpartyName(),
                    n.contractEstablishedAt() != null || state == null ? n.contractEstablishedAt()
                            : state.contractEstablishedAt(), n.reasonCode(),
                    state == null ? null : state.status(), state == null ? null : state.status().getLabel(),
                    state == null ? null : state.startAt());
        }
    }

    /**
     * 계정 이용 정지 · 해제 카드의 사실(ui-partner-15 S7 · ui-studio-13 S8). 차단 · 계속 이용 목록은 {@code memberType}별 고정 문구라 FE 가 든다.
     * 정산 줄 — {@code payoutHeld = true} 「정산은 확정까지 진행되며, 정지가 풀리면 다음 영업일에 지급됩니다」 · false 「이번 사유는 지급에 영향이 없습니다」.
     *
     * <p>정지 기간 · 이의 신청 기한(1021 설계서 7-2 · 스튜디오 S8 「정지 기간 2026.10.08 14:20 ~ 2026.10.22 00:00 (14일)」 · 「이의 신청 기한
     * 2026.10.13까지」)은 정지 카드 스냅샷에서 읽는다 — 기간 시작은 카드의 {@code processedAt}. 1021 이전 정지 카드 · 해제 카드에는 없다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SanctionDetail(
            @Schema(description = "BRAND · CREATOR", example = "BRAND") String memberType,
            @Schema(description = "정지 사유 코드(정지 카드) · 해제 사유 코드(해제 카드)", example = "SETTLEMENT_INFO_MISMATCH") String reasonCode,
            @Schema(example = "정산 정보 불일치") String reasonLabel,
            @Schema(description = "상세 사유 · 해제 메모 — 운영자가 적은 경우만") String reasonDetail,
            @Schema(description = "[정지 카드] 지급 정지 사유인가") Boolean payoutHeld,
            @Schema(description = "[정지 카드] 정지 종료일(포함) — 기간 없는 정지 · 1021 이전 카드 · 해제 카드는 없음",
                    example = "2026-10-21", nullable = true) LocalDate endsOn,
            @Schema(description = "[정지 카드] 자동 해제 시각 = 종료일 다음 날 00:00 — 「~ 2026.10.22 00:00」. 종료일이 없으면 없음",
                    example = "2026-10-22T00:00:00", nullable = true) LocalDateTime autoReleaseAt,
            @Schema(description = "[정지 카드] 정지 기간(일) — 정지일(processedAt 의 날짜) · 종료일 포함 「(14일)」. 종료일이 없으면 없음",
                    example = "14", nullable = true) Integer periodDays,
            @Schema(description = "[정지 카드] 이의 신청 기한 — 통지 + N영업일 23:59:59 · 정지 시점 스냅샷(기한 뒤에도 접수한다). "
                    + "1021 이전 카드 · 해제 카드는 없음", example = "2026-10-13T23:59:59", nullable = true)
            LocalDateTime appealDeadlineAt) {

        /** @param processedAt 카드의 처리 시각 — 정지 카드면 정지 시각(기간 일수의 시작일) */
        public static SanctionDetail of(MessageCardPayload.Sanction s, LocalDateTime processedAt) {
            return s == null ? null
                    : new SanctionDetail(s.memberType(), s.reasonCode(), s.reasonLabel(), s.reasonDetail(), s.payoutHeld(),
                    s.endsOn(), SanctionTermPolicy.autoReleaseAt(s.endsOn()),
                    SanctionTermPolicy.periodDays(processedAt, s.endsOn()), s.appealDeadlineAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "정산 조정 카드의 사실(생성 시점 스냅샷) — 카드 종류마다 채워지는 칸이 다르다")
    public record AdjustmentDetail(
            Long settlementId,
            @Schema(example = "STL-2609-006") String settlementNumber,
            Long groupBuyId,
            Long adjustmentId,
            @Schema(description = "[요청 · 제안 · 동의 · 반대] 제안 id") Long proposalId,
            @Schema(description = "[요청 · 제안 · 동의 · 반대] 몇 번째 제안") Integer seq,
            @Schema(description = "[요청 · 제안] 제안자 — SELLER · CREATOR") String proposerType,
            @Schema(description = "[요청 · 제안] 제안자 이름(브랜드명 · 쇼룸명)") String proposerName,
            @Schema(description = "원래 리워드(공급가)") Long originalRewardAmount,
            @Schema(description = "[요청 · 제안 · 동의 · 반대] 제안 리워드(공급가)") Long rewardAmount,
            @Schema(description = "[요청 · 제안] 사유 — 다른 금액 제안은 없을 수 있다") String reason,
            @Schema(description = "[개설 · 요청 · 제안 · D-1] 합의 기한") LocalDateTime deadlineAt,
            @Schema(description = "[동의 · 반대] 응답한 쪽") String responderType,
            @Schema(description = "[동의 · 반대] 응답한 쪽 이름") String responderName,
            @Schema(description = "[동의 · 반대] 응답 시각") LocalDateTime respondedAt,
            @Schema(description = "[합의 · 만료] 확정 리워드") Long finalRewardAmount,
            @Schema(description = "[합의] 동의한 쪽 — [철회] 카드는 1릴리스 동안 철회한 쪽도 여기에 담긴다(`withdrawnByType` 를 쓴다)")
            String agreedByType,
            @Schema(description = "[합의] 동의한 쪽 이름") String agreedByName,
            @Schema(description = "[합의 · 만료 · 철회] 종료 시각") LocalDateTime closedAt,
            @Schema(description = "[철회] 요청을 철회한 쪽 — SELLER · CREATOR(58 계획 5-10)") String withdrawnByType,
            @Schema(description = "[철회] 철회한 쪽 이름") String withdrawnByName) {

        public static AdjustmentDetail of(MessageCardPayload.Adjustment s) {
            return of(s, null);
        }

        /** 철회 카드면 스냅샷의 「동의한 쪽」 칸에 담긴 철회 주체를 전용 필드로도 낸다. */
        public static AdjustmentDetail of(MessageCardPayload.Adjustment s, MessageCardType cardType) {
            boolean withdrawn = cardType == MessageCardType.SETTLEMENT_ADJUSTMENT_WITHDRAWN;
            return s == null ? null : new AdjustmentDetail(s.settlementId(), s.settlementNumber(), s.groupBuyId(),
                    s.adjustmentId(), s.proposalId(), s.seq(), s.proposerType(), s.proposerName(),
                    s.originalRewardAmount(), s.rewardAmount(), s.reason(), s.deadlineAt(), s.responderType(),
                    s.responderName(), s.respondedAt(), s.finalRewardAmount(), s.agreedByType(), s.agreedByName(),
                    s.closedAt(), withdrawn ? s.agreedByType() : null, withdrawn ? s.agreedByName() : null);
        }
    }

    public record Action(
            @Schema(description = "액션 종류 — RESEND_NOTICE(재발송 요청) · ADJUSTMENT_RESPOND(정산 조정 제안)", example = "RESEND_NOTICE")
            String type,
            @Schema(description = "PENDING(조치 전 · 응답 대기) · DONE(처리됨 · 응답됨) · CLOSED(닫힘 · 응답 없이 만료 · 요청 철회)",
                    example = "PENDING") MessageCardActionState state,
            @Schema(description = "알림 전송 시각 · 제안 응답 시각 — DONE일 때", example = "2026-08-14T08:55:00", nullable = true)
            LocalDateTime doneAt,
            @Schema(description = "[정산 조정] 결과 문구 — 「동의」 · 「반대」 · 「다른 금액 제안으로 응답됨」 · 「기한 만료」 · 「요청 철회」"
                    + "(CLOSED 는 협의가 철회로 끝났으면 「요청 철회」, 그 밖은 「기한 만료」)", nullable = true)
            String resultLabel,
            @Schema(description = "[정산 조정] 뷰어가 지금 이 카드에 답할 수 있는가 — 최신 제안 ∧ 동의 · 반대 · 다른 금액 제안 중 하나라도 가능. "
                    + "버튼 종류는 GET …/threads/{threadId}/adjustment 의 permissions", example = "false")
            boolean respondable) {
    }

    /**
     * @param viewer 보는 쪽 — 자동 안내의 문장 · 할 일 · 톤을 고른다
     * @param respondableProposalId 뷰어가 지금 답할 수 있는 제안 id — 이 카드가 그 제안의 카드면 {@code respondable = true}
     */
    public static MessageCardResponse from(CardView view, Long respondableProposalId, ParticipantType viewer) {
        if (view == null) {
            return null;
        }
        AdjustmentCard adjustment = view.adjustment();
        if (adjustment != null) {
            Action action = adjustment.actionState() == null ? null
                    : new Action(ADJUSTMENT_RESPOND, adjustment.actionState(), adjustment.respondedAt(),
                    adjustment.resultLabel(), respondableProposalId != null
                    && respondableProposalId.equals(adjustment.proposalId()));
            return new MessageCardResponse(view.cardType(), view.title(), view.tone(), view.contractId(),
                    view.contractNumber(), view.groupBuyTitle(),
                    new Detail(null, null, null, null, null, null,
                            AdjustmentDetail.of(adjustment.snapshot(), view.cardType()), null, null),
                    action, null, null, null);
        }
        if (view.event() != null) {
            EventDetail event = EventDetail.of(view.event(), viewer);
            return new MessageCardResponse(view.cardType(), event.text() == null ? view.title() : event.text(),
                    event.actionable() ? MessageCardTone.WARNING : MessageCardTone.NEUTRAL, null, null, null,
                    new Detail(null, null, null, null, null, null, null, null, null), null, event, null, null);
        }
        if (view.connectionRequest() != null || view.proposalSend() != null || view.proposalState() != null) {
            return new MessageCardResponse(view.cardType(), view.title(), view.tone(), null, null, null,
                    new Detail(null, null, null, null, null, null, null, null, null), null, null,
                    ConnectionRequestDetail.of(view.connectionRequest()),
                    ProposalDetail.of(view.proposalSend(), view.proposalState()));
        }
        boolean resend = view.cardType() == MessageCardType.CONTRACT_RESEND_REQUEST;
        Detail detail = resend
                ? new Detail(view.requesterType(), view.requesterName(), view.requestedAt(), null, null, null, null, null, null)
                : view.notice() != null
                ? new Detail(view.requesterType(), view.requesterName(), view.requestedAt(), view.reasonLabel(),
                        view.processedAt(), null, null, null, NoticeDetail.of(view.notice(), view.groupBuyState()))
                : view.product() != null
                ? new Detail(null, null, null, null, view.processedAt(), null, null, null, null, ProductDetail.of(view.product()), null, null)
                : view.inquiryCheck() != null
                ? new Detail(null, null, null, null, null, null, null, null, null, null, InquiryCheckDetail.of(view.inquiryCheck(), false), null)
                : view.broadcast() != null
                ? new Detail(null, null, null, null, view.processedAt(), null, null, null, null, null, null,
                        new BroadcastDetail(null, view.broadcast().content()))
                : new Detail(null, null, null, view.reasonLabel(), view.processedAt(), true, null,
                        SanctionDetail.of(view.sanction(), view.processedAt()), null);
        Action action = view.actionState() == null ? null
                : new Action(RESEND_NOTICE, view.actionState(), view.doneAt(), null, false);
        return new MessageCardResponse(view.cardType(), view.title(), view.tone(), view.contractId(),
                view.contractNumber(), view.groupBuyTitle(), detail, action, null, null, null);
    }

    public static final String RESEND_NOTICE = "RESEND_NOTICE";
    public static final String ADJUSTMENT_RESPOND = "ADJUSTMENT_RESPOND";
}
