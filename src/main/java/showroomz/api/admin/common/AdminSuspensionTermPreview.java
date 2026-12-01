package showroomz.api.admin.common;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.member.common.service.SanctionTermPolicy;

import java.time.LocalDateTime;

/**
 * 정지 모달(M1) 미리보기 재료 — 「이의 신청 기한 · 통지 후 3영업일 이상 · 2026.10.22까지」 · 「소명 검토 · 접수 후 N영업일」(1021 설계서 7-2).
 * 정지 뒤 응답({@code term})에만 있던 값을 정지 <b>전</b> 사유 목록 API 에 싣는다 — 브랜드 · 인플루언서 · 소비자가 같은 모양을 쓴다.
 *
 * <p>미리보기 날짜는 응답 시각 기준이다 — 모달을 연 채 날을 넘기면 달라질 수 있어, 저장 시 서버가 다시 계산한 정지 응답의
 * {@code term.appealDeadlineAt}이 진실이다(FE 는 그 값으로 맞춰 그린다). 영업일 수는 공휴일 API 로 FE 가 직접 셀 때 쓴다.
 */
@Schema(name = "AdminSuspensionTermPreview", description = "정지 모달 미리보기 — 이의 신청 기한 영업일 · 지금 정지하면 잡힐 기한 · 소명 검토 영업일")
public record AdminSuspensionTermPreview(
        @Schema(description = "이의 신청 기한 영업일 수 — 브랜드 · 인플루언서 통지 + N영업일 23:59:59(member.sanction.appeal-business-days) · "
                + "「통지 후 N영업일 이상」. 소비자는 달력일이라 null(appealDays · appealPeriodLabel)", example = "3", nullable = true)
        Integer appealBusinessDays,
        @Schema(description = "지금 정지하면 잡힐 이의 신청 기한 — 응답 시각 기준 미리보기(통지가 비영업일이면 다음 영업일부터 센다 · 공휴일 반영). "
                + "저장 값은 정지 응답의 term.appealDeadlineAt", example = "2026-10-22T23:59:59") LocalDateTime appealDeadlineAt,
        @Schema(description = "소명 검토 N영업일 — 운영자 처리 기한 · 표시만. [정책값 미정]이면 null", nullable = true)
        Integer appealReviewBusinessDays,
        @Schema(description = "이의 신청 기한 일수 — appealDayUnit 단위", example = "3") int appealDays,
        @Schema(description = "CALENDAR_DAY(소비자 · 통지받은 날부터 N일 · 소비자 약관 제32조①) · BUSINESS_DAY(브랜드 · 인플루언서)",
                example = "BUSINESS_DAY") String appealDayUnit,
        @Schema(description = "기한 문구 — 「통지 후 7일」(소비자) · 「통지 후 3영업일」", example = "통지 후 3영업일") String appealPeriodLabel) {

    /** 브랜드 · 인플루언서. */
    public static AdminSuspensionTermPreview of(SanctionTermPolicy policy, LocalDateTime now) {
        int days = policy.appealBusinessDays();
        return new AdminSuspensionTermPreview(days, policy.appealDeadline(now), policy.appealReviewBusinessDays(), days,
                showroomz.api.common.account.dto.MemberAccountStatusResponse.BUSINESS_DAY, "통지 후 " + days + "영업일");
    }

    /** 소비자 — 통지받은 날부터 N일(2026-11-29 수정 요청 1). */
    public static AdminSuspensionTermPreview ofUser(SanctionTermPolicy policy, LocalDateTime now) {
        int days = policy.userAppealDays();
        return new AdminSuspensionTermPreview(null, policy.userAppealDeadline(now), policy.appealReviewBusinessDays(), days,
                showroomz.api.common.account.dto.MemberAccountStatusResponse.CALENDAR_DAY, "통지 후 " + days + "일");
    }
}
