package showroomz.api.admin.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.cs.type.CsCategory;
import showroomz.global.dto.PaginationInfo;

import java.time.LocalDateTime;
import java.util.List;

/** §17 어드민 1:1 문의 응답·요청 스키마. */
public class AdminInquiryDto {

    @Getter
    @Builder
    @Schema(description = "목록 행 (§17-2 컬럼 7종)")
    public static class ListItem {
        @Schema(description = "문의 ID", example = "21")
        private Long inquiryId;
        @Schema(description = "유형 코드", example = "DELIVERY")
        private CsCategory type;
        @Schema(description = "유형 명", example = "배송")
        private String typeName;
        @Schema(description = "문의 내용 — 목록은 한 줄 말줄임으로 표시한다(제목 필드 없음)")
        private String content;
        @Schema(description = "작성자 — 실명은 가운데 가림(AF-2) · 실명이 없으면 닉네임", example = "오*아")
        private String writerName;
        @Schema(description = "접수일시", example = "2026-07-15T11:20:00")
        private LocalDateTime createdAt;
        @Schema(description = "답변일시 — 미답변이면 null", example = "2026-07-16T10:12:00")
        private LocalDateTime answeredAt;
        @Schema(description = "경과 — 모든 행에 값이 있다. 미답변이면 현재까지, 답변 건이면 접수→답변 소요", example = "3일 2h")
        private String elapsedText;
        @Schema(description = "`overdue`와 같은 값 — 아직 다시 만들지 않은 화면용", example = "true")
        private boolean slaExceeded;
        @Schema(description = "답변 기한 — 보통 문의는 영업일 24시간(금 12:20 접수 → 월 12:20), 반려 이의 · 정지 소명은 접수 + 3영업일 23:59:59")
        private LocalDateTime dueAt;
        @Schema(description = "미답변인데 기한이 지났는가", example = "false")
        private boolean overdue;
        @Schema(description = "처리 결과 통지 기한 — 접수 + 10영업일(수정요청 C). 소명 문의는 null", nullable = true)
        private LocalDateTime resultDueAt;
        @Schema(description = "상태", example = "WAITING")
        private InquiryStatus status;
        @Schema(description = "계정 이용 정지 소명 문의 — true 면 typeName 이 「계정 이용 정지」다. 유형 탭 집계는 계정(ACCOUNT)에 들어간다",
                example = "false")
        private boolean sanctionAppeal;
        @Schema(description = "연결된 반품·교환(68 계획 · AJ-3) — 반려 이의면 값이 있다", nullable = true, example = "88")
        private Long claimId;
        @Schema(description = "참조 주문번호(68 계획 · AJ-3)", nullable = true, example = "ORD-24147")
        private String orderNumber;
        @Schema(description = "구분(68 계획 · AJ-26 ②) — CLAIM_DISPUTE(반품·교환 이의) · SANCTION_APPEAL(이용 정지 의견) · GENERAL", example = "GENERAL")
        private String kind;
    }

    @Getter
    @Builder
    @Schema(description = "상태 탭 건수 — 유형·검색어 필터는 반영하고 상태 조건만 제외한 값")
    public static class StatusCounts {
        @Schema(description = "접수(미답변)", example = "2")
        private long waiting;
        @Schema(description = "답변완료", example = "4")
        private long answered;
        @Schema(description = "전체", example = "6")
        private long all;
    }

    @Getter
    @Builder
    @Schema(description = "목록 응답")
    public static class ListResponse {
        private List<ListItem> content;
        private PaginationInfo pageInfo;
        @Schema(description = "상태 탭 건수 — 툴바의 `총 N건 · 미답변 N건`도 이 값으로 그린다")
        private StatusCounts statusCounts;
    }

    @Getter
    @Builder
    @Schema(description = "GNB 배지용 미답변 건수 (§17-7)")
    public static class SummaryResponse {
        @Schema(description = "미답변(접수) 건수", example = "2")
        private long unansweredCount;
    }

    @Getter
    @Builder
    @Schema(description = "유형 필터 옵션 (§17-2-1)")
    public static class TypeOption {
        @Schema(example = "DELIVERY")
        private CsCategory code;
        @Schema(example = "배송")
        private String label;
    }

