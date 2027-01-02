package showroomz.global.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("메일 문구 — 2027-01-02 수정 요청(AF-26 · AF-62)")
class NoticeMailUnitTest {

    private static final LocalDateTime AT = KstDates.fromKst(LocalDateTime.of(2027, 1, 2, 19, 30));

    @Test
    @DisplayName("5 — 로그인 이메일 변경: 브랜드명 · 변경일시 · 운영팀 이메일 · 버튼 없음")
    void loginEmailChanged() {
        NoticeMail mail = NoticeMail.loginEmailChanged("라온스킨", "new@brand.test", AT, "ops@showroomz.test");

        assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 파트너센터 로그인 이메일이 변경되었습니다");
        assertThat(mail.plainBody()).isEqualTo("""
                안녕하세요, 라온스킨 담당자님.

                파트너센터 로그인 이메일이 아래와 같이 변경되었습니다.
                이제 새 이메일로 로그인해 주세요.

                새 로그인 이메일
                new@brand.test
                2027.01.02 19:30 변경

                직접 변경하지 않으셨다면 ops@showroomz.test로 바로 알려 주세요. 확인 후 계정을 보호해 드리겠습니다.

                SHOWROOMZ 운영팀 드림""");
        assertThat(mail.htmlBody()).doesNotContain("<a ", "<p>")
                .contains("<p style=\"margin:0 0 16px;\">파트너센터 로그인 이메일이 아래와 같이 변경되었습니다.<br/>이제 새 이메일로 로그인해 주세요.</p>");
    }

    @Test
    @DisplayName("6 — 브랜드 탈퇴 승인")
    void brandWithdrawn() {
        NoticeMail mail = NoticeMail.brandWithdrawn("라온스킨", AT);

        assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 라온스킨의 탈퇴가 완료되었습니다");
        assertThat(mail.plainBody()).isEqualTo("""
                안녕하세요, 라온스킨 담당자님.

                신청하신 파트너센터 탈퇴가 2027.01.02에 완료되었습니다.

                탈퇴 후 안내
                · 파트너센터에 더 이상 로그인하실 수 없습니다.
                · 상품과 공구 게시물은 모두 비공개로 전환되었습니다.
                · 거래 기록은 법에서 정한 기간 동안 보관한 뒤 삭제합니다.
                · 같은 사업자등록번호로 다시 가입하실 수 있지만, 이전 데이터는 이어지지 않습니다.

                그동안 SHOWROOMZ와 함께해 주셔서 감사합니다.

                SHOWROOMZ 운영팀 드림""");
    }

    @Test
    @DisplayName("7 — 인플루언서 탈퇴 승인")
    void creatorWithdrawn() {
        NoticeMail mail = NoticeMail.creatorWithdrawn("소연의 쇼룸", AT);

        assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 소연의 쇼룸님의 쇼룸 스튜디오 탈퇴가 완료되었습니다");
        assertThat(mail.plainBody()).isEqualTo("""
                안녕하세요, 소연의 쇼룸님.

                신청하신 쇼룸 스튜디오 탈퇴가 2027.01.02에 완료되었습니다.

                탈퇴 후 안내
                · 쇼룸 스튜디오에 더 이상 로그인하실 수 없고, 쇼룸은 소비자에게 보이지 않습니다.
                · SHOWROOMZ 앱은 지금 계정으로 계속 이용하실 수 있습니다.
                · 계약과 정산 기록은 법에서 정한 기간 동안 보관한 뒤 삭제합니다.
                · 다시 활동하시려면 쇼룸 스튜디오를 새로 신청해 주세요.

                그동안 SHOWROOMZ와 함께해 주셔서 감사합니다.

                SHOWROOMZ 운영팀 드림""");
    }

    @Test
    @DisplayName("8 — 탈퇴 반려: 브랜드 · 인플루언서 호칭 · 안내가 비면 그 줄이 없다 · 인디고 버튼")
    void withdrawalRejected() {
        NoticeMail brand = NoticeMail.brandWithdrawalRejected("라온스킨", "남은 정산 있음", "정산 뒤 신청해 주세요.", "https://s.test/a?tab=account");

        assertThat(brand.subject()).isEqualTo("[SHOWROOMZ] 탈퇴 신청 결과를 안내드립니다");
        assertThat(brand.plainBody()).isEqualTo("""
                안녕하세요, 라온스킨 담당자님.

                신청하신 파트너센터 탈퇴는 아래 사유로 처리해 드리지 못했습니다.
                계정은 지금처럼 그대로 이용하실 수 있습니다.

                반려 사유
                남은 정산 있음
                정산 뒤 신청해 주세요.

                내용을 확인하신 뒤 「기본정보 관리」에서 다시 신청하실 수 있습니다.

                [기본정보 관리로 이동]

                SHOWROOMZ 운영팀 드림""");
        assertThat(brand.htmlBody()).contains("<a href=\"https://s.test/a?tab=account\" style=\"display:inline-block;padding:10px 18px;"
                + "background:#3B5BDB;color:#ffffff;text-decoration:none;border-radius:4px;\">기본정보 관리로 이동</a>");

        NoticeMail creator = NoticeMail.creatorWithdrawalRejected("소연의 쇼룸", "남은 정산 있음", " ", "https://c.test");
        assertThat(creator.plainBody()).startsWith("안녕하세요, 소연의 쇼룸님.\n\n신청하신 쇼룸 스튜디오 탈퇴는")
                .contains("반려 사유\n남은 정산 있음\n\n내용을 확인하신 뒤");
    }

    @Test
    @DisplayName("9 — 재발송비 미결제: 약관 고지 문장 · 로즈 버튼 · 상품명 이스케이프")
    void claimStorage() {
        NoticeMail mail = NoticeMail.claimStorage("<b>세럼</b>", 2, 3_500, AT, 3, "https://m.test/claim/7");

        assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 재발송비를 결제해 주세요 (2차 안내)");
        assertThat(mail.plainBody()).isEqualTo("""
                안녕하세요, SHOWROOMZ입니다.

                반품·교환이 반려된 상품의 재발송비가 아직 결제되지 않았습니다.
                결제해 주시면 상품을 다시 보내 드립니다.

                상품 <b>세럼</b>
                재발송비 3,500원
                안내한 날 2027.01.02

                마지막 안내일부터 3개월이 지나도 결제되지 않으면 상품이 폐기될 수 있습니다.

                [재발송비 결제하기]

                SHOWROOMZ 운영팀 드림""");
        assertThat(mail.htmlBody()).contains("&lt;b&gt;세럼", "href=\"https://m.test/claim/7\"", "background:#F2456E")
                .doesNotContain("<b>", "#111");
    }

    @Test
    @DisplayName("1 ~ 4 — 입점 심사 메일 버튼은 인디고")
    void onboardingButtonColor() {
        assertThat(List.of(OnboardingMail.brandApproved("라온스킨", "https://s.test"),
                OnboardingMail.brandRejected("라온스킨", "사유", null, "https://s.test"),
                OnboardingMail.creatorApproved("김소연", List.of(), "https://c.test"),
                OnboardingMail.creatorRejected("김소연", "사유", "https://c.test")))
                .allSatisfy(mail -> assertThat(mail.htmlBody()).contains("background:#3B5BDB;color:#ffffff").doesNotContain("#111"));
    }
}
