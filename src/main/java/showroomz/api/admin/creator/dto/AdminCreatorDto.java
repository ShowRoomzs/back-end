package showroomz.api.admin.creator.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import showroomz.api.admin.common.AdminReasonOption;
import showroomz.api.admin.common.AdminSuspensionTermPreview;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.FixedFeeTrigger;
import showroomz.domain.contract.type.WithholdingType;
import showroomz.domain.history.type.DeviceType;
import showroomz.domain.member.brand.type.SanctionReleaseReason;
import showroomz.domain.member.creator.type.CreatorAdminActorType;
import showroomz.domain.member.creator.type.CreatorAdminEventType;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.creator.type.CreatorPrivacyAccessReason;
import showroomz.domain.member.creator.type.CreatorStatus;
import showroomz.domain.member.creator.type.CreatorSuspensionReason;
import showroomz.domain.member.creator.type.CreatorTaxType;
import showroomz.domain.member.creator.type.CreatorTaxTypeStatus;
import showroomz.domain.member.creator.type.CreatorWithdrawalRejectReason;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementEvidenceType;
import showroomz.domain.settlement.type.SettlementStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 어드민 회원 관리 — 인플루언서 상세(ui-admin-18 rev.1 · 53 설계서 3절) 요청 · 응답. 값이 없는(수집하지 않는) 항목은 {@code null}로
 * 내려 FE 가 행을 그리지 않는다(0-8 「없는 데이터를 UI에 올리지 않는다」). 「— 파기됨」은 {@code destroyed = true}일 때만이다.
 */
public final class AdminCreatorDto {

    private AdminCreatorDto() {
    }

    // ------------------------------------------------------------------ 목록(ui-admin-16 rev.7 · 55 계획서 M1)

    @Schema(name = "AdminCreatorListItem", description = "인플루언서 목록 한 행 — 쇼룸명이 공개 식별자라 첫 열이다")
    public record ListItem(
            @Schema(example = "3018") Long creatorId,
            @Schema(description = "회원번호", example = "INF-3018") String memberNo,
            @Schema(description = "쇼룸명 — 온보딩 전이면 null", example = "하린의 뷰티랩", nullable = true) String showroomName,
            @Schema(description = "이름 — 가리지 않는다(AF-41) · 탈퇴로 파기됐으면 null", example = "김하린", nullable = true) String name,
            @Schema(description = "휴대폰 — 가리지 않는다(AF-41)", example = "010-3391-8842", nullable = true) String phone,
            @Schema(description = "인스타 바로가기 — 미등록이거나 탈퇴로 파기됐으면 null", nullable = true) String instagramUrl,
            @Schema(description = "업무용 이메일 — 공지 · 정산 안내 · 이의 신청 요청 창구 · 탈퇴하면 파기돼 null", example = "harin@beautylab.kr")
            String businessEmail,
            CreatorBusinessType businessType,
            @Schema(description = "목록 표기 — 사업자 · 비사업자", example = "사업자") String businessTypeLabel,
            @Schema(description = "가입일 — 상세 basic.joinedAt 과 같다") LocalDateTime joinedAt,
            @Schema(description = "연결 브랜드 — 연결중인 쌍 수(상세 운영 현황과 같은 기준)", example = "4") long connectedBrandCount,
            @Schema(description = "회원 상태(원래 값) — 정지 중 탈퇴 신청이면 SUSPENDED 그대로") CreatorStatus status,
            @Schema(example = "활성") String statusLabel,
            @Schema(description = "목록 표시 상태 — ACTIVE · SUSPENDED · WITHDRAWAL_PENDING · WITHDRAWN(대기를 반영)",
                    example = "WITHDRAWAL_PENDING") String listStatus,
            @Schema(example = "탈퇴 승인 대기") String listStatusLabel,
            @Schema(description = "배지 톤 — SUCCESS · DANGER · WARNING · NEUTRAL", example = "WARNING") String listStatusTone,
            @Schema(description = "탈퇴 승인 대기 — 회원 상태가 아니라 열린 신청 행") boolean withdrawalPending,
            @Schema(description = "탈퇴 신청 시각 — 대기 행만", nullable = true) LocalDateTime withdrawalRequestedAt,
            @Schema(description = "최근 접속 — 기록이 없으면 null", nullable = true) LocalDateTime lastLoginAt,
            @Schema(description = "가장 급한 할 일 하나 — 없으면 null", nullable = true) showroomz.api.admin.common.AdminMemberTodo topTodo,
            @Schema(description = "나머지 할 일의 건수 합 — 「외 N건」", example = "2") long otherTodoCount,
            @Schema(description = "진행 중 공구 수(중단 예정 포함)", example = "1") long ongoingGroupBuyCount,
            @Schema(description = "지급 전 리워드(세전) — 상세 operations.rewardInProgressAmount 와 같다", example = "640000") long rewardInProgressAmount) {
    }