    @Getter
    @Builder
    @Schema(description = "문의 스레드 메시지 (§17-3)")
    public static class ThreadMessage {
        @Schema(description = "USER(소비자) / OPERATOR(운영자)", example = "USER")
        private String role;
        @Schema(description = "작성자명", example = "김민서")
        private String authorName;
        @Schema(example = "2026-07-16T10:12:00")
        private LocalDateTime sentAt;
        private String content;
        @Schema(description = "첨부 사진 — 소비자 메시지에만 존재하며 최대 5장 (§17-5)")
        private List<String> imageUrls;
    }

    @Getter
    @Builder
    @Schema(description = "처리 이력 1건 — 문의 접수 / 답변 등록, 시간 역순")
    public static class HistoryEvent {
        @Schema(description = "RECEIVED / ANSWERED", example = "RECEIVED")
        private String event;
        @Schema(example = "2026-07-16T10:12:00")
        private LocalDateTime occurredAt;
        @Schema(example = "소비자(김민서)")
        private String actorLabel;
    }

    @Getter
    @Builder
    @Schema(description = "상세 응답 (§17-3)")
    public static class DetailResponse {
        @Schema(description = "연결된 건의 요약(68 계획 · AJ-27) — 번호마다 화면에 보일 내용. 없는 건 null", nullable = true)
        private Linked linked;
        @Schema(example = "21")
        private Long inquiryId;
        @Schema(description = "문의번호", example = "INQ-20260716-021")
        private String inquiryNumber;
        @Schema(example = "CANCEL_EXCHANGE_RETURN")
        private CsCategory type;
        @Schema(example = "취소/교환/반품")
        private String typeName;
        @Schema(example = "WAITING")
        private InquiryStatus status;
        @Schema(description = "`overdue`와 같은 값 — 아직 다시 만들지 않은 화면용", example = "false")
        private boolean slaExceeded;
        @Schema(description = "답변 기한 — 보통 문의는 영업일 24시간(금 12:20 접수 → 월 12:20), 반려 이의 · 정지 소명은 접수 + 3영업일 23:59:59")
        private LocalDateTime dueAt;
        @Schema(description = "미답변인데 기한이 지났는가", example = "false")
        private boolean overdue;
        @Schema(description = "처리 결과 통지 기한 — 접수 + 10영업일(수정요청 C · 소비자 불만 · 분쟁 처리 기한)", nullable = true)
        private LocalDateTime resultDueAt;
        @Schema(description = "처리 경과 통지 시각 — 접수 + 3영업일 미답변이면 시스템이 소비자에게 1회 알린다", nullable = true)
        private LocalDateTime progressNoticedAt;
        @Schema(description = "소비자 회원 ID — 회원 상세 링크용", example = "108")
        private Long userId;
        @Schema(description = "작성자 — 실명은 가운데 가림(AF-2) · 실명이 없으면 닉네임", example = "오*아")
        private String userName;
        @Schema(description = "참조 주문 ID — 선택값이라 없으면 null (화면에서는 `—`)", example = "456")
        private Long orderId;
        @Schema(description = "반려 이의 대상 클레임 ID — 앱 「이의 제기」로 쓴 문의만, 아니면 null. 반품·교환 상세(06b)로 가는 링크용",
                example = "3008")
        private Long claimId;
        @Schema(description = "계정 이용 정지 소명 문의 — 앱 정지 안내 시트의 「1:1 문의로 이의 신청」으로 쓴 문의. "
                + "정지 해제는 소비자 상세(userId)에서만 한다", example = "false")
        private boolean sanctionAppeal;
        @Schema(description = "소명 대상 정지 id — 소명 문의만, 아니면 null", example = "12")
        private Long sanctionId;
        @Schema(description = "운임 환급 계좌 안내 대상 환불 건 — 「환불 계좌 안내」 문의만, 아니면 null. 환불 관리 송금 항목(06c M3) 바로가기용"
                + "(1021 설계서 4-5)", example = "905")
        private Long refundTaskId;
        @Schema(description = "접수일시", example = "2026-07-16T10:12:00")
        private LocalDateTime createdAt;
        @Schema(description = "소비자가 내용을 고친 시각 — 고친 적이 없으면 null", nullable = true)
        private LocalDateTime contentModifiedAt;
        @Schema(description = "지금 내용의 판 — 답변 등록 때 `readVersionAt`으로 그대로 보낸다")
        private LocalDateTime versionAt;
        @Schema(description = "답변일시 — 미답변이면 null")
        private LocalDateTime answeredAt;
        @Schema(description = "경과 값", example = "2일 4h")
        private String elapsedText;
        @Schema(description = "경과 라벨 — 접수: 미답변 경과 / 답변완료: 응답 소요", example = "미답변 경과")
        private String elapsedLabel;
        @Schema(description = "처리자 — 답변완료 상태에서만 값이 있다", example = "김운영")
        private String operatorName;
        private List<ThreadMessage> thread;
        private List<HistoryEvent> history;
        @Schema(description = "현재 탭·필터 기준 이전 문의 ID")
        private Long prevInquiryId;
        @Schema(description = "현재 탭·필터 기준 다음 문의 ID")
        private Long nextInquiryId;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "답변 등록 요청 (§17-4) — 소비자에게 가공 없이 그대로 노출된다")
    public static class AnswerRequest {

