package showroomz.api.design1021;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import showroomz.api.admin.creator.type.CreatorRejectionReasonType;
import showroomz.api.creator.auth.service.CreatorRejectionNotice;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 1021 설계서 9절 · 기-36 · 요청서 AF-24 — 반려 통지 하나가 어드민 미리보기 · 실제 메일 · 스튜디오 반려 모달의 문안이다. 사유마다 통지 라벨이
 * 정해져 있고 내부 라벨 · 상세 사유는 통지에 나가지 않는다. 「기타」만 운영자가 신청자에게 보내려고 적은 글이 나간다.
 */
@DisplayName("반려 통지 — 사유 4종 통지 라벨 · 「기타」 직접 입력 · 내부 라벨 미노출 · HTML 이스케이프")
class Design1021RejectionNoticeUnitTest {

    private static final LocalDate REJECTED_ON = LocalDate.of(2026, 10, 23);
    private static final String STUDIO = "https://studio.showroomz.test/login";

    @ParameterizedTest(name = "{0} → 통지 「{1}」")
    @CsvSource({
            "CHANNEL_PERFORMANCE_UNVERIFIABLE, 채널 실적 확인 불가",
            "IDENTITY_INFO_MISMATCH, 본인 인증 정보 불일치",
            "SUSPECTED_FAKE_FOLLOWERS, 채널 운영 기준 미충족"
    })
    @DisplayName("정형 사유 — 통지 라벨이 나간다 · 운영자가 적은 글이 섞여 들어와도 쓰지 않는다")
    void noticeLabelPerReason(CreatorRejectionReasonType type, String noticeLabel) {
        CreatorRejectionNotice notice = notice(type, "무시되는 글");

        assertThat(notice.noticeLabel()).isEqualTo(noticeLabel).isEqualTo(type.getNoticeLabel());
        assertThat(notice.rejectedOn()).isEqualTo(REJECTED_ON);
        assertThat(notice.mail().plainBody()).contains("반려 사유\n" + noticeLabel).doesNotContain("무시되는 글");
    }

    @Test
    @DisplayName("「기타」 — 신청자에게 보낼 사유가 라벨 자리에 나간다 · 아직 안 적었으면(미리보기) 「기타」")
    void otherUsesApplicantNotice() {
        assertThat(notice(CreatorRejectionReasonType.OTHER, "모집 분야와 맞지 않습니다.").mail().plainBody())
                .contains("반려 사유\n모집 분야와 맞지 않습니다.").doesNotContain("기타");
        assertThat(notice(CreatorRejectionReasonType.OTHER, null).noticeLabel()).isEqualTo("기타");
    }

    @Test
    @DisplayName("허위 팔로워 의심 — 내부 라벨은 통지 어디에도 없다(글 · HTML) · 재신청 대기 날짜도 없다")
    void internalLabelNeverLeaks() {
        CreatorRejectionNotice notice = notice(CreatorRejectionReasonType.SUSPECTED_FAKE_FOLLOWERS, null);

        assertThat(CreatorRejectionReasonType.SUSPECTED_FAKE_FOLLOWERS.getDescription()).isEqualTo("허위 팔로워 의심");
        assertThat(notice.mail().plainBody() + notice.mail().htmlBody())
                .doesNotContain("허위 팔로워", "2026.11.06", "14일").contains("지금 바로 다시 신청하실 수 있습니다.");
    }

    @Test
    @DisplayName("HTML — 이름 · 사유의 특수문자는 이스케이프한다")
    void htmlIsEscaped() {
        CreatorRejectionNotice notice = CreatorRejectionNotice.of(CreatorRejectionReasonType.OTHER,
                "<script>alert(1)</script>", "<b>이름</b>", REJECTED_ON, STUDIO);

        assertThat(notice.mail().htmlBody()).contains("&lt;script&gt;", "&lt;b&gt;이름", "href=\"" + STUDIO + "\"")
                .doesNotContain("<script>", "<b>");
    }

    @Test
    @DisplayName("코드 해석 — 4종만 받는다 · 모르는 코드 · null 은 빈 값")
    void fromCode() {
        assertThat(CreatorRejectionReasonType.fromCode("SUSPECTED_FAKE_FOLLOWERS"))
                .contains(CreatorRejectionReasonType.SUSPECTED_FAKE_FOLLOWERS);
        assertThat(CreatorRejectionReasonType.fromCode("FAKE_FOLLOWERS")).isEmpty();
        assertThat(CreatorRejectionReasonType.fromCode(null)).isEmpty();
        assertThat(CreatorRejectionReasonType.values()).hasSize(4);
    }

    private static CreatorRejectionNotice notice(CreatorRejectionReasonType type, String applicantNotice) {
        return CreatorRejectionNotice.of(type, applicantNotice, "뷰티 소연", REJECTED_ON, STUDIO);
    }
}