    @Schema(name = "AdminCreatorListResponse")
    public record ListResponse(List<ListItem> content, showroomz.global.dto.PaginationInfo pageInfo,
                               showroomz.api.admin.common.AdminMemberListSummary summary) {
    }

    // ------------------------------------------------------------------ 상세(상단 4카드 + 레일)

    @Schema(description = "인플루언서 상세 — 상단 4카드(기본 · 본인확인 · 사업자 · 정산) + 우측 레일")
    public record Detail(
            @Schema(example = "3018") Long creatorId,
            @Schema(description = "회원번호", example = "INF-3018") String memberNo,
            @Schema(description = "회원 상태 — 목록 상태 열과 같은 값") CreatorStatus status,
            @Schema(example = "활성") String statusLabel,
            @Schema(description = "배지 톤 — SUCCESS · DANGER · NEUTRAL", example = "SUCCESS") String statusTone,
            @Schema(description = "「‹ 이전 · 다음 ›」 — 회원번호 순 인접 인플루언서") showroomz.api.admin.common.AdminMemberNavigation navigation,
            Basic basic,
            Identity identity,
            Unmask unmask,
            Business business,
            SettlementAccount settlementAccount,
            showroomz.api.admin.common.AdminMemberRetention retention,
            Rail rail) {
    }

    @Schema(description = "기본 정보 카드")
    public record Basic(
            @Schema(example = "소연 쇼룸") String showroomName,
            String profileImageUrl,
            @Schema(description = "쇼룸 주소 핸들", example = "soyeon_showroom") String showroomAddress,
            @Schema(description = "쇼룸 링크 — 탈퇴(비공개)면 null", example = "https://showroomz.co.kr/@soyeon_showroom") String showroomUrl,
            @Schema(description = "쇼룸 공개 여부 — 탈퇴면 false(주소 · 인스타 링크 해제)") boolean showroomPublic,
            @Schema(description = "인스타 — 미등록 · 파기면 null") String instagramUrl,
            @Schema(description = "업무용 이메일 — 탈퇴하면 파기돼 null") String businessEmail,
            @Schema(description = "가입일(스튜디오 가입 = creator 생성)") LocalDateTime joinedAt,
            @Schema(description = "입점 승인일 — 입점 신청 승인 시각") LocalDateTime onboardingApprovedAt,
            LocalDateTime lastLoginAt,
            @Schema(description = "최근 로그인 기기 — 앱 / 스튜디오 서피스는 구분하지 않는다(로그인 이력에 없다)") DeviceType lastLoginDevice) {
    }

    @Schema(description = "본인확인 정보 — 이름 · 휴대폰은 그대로, 생년월일만 가린다(AF-41). 유효한 해제 세션이 있으면 생년월일 · 나이도 실값")
    public record Identity(
            @Schema(description = "탈퇴 파기 — true 면 값은 전부 null(「— 파기됨」)") boolean destroyed,
            @Schema(description = "생년월일이 실값으로 열렸는가") boolean unmasked,
            @Schema(example = "김소연") String name,
            @Schema(example = "1994.**.**") String birthday,
            @Schema(description = "만 나이 — 해제 상태에서만", example = "32") Integer age,
            @Schema(example = "010-3391-8842") String phone,
            @Schema(description = "통신사 — PASS 미연동이라 수집하지 않는다(항상 null)") String carrier,
            @Schema(description = "최초 인증") LocalDateTime firstVerifiedAt,
            @Schema(description = "최근 갱신 — 재인증 경로가 없어 수집하지 않는다(항상 null)") LocalDateTime renewedAt) {
    }

    @Schema(description = "마스킹 해제 상태 — 카드 헤더 「해제됨 · 처리자 · 시각 · N 후 잠금」")
    public record Unmask(
            @Schema(description = "해제 버튼 활성 — 파기 회원은 false") boolean allowed,
            boolean unmasked,
            String operatorName,
            LocalDateTime unmaskedAt,
            LocalDateTime expiresAt,
            Long remainingSeconds,
            @Schema(description = "직전 해제 사유(M4 프리필)") CreatorPrivacyAccessReason lastReason) {
    }

