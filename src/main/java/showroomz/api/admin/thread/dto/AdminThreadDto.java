package showroomz.api.admin.thread.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import showroomz.api.admin.thread.type.AdminChannelMemberStatus;
import showroomz.api.admin.thread.type.AdminChannelTab;
import showroomz.api.common.attachment.dto.AttachmentSummary;
import showroomz.api.common.thread.dto.MessageCardResponse;
import showroomz.api.common.thread.dto.MessageRequestInfo;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.message.type.MessageCardActionState;
import showroomz.domain.message.type.MessageCardTone;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.message.type.ThreadKind;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 어드민 소통 스레드 응답(36 설계 3 · 4절).
 *
 * <p><b>운영자 이름이 실리는 유일한 응답이다.</b> 파트너센터 · 스튜디오의 메시지 DTO와 합치지 않는다 —
 * 합치는 순간 운영자 개인 식별자가 상대 서피스로 새어 나갈 길이 생긴다(11-3 #3).
 */
public final class AdminThreadDto {
    private AdminThreadDto() {
    }

    @Schema(description = "운영팀 1:1 채널 목록 항목")
    public record ChannelListItem(
            @Schema(description = "스레드 ID", example = "55") Long threadId,
            @Schema(description = "탭", example = "BRAND") AdminChannelTab tab,
            @Schema(description = "브랜드명 또는 쇼룸명", example = "무드코스메틱") String name,
            @Schema(description = "브랜드 대표 이미지 또는 인플루언서 프로필 이미지", nullable = true) String imageUrl,
            @Schema(description = "회원번호 — 브랜드 BRD-{마켓 ID} · 인플루언서 INF-{크리에이터 ID}", example = "BRD-1017")
            String memberNo,
            @Schema(description = "회원 ID — 회원 상세 링크용(브랜드 = 마켓 ID · 인플루언서 = 크리에이터 ID)", example = "1017")
            Long memberId,
            @Schema(description = "[브랜드] 판매 담당자 이름 — 보조 줄 「담당 {이름}」", example = "이현", nullable = true)
            String managerName,
            @Schema(description = "[인플루언서] 사업자 여부 — BUSINESS(사업자) · INDIVIDUAL(개인)", example = "BUSINESS",
                    nullable = true) CreatorBusinessType businessType,
            @Schema(description = "회원 상태", example = "ACTIVE") AdminChannelMemberStatus memberStatus,
            @Schema(description = "최근 메시지 미리보기 — 카드가 마지막이면 카드 제목", nullable = true)
            String lastMessagePreview,
            @Schema(description = "마지막 발신이 운영팀인가 — true면 미리보기에 「운영팀: 」을 붙인다", example = "false")
            boolean lastMessageByOperator,
            @Schema(description = "최근 메시지 시각 — 메시지가 없는 채널은 null", nullable = true) LocalDateTime lastMessageAt,
            @Schema(description = "운영팀 기준 안 읽은 수 — 어느 운영자가 읽든 함께 줄어든다", example = "1") long unreadCount,
            @Schema(description = "메시지를 보낼 수 있는가 — 탈퇴 회원의 채널은 false(열람만)", example = "true")
            boolean writable,
            @Schema(description = "「이의 신청 미확인」 — 정지 회원이 정지 카드 뒤에 보낸 말풍선을 운영팀이 아직 읽지 않았다. "
                    + "true 인 채널이 목록 맨 위에 고정되고 보조 줄에 경고 배지를 붙인다(55 계획서 A8). 이슈 탭은 항상 false",
                    example = "false") boolean appealUnconfirmed,
            @Schema(description = "[이슈 탭] 정산 조정 협의 — tab = ISSUE 일 때만", nullable = true) IssueListItem issue,
            @Schema(description = "「답할 것」인가(68 계획 AJ-50) — 답하지 않은 요청이 있거나 사람이 쓴 마지막 글이 상대 글이다. 이슈 탭은 항상 false",
                    example = "true") boolean awaiting,
            @Schema(description = "기다리기 시작한 시각 — 답할 것이 아니면 null", nullable = true) LocalDateTime awaitingSince,
            @Schema(description = "가장 오래 기다린 요청 — 있으면 미리보기를 「{label} · {targetName}」로 적는다", nullable = true)
            AwaitingRequest awaitingRequest) {
    }

    public record AwaitingRequest(
            @Schema(example = "9001") Long messageId,
            @Schema(example = "CONTRACT_INQUIRY") showroomz.domain.message.type.MessageRequestType type,
            @Schema(example = "계약 문의") String label,
            @Schema(example = "가을 리페어 크림 공구", nullable = true) String targetName) {
    }

    @Schema(description = "「답할 것」과 확인 완료(68 계획 AJ-50) — [확인 완료]는 awaiting일 때, [확인 취소]는 confirmed일 때")
    public record AwaitingState(
            boolean awaiting,
            @Schema(nullable = true) LocalDateTime awaitingSince,
            @Schema(description = "확인 완료로 뺀 상태인가 — 그 뒤에 누가 글을 쓰면 false") boolean confirmed,
            @Schema(nullable = true) LocalDateTime confirmedAt,
            @Schema(example = "김운영", nullable = true) String confirmedByName) {
    }

    @Schema(description = "확인 완료")
    public record ConfirmRequest(
            @Schema(description = "운영자가 본 마지막 메시지 id — 누르는 사이에 온 글은 「답할 것」에 남는다. 생략하면 지금 마지막 메시지까지",
                    example = "9013", nullable = true) Long lastMessageId) {
    }

    @Schema(description = "이슈 탭 행 — 정산 조정 협의(44 이슈 설계서 4-1). 행의 name = 공구명")
    public record IssueListItem(
            @Schema(example = "77") Long adjustmentId,
            @Schema(description = "OPEN · AGREED · EXPIRED · WITHDRAWN", example = "OPEN") String status,
            @Schema(example = "협의 중") String statusLabel,
            @Schema(description = "운영자 기준 배지 — 응답 대기 · 합의 · 금액 변경 · 기한 만료 · 원래 금액", example = "응답 대기")
            String badgeLabel,
            @Schema(description = "INFO · SUCCESS · NEUTRAL", example = "INFO") String badgeTone,
            @Schema(description = "「{브랜드명} × {쇼룸명} · 정산 조정 요청」", example = "벨라코스 × 소연 쇼룸 · 정산 조정 요청")
            String subtitle,
            Long settlementId,
            @Schema(example = "STL-2609-006") String settlementNumber,
            Long groupBuyId,
            Long marketId,
            @Schema(example = "벨라코스") String brandName,
            Long creatorId,
            @Schema(example = "소연 쇼룸") String showroomName,
            @Schema(description = "합의 기한", example = "2026-09-17T23:59:59") LocalDateTime deadlineAt,
            @Schema(description = "D-N — 종료 뒤 null", nullable = true) Integer remainingBusinessDays,
            @Schema(description = "[진행 중] 답할 쪽 이름 — 「{이름}이 답할 차례」. 종료 뒤 null", example = "소연 쇼룸", nullable = true)
            String responderName,
            @Schema(description = "[합의] 합의 금액 — 「165,528원으로 합의」", example = "165528", nullable = true) Long agreedRewardAmount,
            @Schema(description = "[종료] 종료 시각", nullable = true) LocalDateTime closedAt) {
    }

    @Schema(description = "탭 배지 — 탭 숫자의 뜻이 확정되기 전이라 두 값을 함께 내린다")
    public record Summary(
            TabSummary brand,
            TabSummary influencer,
            @Schema(description = "이슈 탭 — 진행 중 · 종료 seg 숫자. 게시물·소통 GNB 배지에는 더하지 않는다") IssueTabSummary issue) {
    }

    @Schema(description = "이슈 탭 배지 — 운영팀은 참가자가 아니라 안 읽은 수 · 미처리 카드는 항상 0")
    public record IssueTabSummary(
            @Schema(example = "0") long unreadCount,
            @Schema(example = "0") long pendingCardCount,
            @Schema(description = "진행 중(OPEN) 협의 수", example = "1") long openCount,
            @Schema(description = "종료(AGREED · EXPIRED · WITHDRAWN) 협의 수", example = "8") long closedCount) {
    }

    public record TabSummary(
            @Schema(description = "그 탭 전 채널의 운영팀 기준 안 읽은 메시지 수", example = "3") long unreadCount,
            @Schema(description = "운영팀 확인을 기다리는 재발송 요청 카드 수", example = "1") long pendingCardCount,
            @Schema(description = "「답할 것」 채널 수(68 계획 AJ-50) — 탭 숫자. 브랜드와 인플루언서를 더하면 메뉴 숫자", example = "2")
            long awaitingCount) {
    }

    @Schema(description = "스레드 헤더 + 접이식 정보 바")
    public record ChannelInfo(
            Long threadId,
            AdminChannelTab tab,
            @Schema(example = "무드코스메틱") String name,
            @Schema(nullable = true) String imageUrl,
            @Schema(example = "BRD-1017") String memberNo,
            @Schema(example = "1017") Long memberId,
            AdminChannelMemberStatus memberStatus,
            boolean writable,
            Profile profile,
            Progress progress,
            @Schema(description = "[정지 회원] 열린 정지의 사유 · 일시 — 정지 행이 없으면 null(55 계획서 A11)", nullable = true)
            OpenSanction sanction,
            @Schema(description = "그 회원이 당사자인 열린 공구 3자 스레드") List<OpenIssueThread> openIssueThreads,
            @Schema(description = "[이슈] 정산 조정 패널 — tab = ISSUE 일 때만", nullable = true) IssuePanel issue,
            @Schema(description = "[브랜드–인플루언서 1:1 스레드 열람] 그 쌍 — 이슈 패널의 링크로 들어온 PAIR 스레드일 때만(tab = null)",
                    nullable = true) PairInfo pair,
            @Schema(description = "[운영팀 채널] 「답할 것」과 확인 완료 — 그 밖의 스레드는 null", nullable = true) AwaitingState awaiting,
            @Schema(description = "[운영팀 채널] 진행 중인 요청 · 계약 · 공구 · 정산 — 그 밖의 스레드는 null", nullable = true) Ongoing ongoing,
            @Schema(description = "[탈퇴 회원의 운영팀 채널] 탈퇴 시각과 대화 삭제 예정일 — 그 밖은 null", nullable = true)
            Withdrawal withdrawal) {
    }

    @Schema(description = "진행 중인 일(68 계획 AJ-55) — 묶음이 비면 제목째 그리지 않는다. 넷 다 비면 「진행 중인 계약, 공구, 정산이 없습니다」")
    public record Ongoing(
            List<OngoingItem> requests,
            List<OngoingItem> contracts,
            List<OngoingItem> groupBuys,
            List<OngoingItem> settlements) {
    }

    @Schema(description = "진행 중인 일 한 줄 — 「제목 · 상대 · 단계 · 기한」")
    public record OngoingItem(
            @Schema(description = "그 건의 id — 변경 · 탈퇴 요청 · 계약 · 공구 · 정산", example = "31") Long id,
            @Schema(description = "공구명. 요청이면 요청 이름", example = "여름 수분 세럼 공구") String title,
            @Schema(description = "상대 이름 — 브랜드 채널이면 쇼룸명, 인플루언서 채널이면 브랜드명. 요청은 null", example = "소연 쇼룸",
                    nullable = true) String counterpart,
            @Schema(description = "단계 코드 — 요청이면 요청 유형", example = "SELLING") String stage,
            @Schema(description = "단계 이름 — 요청은 null(제목이 곧 이름)", example = "판매 중", nullable = true) String stageLabel,
            @Schema(description = "기한 — 「~까지」. 없으면 null", nullable = true) LocalDateTime dueAt,
            @Schema(description = "[정산] 지급일 — 「지급 예정 · 08.19」", example = "2026-08-19", nullable = true) LocalDate payDate,
            @Schema(description = "[계약] 이용 정지로 멈췄을 때 — 기한 대신 그린다", example = "브랜드 정지로 멈춤", nullable = true) String note) {
    }

    @Schema(description = "탈퇴한 회원의 채널 — 읽기만 하고 삭제 예정일에 대화와 첨부를 지운다(AJ-17)")
    public record Withdrawal(
            @Schema(example = "2026-08-06T14:20:00") LocalDateTime withdrawnAt,
            @Schema(description = "대화 · 첨부를 지우는 날 — 탈퇴일 + 1년", example = "2027-08-06") LocalDate deletesOn,
            @Schema(description = "지운 시각 — 지우기 전이면 null", nullable = true) LocalDateTime deletedAt) {
    }

    @Schema(description = "이슈 패널(44 이슈 설계서 4-3) — 정산 영향 · 이슈 정보 · 진행 단계 · 참고 링크")
    public record IssuePanel(
            Long adjustmentId,
            @Schema(description = "OPEN · AGREED · EXPIRED · WITHDRAWN", example = "OPEN") String status,
            @Schema(example = "협의 중") String statusLabel,
            @Schema(example = "응답 대기") String badgeLabel,
            @Schema(example = "INFO") String badgeTone,
            IssueSettlement settlement,
            IssueGroupBuy groupBuy,
            IssueContract contract,
            IssueBrand brand,
            IssueInfluencer influencer,
            @Schema(description = "처음 요청한 쪽 — SELLER · CREATOR", example = "CREATOR") String requesterType,
            LocalDateTime openedAt,
            @Schema(description = "합의 기한 — 개설 + 10영업일 23:59:59", example = "2026-09-17T23:59:59") LocalDateTime deadlineAt,
            @Schema(description = "D-N — 종료 뒤 null", nullable = true) Integer remainingBusinessDays,
            @Schema(nullable = true) LocalDateTime closedAt,
            @Schema(description = "진행 단계 4칸 — REQUESTED · OPEN · AGREED · CLOSED") List<IssueStep> steps,
            IssueLinks links,
            @Schema(description = "그 쌍의 스레드를 본 기록 — 최근 순(68 계획 AJ-48)") List<ThreadView> threadViews) {
    }

    @Schema(description = "정산 영향")
    public record IssueSettlement(
            Long settlementId,
            @Schema(example = "STL-2609-006") String settlementNumber,
            @Schema(description = "정산 보류 · 전액 / 보류 해제 · 금액 변경 / 보류 해제 · 금액 변경 없음", example = "정산 보류 · 전액")
            String holdLabel,
            @Schema(description = "WARNING · SUCCESS", example = "WARNING") String holdTone,
            @Schema(description = "원래 리워드(공급가)", example = "150528") long originalRewardAmount,
            @Schema(description = "최신 제안", nullable = true) IssueProposal currentProposal,
            @Schema(description = "요청과 제안 전부 — 들어온 순서(68 계획 AJ-47)") List<IssueProposalRow> proposals,
            @Schema(description = "합의 금액 — AGREED 일 때", nullable = true) Long agreedRewardAmount,
            @Schema(description = "확정 리워드 — 종료 뒤", nullable = true) Long finalRewardAmount,
            @Schema(description = "확정 리워드 기준 인플루언서 실지급 — 종료 뒤", nullable = true) Long finalCreatorNetAmount) {
    }

    public record IssueProposal(
            Long proposalId,
            int seq,
            @Schema(example = "165528") long rewardAmount,
            @Schema(description = "SELLER · CREATOR", example = "SELLER") String proposerType,
            @Schema(example = "벨라코스") String proposerName,
            @Schema(description = "답할 쪽 이름", example = "소연 쇼룸") String responderName,
            @Schema(description = "PENDING · ACCEPTED · REJECTED · COUNTERED · CLOSED", example = "PENDING") String status) {
    }

    @Schema(description = "요청 · 제안 한 줄 — 「소연 쇼룸 요청 09.04 · 180,528원 · +30,000」")
    public record IssueProposalRow(
            Long proposalId,
            int seq,
            @Schema(description = "REQUEST(처음 요청) · PROPOSAL(다른 금액 제안)", example = "REQUEST") String kind,
            @Schema(description = "SELLER · CREATOR", example = "CREATOR") String proposerType,
            @Schema(example = "소연 쇼룸") String proposerName,
            @Schema(example = "180528") long rewardAmount,
            @Schema(description = "원래 금액과의 차이 — 줄면 음수", example = "30000") long difference,
            @Schema(nullable = true) String reason,
            LocalDateTime proposedAt,
            @Schema(description = "PENDING · ACCEPTED · REJECTED · COUNTERED · CLOSED", example = "COUNTERED") String status) {
    }

    public record IssueGroupBuy(Long groupBuyId, @Schema(example = "GB-20260814-041") String groupBuyNumber,
                                @Schema(example = "여름 수분 세럼 공구") String title) {
    }

    public record IssueContract(Long contractId, @Schema(example = "CTR-20260801-019") String contractNumber) {
    }

    public record IssueBrand(Long marketId, @Schema(example = "벨라코스") String name) {
    }

    public record IssueInfluencer(Long creatorId, @Schema(example = "소연 쇼룸") String name) {
    }

    public record IssueStep(
            @Schema(description = "REQUESTED · OPEN · AGREED · CLOSED", example = "OPEN") String key,
            @Schema(example = "협의") String label,
            @Schema(description = "DONE · CURRENT · TODO · SKIPPED(만료 — 합의 · 반영이 일어나지 않음)", example = "CURRENT") String state,
            @Schema(example = "양측 직접") String note) {
    }

    public record IssueLinks(
            @Schema(description = "그 쌍의 브랜드–인플루언서 스레드 — [스레드 보기]. 대화가 지워졌으면(연결이 끊긴 지 1년) null", nullable = true)
            Long pairThreadId,
            Long settlementId,
            Long marketId,
            Long creatorId,
            @Schema(description = "브랜드의 운영팀 채널", nullable = true) Long brandChannelThreadId,
            @Schema(description = "인플루언서의 운영팀 채널", nullable = true) Long creatorChannelThreadId) {
    }

    @Schema(description = "브랜드–인플루언서 스레드의 오른쪽 정보 — 읽기 전용. 대화는 사유를 골라야 열린다")
    public record PairInfo(
            Long marketId,
            @Schema(example = "벨라코스") String brandName,
            Long creatorId,
            @Schema(example = "소연 쇼룸") String showroomName,
            @Schema(description = "연결 중인지", example = "true") boolean connected,
            @Schema(description = "연결일", nullable = true) LocalDateTime connectedAt,
            @Schema(description = "[연결 종료] 종료 시각", nullable = true) LocalDateTime disconnectedAt,
            @Schema(description = "[연결 종료] 대화 삭제 예정일 — 종료일 + 1년", example = "2027-08-06", nullable = true) LocalDate deletesOn,
            @Schema(description = "정산 이슈가 있었는지 — true 면 이슈에서 여는 사유도 고를 수 있다", example = "false") boolean hadIssue,
            @Schema(description = "브랜드의 운영팀 채널", nullable = true) Long brandChannelThreadId,
            @Schema(description = "인플루언서의 운영팀 채널", nullable = true) Long creatorChannelThreadId,
            @Schema(description = "두 사람의 공구 — 진행 중인 계약 · 공구 · 정산. counterpart 는 null") List<OngoingItem> groupBuys,
            @Schema(description = "스레드를 본 기록 — 최근 순") List<ThreadView> threadViews) {
    }

    @Schema(description = "스레드를 본 기록 한 줄")
    public record ThreadView(
            @Schema(example = "김운영") String operatorName,
            showroomz.domain.message.type.ThreadViewReason reason,
            @Schema(example = "금액 사실 확인") String reasonLabel,
            LocalDateTime viewedAt) {
    }

    @Schema(description = "스레드 열람 사유")
    public record ViewSessionRequest(
            @Schema(description = "이슈에서 — AMOUNT_CHECK 금액 사실 확인 · INQUIRY_SUPPORT 문의 응대. 「스레드」에서 — TERMINATION_CHECK 계약 해지 · 공구 중단 확인 · "
                    + "FIXED_FEE_CHECK 원고료(고정 지급) 확인 · SANCTION_APPEAL_CHECK 정지 이의 신청 확인. 둘 다 — FRAUD_INVESTIGATION 부정 거래 조사 · "
                    + "AUTHORITY_COOPERATION 수사기관 협조", example = "AMOUNT_CHECK")
            @jakarta.validation.constraints.NotNull(message = "열람 사유를 선택해 주세요.")
            showroomz.domain.message.type.ThreadViewReason reason) {
    }

    @Schema(description = "열린 스레드")
    public record ViewSession(
            Long threadId,
            @Schema(description = "이 시각까지 메시지 · 첨부를 읽을 수 있다 — 지나면 사유를 다시 고른다") LocalDateTime expiresAt,
            @Schema(description = "스레드를 본 기록 — 방금 연 것 포함 · 최근 순") List<ThreadView> threadViews) {
    }

    @Schema(description = "찾은 스레드 · 최근에 본 스레드 한 줄")
    public record PairThreadItem(
            Long threadId,
            Long marketId,
            @Schema(example = "글로우랩") String brandName,
            Long creatorId,
            @Schema(example = "예린 뷰티") String showroomName,
            @Schema(description = "두 사람의 진행 중인 공구 이름") List<String> groupBuyTitles,
            @Schema(example = "true") boolean connected,
            @Schema(description = "[연결 종료] 종료 시각 — 「08.06 연결 종료」", nullable = true) LocalDateTime disconnectedAt,
            @Schema(description = "[연결 종료] 대화 삭제 예정일", nullable = true) LocalDate deletesOn,
            @Schema(description = "마지막으로 본 사람 · 사유 — 본 적 없으면 null", nullable = true) ThreadView lastView) {
    }

    @Schema(description = "① 정보 — 브랜드와 인플루언서가 채우는 칸이 다르다. 해당 없는 값은 null")
    public record Profile(
            @Schema(description = "[브랜드] 판매 담당자 이름", nullable = true) String managerName,
            @Schema(description = "[브랜드] 판매 담당자 연락처", nullable = true) String managerContact,
            @Schema(description = "[인플루언서] 사업자 여부", nullable = true) CreatorBusinessType businessType,
            @Schema(description = "[인플루언서] 과세유형(12-10) — GENERAL · SIMPLIFIED_INVOICE · SIMPLIFIED_RECEIPT. 비사업자 · 미입력은 null", nullable = true) String taxType,
            @Schema(description = "[인플루언서] 업무용 이메일", nullable = true) String businessEmail,
            @Schema(description = "[인플루언서] 인스타그램 링크", nullable = true) String instagramUrl,
            @Schema(description = "가입일", nullable = true) LocalDateTime joinedAt,
            @Schema(description = "[인플루언서] 이름 — 가리지 않는다", example = "김소연", nullable = true) String name,
            @Schema(description = "[인플루언서] 휴대폰 — 가리지 않는다", example = "010-1234-5678", nullable = true) String phoneNumber) {
    }

    @Schema(description = "② 진행 중 — 각 모듈의 집계값. null은 0이 아니라 「집계할 수 없음」이다(그 행을 그리지 않는다)")
    public record Progress(
            @Schema(description = "서명 대기 계약 수(서명 대기 + 공구 생성 대기)", nullable = true) Long contractSigning,
            @Schema(description = "계약 성립 계약 수", nullable = true) Long contractConcluded,
            @Schema(description = "판매 중 공구 수", nullable = true) Long groupBuyOngoing,
            @Schema(description = "[인플루언서] 종료 공구 수", nullable = true) Long groupBuyEnded,
            @Schema(description = "중단 예정 공구 수 — 운영자 중단 예고 뒤 집행 · 철회 전(NOTICED). 셀러의 중단 요청은 세지 않는다"
                    + "(55 계획서 A10 · D23)", nullable = true) Long groupBuySuspensionScheduled,
            @Schema(description = "미정산 건수 — 회원 상세 탈퇴 조건 「미정산」과 같은 숫자. 브랜드는 브랜드 몫 기준(지급 실패 · 보류 포함) + 회수 대기 차감 · "
                    + "인플루언서는 지급 완료 전 정산", example = "1") Long unsettledCount,
            @Schema(description = "[인플루언서] 연결 브랜드 수", nullable = true) Long connectedBrandCount) {
    }

    @Schema(description = "정보 바의 정지 사유 · 일시 — 열린 정지 행(브랜드 · 인플루언서 정지) 그대로(55 계획서 A11)")
    public record OpenSanction(
            @Schema(description = "사유 코드 — 브랜드 BrandSuspensionReason · 인플루언서 CreatorSuspensionReason",
                    example = "REPEATED_SHIPPING_DELAY") String reasonCode,
            @Schema(example = "배송 지연 반복") String reasonLabel,
            @Schema(description = "상세(직접 입력) — 없으면 null", nullable = true) String reasonDetail,
            @Schema(description = "정지 시각", example = "2026-10-08T16:30:00") LocalDateTime suspendedAt,
            @Schema(description = "정지 종료일(포함) — 다음 날 00:00 자동 해제. null = 기간 없음", example = "2026-10-22",
                    nullable = true) LocalDate endsOn,
            @Schema(description = "이의 신청 기한", example = "2026-10-13T23:59:59", nullable = true)
            LocalDateTime appealDeadlineAt) {
    }

    public record OpenIssueThread(
            Long threadId,
            @Schema(description = "SETTLEMENT_ADJUSTMENT(정산 조정 — 이슈 탭으로 이동) · GROUP_BUY_ISSUE · GROUP_BUY_FULFILLMENT(폐기 이력)")
            ThreadKind kind,
            Long groupBuyId,
            @Schema(nullable = true) String groupBuyTitle) {
    }

    @Schema(description = "메시지 목록 — 최신순 커서 페이징")
    public record MessageList(
            List<MessageItem> content,
            @Schema(description = "다음 페이지 cursor(마지막 항목의 messageId) — hasNext=false면 null", nullable = true)
            Long nextCursor,
            boolean hasNext,
            @Schema(description = "상대(브랜드 · 인플루언서)가 마지막으로 읽은 메시지 번호(68 계획 · AJ-54) — 이 번호 이하의 운영팀 글 · 카드 가운데 "
                    + "마지막 것에만 「읽음」. 읽은 적 없으면 null. 상대편 화면에는 운영팀의 읽음을 보이지 않는다", nullable = true, example = "9012")
            Long counterpartLastReadMessageId) {
    }

    @Schema(description = "메시지 — 말풍선 또는 시스템 카드")
    public record MessageItem(
            @Schema(example = "9013") Long messageId,
            @Schema(description = "TEXT(말풍선) · SYSTEM(시스템 카드)", example = "TEXT") MessageType messageType,
            @Schema(description = "보낸 쪽 — 카드는 그 카드를 생기게 한 주체", example = "ADMIN") ParticipantType senderType,
            @Schema(description = "운영팀의 말풍선인가 — 운영자 개인이 아니라 운영팀 기준이다. 카드는 항상 false", example = "true")
            boolean mine,
            @Schema(description = "상대 말풍선의 이름(브랜드명 · 쇼룸명). 운영팀 메시지는 null", nullable = true)
            String senderName,
            @Schema(description = "작성 운영자 이름 — 「운영팀 · {이름}」. 시스템 발신이면 null. 어드민에만 내려간다",
                    example = "김운영", nullable = true) String operatorName,
            @Schema(description = "자동 안내 여부 — 정해진 문구의 자동 전송. 어드민에만 보이는 태그다", example = "false")
            boolean autoNotice,
            @Schema(description = "본문 — 카드는 카드 제목, 첨부만 보낸 메시지는 null", nullable = true) String content,
            List<AttachmentSummary> attachments,
            @Schema(description = "시스템 카드 — messageType = SYSTEM일 때만", nullable = true) Card card,
            LocalDateTime createdAt,
            @Schema(description = "글 위에 붙는 요청 이름 · 대상과 완료 표시(68 계획 AJ-51) — 요청이 아니면 null", nullable = true)
            Request request,
            @Schema(description = "어느 요청 · 카드에 답한 글인가 — 아니면 null", nullable = true) MessageRequestInfo.ReplyTo replyTo) {
    }

    public record Request(
            @Schema(example = "CONTRACT_INQUIRY") showroomz.domain.message.type.MessageRequestType type,
            @Schema(example = "계약 문의") String label,
            @Schema(description = "대상 종류 — 그 관리 화면의 상세로 가는 링크", example = "CONTRACT", nullable = true)
            showroomz.domain.message.type.MessageTargetType targetType,
            @Schema(example = "41", nullable = true) Long targetId,
            @Schema(example = "여름 수분 세럼 공구", nullable = true) String targetName,
            @Schema(example = "CTR-20260813-034", nullable = true) String targetNumber,
            @Schema(description = "완료 — 아직이면 null", nullable = true) RequestCompletion completion) {
    }

    @Schema(description = "요청이 어떻게 완료됐는가 — REPLIED(답변) · HANDLED(관리 화면에서 처리 · resultLabel이 「계약을 취소함」) · CONFIRMED(확인 완료)")
    public record RequestCompletion(
            showroomz.domain.message.type.MessageRequestCompletion type,
            LocalDateTime completedAt,
            @Schema(example = "김운영", nullable = true) String operatorName,
            @Schema(example = "계약을 취소함", nullable = true) String resultLabel,
            @Schema(description = "답변 메시지 id", nullable = true) Long answerMessageId) {
    }

    @Schema(description = "시스템 카드 — 절차의 기록")
    public record Card(
            @Schema(example = "CONTRACT_RESEND_REQUEST") MessageCardType cardType,
            @Schema(example = "요청 · 서명 안내 다시 받기") String title,
            @Schema(description = "운영자 조치가 남은 요청은 WARNING, 끝났거나 결과 카드는 NEUTRAL", example = "WARNING")
            MessageCardTone tone,
            @Schema(description = "계약 ID — 계약 상세 링크용", example = "41") Long contractId,
            @Schema(example = "CTR-20260813-041") String contractNumber,
            @Schema(example = "겨울 리페어 크림 공구") String groupBuyTitle,
            CardDetail detail,
            @Schema(description = "재발송 요청 카드 · 정산 조정 제안 카드의 액션 — 결과 카드는 null", nullable = true) CardAction action,
            @Schema(description = "[스레드 자동 안내 · cardType = THREAD_EVENT](12-10 2-4)", nullable = true)
            showroomz.api.common.thread.dto.MessageCardResponse.EventDetail event) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CardDetail(
            @Schema(description = "[재발송 요청] 요청자 — SELLER · CREATOR", example = "CREATOR") String requesterType,
            @Schema(description = "[재발송 요청] 요청자 이름", example = "뷰티 소연") String requesterName,
            @Schema(description = "[재발송 요청] 요청 시각") LocalDateTime requestedAt,
            @Schema(description = "[운영자 취소] 사유 라벨 + 메모 — 당사자에게도 같은 문구가 나간다") String reasonLabel,
            @Schema(description = "[운영자 취소] 처리 시각") LocalDateTime processedAt,
            @Schema(description = "[운영자 취소] 처리 운영자 — 어드민에만 내려간다", example = "김운영") String processedByName,
            @Schema(description = "[운영자 취소] 양측 통지 여부") Boolean notifiedBothParties,
            @Schema(description = "[정산 조정] 카드의 사실 — 파트너센터 · 스튜디오와 같은 스냅샷") MessageCardResponse.AdjustmentDetail adjustment,
            @Schema(description = "[이용 정지 · 해제] 사유 · 상세 · 지급 정지 · (정지 카드) 정지 기간 · 이의 신청 기한 — 당사자 화면과 같은 스냅샷")
            MessageCardResponse.SanctionDetail sanction,
            @Schema(description = "[취소 · 해지 동의 확인 · 해지 결과 · 운영자 중단 예고] 안내 카드의 사실 — 당사자 화면과 같은 스냅샷(1021)")
            MessageCardResponse.NoticeDetail notice,
            @Schema(description = "[상품 다시 진열 · cardType = PRODUCT_RELISTED] 처리한 상품", nullable = true)
            MessageCardResponse.ProductDetail product,
            @Schema(description = "[소비자 문의 확인 · cardType = CONSUMER_INQUIRY_CHECK](68 계획 AK-44) — inquiryId로 1:1 문의에 간다", nullable = true)
            MessageCardResponse.InquiryCheckDetail inquiryCheck,
            @Schema(description = "[공지 · cardType = OPERATOR_BROADCAST](68 계획 AJ-52) — 보낸 운영자는 processedByName · 보낸 시각은 processedAt", nullable = true)
            MessageCardResponse.BroadcastDetail broadcast) {

        public CardDetail(String requesterType, String requesterName, LocalDateTime requestedAt, String reasonLabel,
                          LocalDateTime processedAt, String processedByName, Boolean notifiedBothParties,
                          MessageCardResponse.AdjustmentDetail adjustment, MessageCardResponse.SanctionDetail sanction,
                          MessageCardResponse.NoticeDetail notice) {
            this(requesterType, requesterName, requestedAt, reasonLabel, processedAt, processedByName, notifiedBothParties,
                    adjustment, sanction, notice, null, null, null);
        }
    }

    public record CardAction(
            @Schema(description = "RESEND_NOTICE(재발송 요청) · ADJUSTMENT_RESPOND(정산 조정 제안 — 운영자 버튼 없음)",
                    example = "RESEND_NOTICE") String type,
            @Schema(description = "PENDING(버튼 노출) · DONE(전송됨) · CLOSED(계약이 서명 단계를 벗어나 닫힘 — 버튼 없음)",
                    example = "PENDING") MessageCardActionState state,
            @Schema(description = "[재발송 완료 알림 보내기]를 누를 수 있는가", example = "true") boolean canExecute,
            @Schema(description = "알림 전송 시각", nullable = true) LocalDateTime doneAt,
            @Schema(description = "알림을 보낸 운영자 — 어드민에만 내려간다", example = "김운영", nullable = true)
            String doneByName,
            @Schema(description = "자동 안내 말풍선의 메시지 ID", nullable = true) Long noticeMessageId,
            @Schema(description = "[정산 조정] 결과 문구 — 동의 · 반대 · 다른 금액 제안으로 응답됨 · 기한 만료 · 요청 철회", nullable = true)
            String resultLabel,
            @Schema(description = "[정산 조정] 운영자는 답하지 않는다 — 항상 false", example = "false") boolean respondable) {
    }

    @Schema(description = "운영자 메시지 전송")
    public record SendRequest(
            @Schema(description = "FE가 발급한 멱등키(UUID 권장) — 재전송 시 같은 값으로 재요청",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
            @NotBlank @Size(max = 64) String clientMessageId,
            @Schema(description = "본문 — attachmentIds가 있으면 생략 가능", example = "확인했습니다.", nullable = true)
            String content,
            @Schema(description = "complete까지 마친 첨부 ID — 배열 순서가 표시 순서", example = "[501, 502]", nullable = true)
            List<Long> attachmentIds,
            @Schema(description = "답하는 요청의 메시지 id(68 계획 AJ-51) — 보내면 그 요청이 완료된다. 다른 운영자가 먼저 답했으면 저장하지 않고 "
                    + "409 `MESSAGE_REQUEST_ALREADY_ANSWERED`와 그 답변을 돌려준다", example = "9001", nullable = true)
            Long replyToMessageId) {
    }

    @Schema(description = "재발송 완료 알림 전송 결과")
    public record ResendNoticeResponse(
            @Schema(description = "이미 다른 요청이 전송을 끝낸 카드였는가 — true면 이번 호출은 아무것도 보내지 않았다",
                    example = "false") boolean alreadyNotified,
            @Schema(description = "굳은 요청 카드") MessageItem card,
            @Schema(description = "자동 안내 말풍선 — 카드 도입 전 방식으로 닫힌 요청이면 null", nullable = true)
            MessageItem notice) {
    }
}