        @NotBlank(message = "답변 내용을 입력해주세요.")
        @Size(max = 2000, message = "답변은 2000자 이내로 입력해주세요.")
        @Schema(description = "답변 본문", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "안녕하세요, 고객님. 반품 접수 확인했습니다.")
        private String content;

        @Schema(description = "읽은 문의의 판(68 계획 · AJ-29) — 상세의 `versionAt`을 그대로 보낸다. 그 뒤에 소비자가 문의를 고쳤으면 "
                + "409 `INQUIRY_CONTENT_CHANGED`와 함께 고친 문의(`inquiry`)를 돌려준다. 비우면 견주지 않는다", nullable = true,
                example = "2026-07-16T10:12:00Z")
        private LocalDateTime readVersionAt;
    }

    @Getter
    @Builder
    @Schema(description = "답변 등록 응답")
    public static class AnswerResponse {
        @Schema(example = "21")
        private Long inquiryId;
        @Schema(example = "INQ-20260716-021")
        private String inquiryNumber;
        @Schema(example = "ANSWERED")
        private InquiryStatus status;
        @Schema(example = "2026-07-18T14:00:00")
        private LocalDateTime answeredAt;
        @Schema(example = "김운영")
        private String operatorName;
        @Schema(description = "답변 등록 후 남은 미답변 건수 — GNB 배지 갱신용", example = "1")
        private long unansweredCount;
    }

    /** 문의에 걸린 건의 요약(68 계획 · AJ-27). */
    @Schema(name = "AdminInquiryLinked", description = "문의에 걸린 주문 · 반품·교환 · 이용 정지 · 환불의 요약")
    public record Linked(
            @Schema(nullable = true) LinkedOrder order,
            @Schema(description = "반품·교환 — 문의의 claimId, 없으면 그 주문의 진행 중인 건", nullable = true) LinkedClaim claim,
            @Schema(nullable = true) LinkedSanction sanction,
            @Schema(nullable = true) LinkedRefund refund) {
    }

    public record LinkedOrder(Long orderId,
                              @Schema(example = "ORD-24147") String orderNumber,
                              @Schema(description = "결제 금액", example = "39800") Integer totalAmount,
                              @Schema(description = "브랜드 · 상품 · 옵션 · 수량 · 상태 · 발송 기한") List<LinkedOrderLine> lines) {
    }

    public record LinkedOrderLine(Long orderProductId, String brandName, String productName,
                                  @Schema(nullable = true) String optionName, Integer quantity,
                                  @Schema(example = "PREPARING") String status,
                                  @Schema(nullable = true) LocalDateTime shipDueAt) {
    }

    public record LinkedClaim(Long claimId, @Schema(example = "CLM-20270105-0001") String claimNumber,
                              @Schema(example = "REJECT_HOLD") String status, String statusLabel,
                              @Schema(nullable = true) String rejectReasonLabel, @Schema(nullable = true) String rejectDetail) {
    }

    public record LinkedSanction(Long sanctionId, String reasonLabel, LocalDateTime suspendedAt,
                                 @Schema(description = "정지 끝나는 날 — 무기한이면 null", nullable = true) java.time.LocalDate endsOn,
                                 @Schema(description = "의견 제출 기한", nullable = true) LocalDateTime appealDeadlineAt,
                                 @Schema(nullable = true) LocalDateTime releasedAt) {
    }

    public record LinkedRefund(Long refundTaskId, @Schema(example = "RFD-000042") String refundNumber,
                               Integer amount, @Schema(example = "PENDING") String status) {
    }
}