    @Schema(description = "사업자 정보 카드 — 비사업자면 「비사업자 + 원천징수(지급일 세율 · 2027-01-01부터 2.2%)」로 대체")
    public record Business(
            boolean destroyed,
            CreatorBusinessType businessType,
            @Schema(example = "개인사업자") String businessTypeLabel,
            @Schema(description = "사업자등록번호 — 사업자만") String businessRegistrationNumber,
            @Schema(description = "사업자등록증 이미지 — 상호 · 대표자 · 주소는 수집하지 않아 등록증으로 확인한다") String businessLicenseImageUrl,
            @Schema(description = "비사업자의 주민등록번호 등록 여부 — 값은 내리지 않는다") Boolean residentNumberRegistered,
            WithholdingType withholdingType,
            @Schema(example = "세금계산서 발행") String withholdingLabel,
            @Schema(description = "과세유형(12-10 2-1) — 사업자만", nullable = true) CreatorTaxType taxType,
            @Schema(example = "일반과세자", nullable = true) String taxTypeLabel,
            @Schema(description = "PENDING(확인 전) · VERIFIED", nullable = true) CreatorTaxTypeStatus taxTypeStatus,
            @Schema(example = "확인 전", nullable = true) String taxTypeStatusLabel,
            @Schema(nullable = true) LocalDateTime taxTypeVerifiedAt,
            @Schema(description = "변경 요청 승인으로 적용 시작한 날(KST)", nullable = true) LocalDate taxTypeEffectiveFrom,
            @Schema(description = "다음 확정 정산의 증빙 — WITHHOLDING · TAX_INVOICE · CASH_RECEIPT", nullable = true) SettlementEvidenceType evidenceType) {
    }

    @Schema(description = "정산 정보 카드 — 계좌는 가운데 마스킹 · 해제 경로 없음(전체 값은 정산 관리에서만)")
    public record SettlementAccount(
            boolean destroyed,
            String bankName,
            @Schema(example = "김*연") String accountHolder,
            @Schema(example = "333*-**-**8842") String accountNumber,
            @Schema(description = "최근 계좌 변경 — 없으면 null") AccountChange lastChange,
            @Schema(description = "사업자 구분 변경 요청 대기(§16-2a) — 「변경 요청 확인 중 ↗」 · 없으면 null")
            PendingBusinessTypeChange pendingBusinessTypeChange) {
    }

    @Schema(description = "열린 사업자 구분 변경 요청 — 상세는 /v1/admin/change-requests/{changeRequestId}")
    public record PendingBusinessTypeChange(Long changeRequestId,
                                            @Schema(example = "CHG-2026-0083") String requestCode,
                                            @Schema(description = "TO_BUSINESS · TO_INDIVIDUAL", example = "TO_BUSINESS") String type,
                                            LocalDateTime requestedAt) {
    }

    @Schema(description = "「변경 08.29 14:02 · 이전 신한 ****3301」")
    public record AccountChange(LocalDateTime changedAt, String previousBankName, String previousLast4) {
    }

    @Schema(description = "우측 레일 — 현재 상태 · 이슈 · 탈퇴 신청 심사 · 처리 이력 최신 N건")
    public record Rail(
            CurrentStatus currentStatus,
            @Schema(description = "운영팀 채널 스레드 id(이의 신청 · 「스레드 열기 ↗」) — 채널이 없으면 null") Long operatorChannelThreadId,
            @Schema(description = "열린 조정 협의") List<OpenAdjustment> openAdjustments,
            @Schema(description = "탈퇴 신청 심사 — 신청이 있을 때만") WithdrawalReview withdrawalReview,
            List<HistoryItem> recentHistories,
            long historyTotal,
            @Schema(description = "할 일 전부 — 운영팀이 할 일(기한 이른 순) 다음에 인플루언서가 할 일. 목록 줄과 같은 집계")
            List<showroomz.api.admin.common.AdminMemberTodo> todos) {
    }

    @Schema(description = "현재 상태 카드")
    public record CurrentStatus(
            CreatorStatus status,
            String label,
            String tone,
            LocalDateTime joinedAt,
            LocalDateTime onboardingApprovedAt,
            LocalDateTime lastLoginAt,
            @Schema(description = "정지 정보 — 정지일 때만") Suspension suspension,
            @Schema(description = "탈퇴 정보 — 탈퇴일 때만") Withdrawal withdrawal) {
    }

