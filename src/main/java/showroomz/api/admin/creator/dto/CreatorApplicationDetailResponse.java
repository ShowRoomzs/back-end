package showroomz.api.admin.creator.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "크리에이터 입점 관리 상세 응답")
public class CreatorApplicationDetailResponse {

    public static final String VERIFICATION_METHOD_PASS = "PASS";
    public static final String VERIFICATION_METHOD_PASS_LABEL = "휴대폰 본인인증(PASS)";

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "처리 이력 항목")
    public static class ProcessingHistoryItem {

        @Schema(description = "처리 유형", example = "APPLICATION_APPROVED",
                allowableValues = {"APPLICATION_RECEIVED", "APPLICATION_APPROVED", "APPLICATION_REJECTED"})
        private String type;

        @Schema(description = "처리 내용", example = "승인 처리")
        private String label;

        @Schema(description = "처리 일시", example = "2026-07-09T11:20:00")
        private LocalDateTime processedAt;

        @Schema(description = "처리 운영자 이메일 (승인/반려 시에만)", example = "admin@showroomz.com")
        private String processorEmail;
    }

    @Schema(name = "CreatorApplicationInvitingBrand", description = "신청에 묶인 브랜드 초대")
    public record InvitingBrand(
            @Schema(description = "브랜드(마켓) ID", example = "12") Long marketId,
            @Schema(description = "브랜드명", example = "글로우랩") String brandName,
            @Schema(description = "제안 ID", example = "31") Long proposalId,
            @Schema(description = "초대가 이 신청에 묶인 시각") LocalDateTime appliedAt) {
    }

    // ── 심사 상태 ──

    @Schema(description = "신청번호 (지원서 PK)", example = "12")
    private Long applicationId;

    @Schema(description = "심사 상태 (PENDING, APPROVED, REJECTED)", example = "PENDING")
    private CreatorApplicationStatus status;

    @Schema(description = "신청일", example = "2026-07-13T18:04:00")
    private LocalDateTime appliedAt;

    @Schema(description = "심사 기한 — 신청 + 3영업일 23:59:59. 처리한 신청은 null", example = "2026-08-12T23:59:59", nullable = true)
    private LocalDateTime dueAt;
    @Schema(description = "기한이 지났는가", example = "false")
    private boolean overdue;

    @Schema(description = "승인/반려 처리 일시", example = "2026-07-15T10:00:00")
    private LocalDateTime processedAt;

    @Schema(description = "처리 운영자 이메일 (승인/반려 시에만)", example = "admin@showroomz.com")
    private String processorEmail;

    @Schema(description = "반려 사유 유형 (반려 시에만)", example = "SUSPECTED_FAKE_FOLLOWERS",
            allowableValues = {
                    "CHANNEL_PERFORMANCE_UNVERIFIABLE",
                    "IDENTITY_INFO_MISMATCH",
                    "SUSPECTED_FAKE_FOLLOWERS",
                    "OTHER"
            })
    private String rejectReasonType;

    @Schema(description = "신청자에게 보낸 사유 — 「기타」(OTHER)로 반려했을 때만. 그 밖의 사유 · 이 칸이 생기기 전 반려는 null",
            example = "활동 채널이 신청자 본인 계정인지 확인되지 않았습니다.", nullable = true)
    private String applicantNotice;

    @Schema(description = "반려 상세 사유 — 내부 기록(신청자에게 보내지 않는다 · 선택)", example = "본인 확인 요청 메일에 답이 없음")
    private String rejectReasonDetail;

    @Schema(description = "승인 · 반려 결과 메일 — true 발송 성공 · false 발송 실패(재발송하지 않는다 · 신청자에게 따로 연락) · "
            + "null 기록 없음(처리 전 · 이 기능 이전 처리 · 업무 이메일 없음 · 발송 중)", nullable = true)
    private Boolean noticeSent;

    @Schema(description = "반려 정보 파기 예정 — 반려 처리 + 14일(2026-11-10 · 그때까지 원래 값을 보관한다). 반려 전이면 null", nullable = true)
    private java.time.LocalDateTime personalDataPurgeDueAt;

    @Schema(description = "반려 정보 파기 시각 — 파기 뒤에는 실명 · 생년월일 · 연락처 · 마케팅 동의가 null 이고 연락처 해시만 남는다", nullable = true)
    private java.time.LocalDateTime personalDataPurgedAt;

    // ── 본인 인증 (회원가입 시 PASS 인증값) ──

    @Schema(description = "실명 (회원가입 시 본인인증 결과, 반려 정보 파기 뒤 null — 반려 + 14일)", example = "홍길동")
    private String name;

    @Schema(description = "생년월일 (회원가입 시 본인인증 결과, 반려 정보 파기 뒤 null, YYYY-MM-DD)", example = "1990-01-01")
    private String birthday;

    @Schema(description = "연락처 (회원가입 시 본인인증 결과, 반려 정보 파기 뒤 null)", example = "010-1234-5678")
    private String phoneNumber;

    @Schema(description = "이전 반려 이력(12-03 수정요청 A-2) — 같은 연락처로 반려된 이전 신청, 최근 반려 순. 없으면 빈 배열. "
            + "참고용이다(신청을 막지 않는다). 반려 + 1년이 지난 반려는 해시가 지워져 나오지 않는다")
    private java.util.List<showroomz.api.admin.common.PreviousRejection> previousRejections;

    @Schema(description = "인증 수단 코드 (현재 PASS만 예정)", example = "PASS")
    private String verificationMethod;

    @Schema(description = "인증 수단 표시명", example = "휴대폰 본인인증(PASS)")
    private String verificationMethodLabel;

    @Schema(description = "본인인증 시각(어-26) — 소비자 계정의 마지막 PASS 인증(가입 · 재인증). 본인인증 없이 가입한 계정 · 반려 정보 파기 뒤면 null",
            nullable = true)
    private java.time.LocalDateTime identityVerifiedAt;

    // ── 플랫폼 ──

    @Schema(description = "활동 SNS 플랫폼", example = "INSTAGRAM")
    private SnsType snsType;

    @Schema(description = "채널 주소", example = "https://instagram.com/my_channel")
    private String channelUrl;

    @Schema(description = "계정 아이디", example = "my_channel")
    private String accountId;

    @Schema(description = "팔로워 수 (반려 시 null/파기)", example = "10000")
    private Integer followerCount;

    @Schema(description = "업무용 이메일 (반려 시 null/파기)", example = "business@creator.com")
    private String businessEmail;

    @Schema(description = "마케팅 정보 수신 동의 (반려 시 null/파기)", example = "true")
    private Boolean marketingAgree;

    // ── 초대한 브랜드 ──

    @Schema(description = "이 신청에 묶인 브랜드 초대 — 제안 링크로 들어와 신청한 경우만, 신청한 순서. 승인하면 그 브랜드와 연결된다. 없으면 빈 배열")
    private List<InvitingBrand> invitingBrands;

    // ── 처리 이력 ──

    @Schema(description = "처리 이력 (신청 접수, 승인/반려 등 시간순)")
    private List<ProcessingHistoryItem> processingHistory;
}