    @Schema(description = "정지 사유 · 처리자 · 일시 · 리워드 지급 여부")
    public record Suspension(
            Long sanctionId,
            CreatorSuspensionReason reason,
            String reasonLabel,
            String reasonDetail,
            LocalDateTime suspendedAt,
            String operatorName,
            @Schema(description = "리워드 지급 정지 — 정산 정보 불일치 · 허위 기재") boolean payoutHeld,
            @Schema(example = "유지 · 사유가 정산 정보와 무관") String payoutNote,
            @Schema(description = "정지 기간 · 자동 해제 · 이의 신청 기한 · 이의 신청 검토 일수(1021 기-02) — 파트너 · 스튜디오 · 앱 배너와 같은 꼴 · 55 계획서 M5")
            showroomz.api.common.account.dto.MemberAccountStatusResponse.Term term) {
    }

    public record Withdrawal(LocalDateTime withdrawnAt, LocalDateTime requestedAt, String operatorName) {
    }

    public record OpenAdjustment(Long adjustmentId, Long settlementId, String settlementNumber,
                                 LocalDateTime deadlineAt, Long threadId) {
    }

    @Schema(description = "탈퇴 신청 심사 카드 — 조건 건수는 실시간(승인 API 가 다시 판정한다)")
    public record WithdrawalReview(
            Long requestId,
            LocalDateTime requestedAt,
            long elapsedDays,
            @Schema(description = "승인 기한(날짜) — `dueAt`의 날짜") LocalDate dueDate,
            String reasonText,
            Conditions conditions,
            @Schema(description = "승인 기한 — 신청 + 3영업일 23:59:59") LocalDateTime dueAt,
            @Schema(description = "기한이 지났는가", example = "false") boolean overdue,
            @Schema(description = "내지 않은 현금영수증(AF-58) — 0건이면 화면에 나오지 않는다. 승인은 막지 않는다") CashReceiptPending cashReceipts) {
    }

    @Schema(name = "AdminCreatorWithdrawalCashReceipts", description = "내지 않은 현금영수증 — 입력 대기 · 반려")
    public record CashReceiptPending(
            @Schema(description = "건수", example = "1") long count,
            @Schema(description = "가장 이른 제출 기한(한국 날짜)", example = "2027-08-16", nullable = true) LocalDate earliestDueDate,
            @Schema(description = "가장 이른 기한이 지났는가 — 빨간 글자는 이때만", example = "false") boolean overdue,
            @Schema(description = "그 정산 — 「현금영수증 미제출 N건 ↗」 링크", example = "25", nullable = true) Long settlementId) {
    }

    public record Conditions(long unfinishedGroupBuys, long unfinishedContracts, long unsettled) {
    }

    // ------------------------------------------------------------------ 하단 카드

    @Schema(description = "운영 현황 KPI 4 + 쇼룸 활동")
    public record Overview(Operations operations, Activity activity,
                           @Schema(description = "진행 중 공구 — 끝나는 날이 가까운 순")
                           List<showroomz.api.admin.common.AdminMemberRows.OngoingGroupBuy> ongoingGroupBuys) {
    }

    public record Operations(
            long connectedBrandCount,
            long sellingGroupBuyCount,
            @Schema(description = "정산 진행 중 리워드(세전) — 인플루언서 몫이 지급 완료 전인 정산의 리워드 합") long rewardInProgressAmount,
            @Schema(description = "조정 협의 — 경고색은 이 수치만") long openAdjustmentCount,
            @Schema(description = "지급한 리워드 합계(세전)") long paidRewardAmount) {
    }

    @Schema(description = "쇼룸 활동 — 앱 내 기록만(외부 채널 수치 아님)")
    public record Activity(
            long groupBuyPostCount,
            @Schema(description = "공구 게시물 검토 반려 횟수 — 사실 기록만") long reviewRejectCount,
            @Schema(description = "**[호환 · 1릴리스 뒤 제거]** `exposureSuspendedCount` 와 같은 값", deprecated = true)
            long hiddenCount,
            long generalPostCount,
            @Schema(description = "쇼룸 팔로워 — 앱 내 팔로우 수(인스타 팔로워 아님)") long followerCount,
            long threadCount,
            long openThreadCount,
            @Schema(description = "노출 중지 횟수 — 공구 게시물 노출 중지 + 일반 게시물 노출 중지(1021 기-08 「숨김」→「노출 중지」 · 58 계획 5-30)")
            long exposureSuspendedCount) {

        public Activity(long groupBuyPostCount, long reviewRejectCount, long exposureSuspendedCount, long generalPostCount,
                        long followerCount, long threadCount, long openThreadCount) {
            this(groupBuyPostCount, reviewRejectCount, exposureSuspendedCount, generalPostCount, followerCount, threadCount,
                    openThreadCount, exposureSuspendedCount);
        }
    }

    public record SettlementList(long total, List<SettlementRow> content) {
    }

    public record SettlementRow(
            Long settlementId,
            String settlementNumber,
            Long groupBuyId,
            String groupBuyTitle,
            String marketName,
            SettlementStatus status,
            String statusLabel,
            String tone,
            @Schema(description = "리워드(세전)") long rewardAmount,
            PayoutStatus creatorPayoutStatus,
            String creatorPayoutStatusLabel,
            LocalDate payoutDueDate,
            LocalDateTime paidAt,
            @Schema(description = "조정 협의 — 열린 협의일 때만") OpenAdjustment adjustment) {
    }

    public record ContractRow(
            Long contractId,
            String contractNumber,
            String marketName,
            String title,
            ContractStatus status,
            String statusLabel,
            String tone,
            @Schema(description = "원고료(고정 지급) — null 이면 「없음」") Integer fixedFeeAmount,
            FixedFeeTrigger fixedFeeTrigger,
            String fixedFeeTriggerLabel,
            @Schema(description = "지급 시점 도래 시각(사실) — 미도래면 null") LocalDateTime fixedFeeTriggerReachedAt) {
    }

    public record ConnectionList(long total, List<ConnectionRow> content) {
    }

    public record ConnectionRow(Long connectionId, Long marketId, String marketName, LocalDateTime connectedAt,
                                long sellingGroupBuyCount, ConnectionStatus status, LocalDateTime disconnectedAt) {
    }

    // ------------------------------------------------------------------ 이력 · 메모

    public record HistoryItem(
            @Schema(description = "저장 이력 id — 파생 행(가입 신청 · 입점 승인)은 null") Long historyId,
            CreatorAdminEventType eventType,
            String label,
            String tone,
            String detail,
            CreatorAdminActorType actorType,
            @Schema(example = "김운영") String actorName,
            String refType,
            Long refId,
            LocalDateTime occurredAt) {
    }

    public record HistoryPage(long total, int page, int size, List<HistoryItem> content) {
    }

    public record Memo(Long memoId, String authorName, String content, LocalDateTime createdAt,
                       @Schema(description = "내가 쓴 메모 — 작성자 = 요청 운영자. 메모는 저장하면 아무도 고치거나 지울 수 없다(AF-59)") boolean mine) {
    }

    public record MemoPage(long total, List<Memo> content) {
    }

    public record MemoRequest(
            @NotNull @Size(max = 300) @Schema(description = "300자 이내", example = "벨라코스 원고료(고정 지급) 미지급 문의 — 계약서상 지급 시점을 근거로 브랜드 확인 안내")
            String content) {
    }

    // ------------------------------------------------------------------ 조치

    public record UnmaskRequest(@NotNull CreatorPrivacyAccessReason reason) {
    }

    public record SuspendRequest(@NotNull CreatorSuspensionReason reason,
                                 @Size(max = 500) @Schema(description = "기타(OTHER)일 때만 필수") String reasonDetail,
                                 @Schema(description = "정지 종료일(포함 · 오늘 이상) — 다음 날 00:00 자동 해제(1021 기-02). 비우면 기간 없는 정지(수동 해제)",
                                         example = "2026-10-29", nullable = true) java.time.LocalDate endsOn) {
    }

    public record ReleaseRequest(@Schema(description = "해제 사유 — 비우면 RESOLVED. WITHDRAWN 은 시스템 전용") SanctionReleaseReason reason,
                                 @Size(max = 500) String note) {
    }

    @Schema(name = "AdminCreatorTaxTypeVerifyRequest", description = "과세유형 확인 — 홈택스에서 조회한 값")
    public record VerifyTaxTypeRequest(@NotNull(message = "홈택스에서 확인한 과세유형을 선택해 주세요.")
                                       @Schema(description = "GENERAL · SIMPLIFIED_INVOICE · SIMPLIFIED_RECEIPT", example = "GENERAL") CreatorTaxType taxType) {
    }

    public record RejectWithdrawalRequest(@NotNull CreatorWithdrawalRejectReason reason,
                                          @Size(max = 500) @Schema(description = "인플루언서에게 전달할 안내 — 기타일 때 필수") String note) {
    }

    @Schema(name = "AdminCreatorReasonOptions", description = "모달 셀렉트의 단일 소스")
    public record ReasonOptions(List<AdminReasonOption> suspensionReasons, List<AdminReasonOption> releaseReasons,
                                List<AdminReasonOption> withdrawalRejectReasons,
                                List<AdminReasonOption> privacyUnmaskReasons,
                                @Schema(description = "정지 모달(M1) 미리보기 — 이의 신청 기한 영업일 · 지금 정지하면 잡힐 기한 · 이의 신청 검토 영업일")
                                AdminSuspensionTermPreview suspensionTerm) {
    }
}
