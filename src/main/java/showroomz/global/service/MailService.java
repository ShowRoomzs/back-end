package showroomz.global.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {

    private static final String OPS_TEAM = "SHOWROOMZ 운영팀";
    private static final DateTimeFormatter SELLER_MAIL_DATETIME =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");

    private final JavaMailSender javaMailSender;

    /**
     * 입점 심사 결과 4종(브랜드 · 인플루언서 × 승인 · 반려 · AF-26) — 문안은 {@link OnboardingMail} 이 만든다. 결과를 돌려준다:
     * 실패하면 미래가 예외로 끝나고, 부르는 쪽이 신청 상세의 {@code noticeSent} 로 기록한다.
     */
    @Async
    public java.util.concurrent.CompletableFuture<Void> sendOnboardingResult(String to, OnboardingMail mail) {
        sendEmail(to, mail.subject(), mail.htmlBody());
        return java.util.concurrent.CompletableFuture.completedFuture(null);
    }

    /**
     * §15-5 로그인 이메일 변경 통지 — 구 이메일로 발송한다. UI에는 노출되지 않는 BE 전용 안전장치로,
     * 계정 탈취로 이메일이 바뀌었을 때 원 소유자가 인지할 수 있게 한다.
     */
    @Async
    public void sendLoginEmailChangedNotice(String oldEmail, String newEmail, LocalDateTime changedAt) {
        String safeNewEmail = HtmlUtils.htmlEscape(newEmail);
        String when = KstDates.toKst(changedAt).format(SELLER_MAIL_DATETIME);
        String subject = "[SHOWROOMZ] 로그인 이메일이 변경되었습니다.";
        String text = String.format("""
                <html>
                <body style="font-family: sans-serif; line-height: 1.6; color: #222;">
                    <p>안녕하세요.</p>
                    <p>회원님의 SHOWROOMZ 파트너센터 로그인 이메일이 변경되었습니다.</p>
                    <p><strong>■ 변경 정보</strong><br/>
                    변경일시: %s<br/>
                    변경된 이메일: %s</p>
                    <p>본인이 요청하지 않은 변경이라면 즉시 SHOWROOMZ 고객센터로 문의해 주세요.</p>
                    <p>감사합니다.<br/>%s 드림</p>
                </body>
                </html>
                """,
                when, safeNewEmail, OPS_TEAM);

        sendEmail(oldEmail, subject, text);
    }

    /**
     * 탈퇴 결과 메일의 받는 쪽(55 계획서 M10 · 51 설계서 8절 D-3) — 호칭 · 처리 뒤 안내만 다르다. 회원 유형별로 메서드를 다시 만들지 않는다.
     * 브랜드 안내는 파트너 시안 M5 고지, 인플루언서 안내는 「스튜디오 자격만 해지 · 소비자 계정은 그대로」(§51-5)다.
     */
    public enum WithdrawalAudience {
        BRAND("브랜드", "파트너센터", List.of(
                "로그인이 차단되어 파트너센터에 접속할 수 없습니다.",
                "상품과 공구 게시물은 비공개로 내려갔습니다.",
                "거래 기록은 법정 보존 기간 동안 플랫폼에 남습니다(소비자 분쟁·세무 대응 근거).",
                "같은 사업자등록번호로 재가입할 수 있으나 이전 데이터는 승계되지 않습니다.")),
        CREATOR("인플루언서", "쇼룸 스튜디오", List.of(
                "쇼룸 스튜디오에 로그인할 수 없고 쇼룸은 더 이상 노출되지 않습니다.",
                "계약 · 정산 기록은 법정 보존 기간 동안 플랫폼에 남습니다.",
                "SHOWROOMZ 앱 계정은 그대로 이용할 수 있습니다.",
                "다시 활동하려면 쇼룸 스튜디오 입점을 새로 신청해 주세요."));

        private final String label;
        private final String service;
        private final List<String> approvedNotes;

        WithdrawalAudience(String label, String service, List<String> approvedNotes) {
            this.label = label;
            this.service = service;
            this.approvedNotes = approvedNotes;
        }
    }

    /** §51-5 탈퇴 승인 통지 — 시안 4-I 「결과는 이메일로 안내됩니다」. 수신처는 파기 전에 읽은 주소다. */
    @Async
    public void sendMemberWithdrawalApprovedEmail(String to, WithdrawalAudience audience, String memberName,
                                                  LocalDateTime processedAt) {
        String subject = "[SHOWROOMZ] " + audience.label + " 탈퇴가 처리되었습니다.";
        StringBuilder notes = new StringBuilder();
        for (String note : audience.approvedNotes) {
            notes.append("· ").append(HtmlUtils.htmlEscape(note)).append("<br/>");
        }
        String text = String.format("""
                <html>
                <body style="font-family: sans-serif; line-height: 1.6; color: #222;">
                    <p>안녕하세요, %s 님.</p>
                    <p>신청하신 %s 탈퇴가 처리되었습니다.</p>
                    <p><strong>■ 처리 정보</strong><br/>
                    처리일시: %s<br/>
                    담당 관리자: %s</p>
                    <p><strong>■ 안내</strong><br/>%s</p>
                    <p>그동안 SHOWROOMZ 를 이용해 주셔서 감사합니다.<br/>%s 드림</p>
                </body>
                </html>
                """,
                HtmlUtils.htmlEscape(nameOrDefault(memberName, audience)), audience.service,
                KstDates.toKst(processedAt).format(SELLER_MAIL_DATETIME), OPS_TEAM, notes, OPS_TEAM);

        sendEmail(to, subject, text);
    }

    /** §51-5 탈퇴 반려 통지 — 사유 · 운영자 안내가 가공 없이 실린다. 남은 항목을 정리한 뒤 바로 다시 신청할 수 있다. */
    @Async
    public void sendMemberWithdrawalRejectedEmail(String to, WithdrawalAudience audience, String memberName,
                                                  String reasonLabel, String note, LocalDateTime processedAt) {
        String subject = "[SHOWROOMZ] " + audience.label + " 탈퇴 신청이 반려되었습니다.";
        String noteBlock = note != null && !note.isBlank()
                ? "<p><strong>■ 운영팀 안내</strong><br/>" + HtmlUtils.htmlEscape(note.strip()) + "</p>" : "";
        String text = String.format("""
                <html>
                <body style="font-family: sans-serif; line-height: 1.6; color: #222;">
                    <p>안녕하세요, %s 님.</p>
                    <p>신청하신 %s 탈퇴가 아래 사유로 반려되었습니다. 계정은 그대로 이용할 수 있습니다.</p>
                    <p><strong>■ 반려 정보</strong><br/>
                    반려일시: %s<br/>
                    담당 관리자: %s</p>
                    <p><strong>■ 반려 사유</strong> %s</p>
                    %s
                    <p>남은 항목을 정리한 뒤 %s 기본정보 관리에서 다시 신청할 수 있습니다.</p>
                    <p>감사합니다.<br/>%s 드림</p>
                </body>
                </html>
                """,
                HtmlUtils.htmlEscape(nameOrDefault(memberName, audience)), audience.service,
                KstDates.toKst(processedAt).format(SELLER_MAIL_DATETIME), OPS_TEAM, HtmlUtils.htmlEscape(reasonLabel), noteBlock,
                audience.service, OPS_TEAM);

        sendEmail(to, subject, text);
    }

    private static String nameOrDefault(String memberName, WithdrawalAudience audience) {
        return memberName == null || memberName.isBlank() ? audience.label + " 담당자" : memberName;
    }

    /**
     * 반려 상품 재발송비 미결제 고지(12-03_1 수정요청 C · 약관 제24조③) — 앱 알림과 같은 회차에 보낸다. 「마지막 고지일부터 3개월이 지나면
     * 폐기될 수 있음」 문구가 본문에 반드시 들어간다(약관이 요구하는 고지 내용).
     */
    @Async
    public void sendClaimStorageNotice(String to, String productName, int seq, int amount, LocalDateTime notifiedAt,
                                       int storageMonths) {
        String safeProduct = HtmlUtils.htmlEscape(productName);
        String when = KstDates.toKst(notifiedAt).format(SELLER_MAIL_DATETIME);
        String subject = "[SHOWROOMZ] 반려 상품 재발송비 미결제 안내 (" + seq + "회차)";
        String text = String.format("""
                <html>
                <body style="font-family: sans-serif; line-height: 1.6; color: #222;">
                    <p>안녕하세요, SHOWROOMZ입니다.</p>
                    <p>검수에서 반려된 <strong>%s</strong>의 재발송비 %,d원이 결제 기한까지 결제되지 않았습니다.</p>
                    <p><strong>■ 고지 정보</strong><br/>
                    고지 회차: %d회차<br/>
                    고지 일시: %s</p>
                    <p><strong>■ 안내</strong><br/>
                    SHOWROOMZ 앱의 반품·교환 상세에서 재발송비를 결제하시면 상품을 다시 보내 드립니다.<br/>
                    <strong>마지막 고지일부터 %d개월이 지나면 상품이 폐기될 수 있습니다.</strong></p>
                    <p>감사합니다.<br/>%s 드림</p>
                </body>
                </html>
                """,
                safeProduct, amount, seq, when, storageMonths, OPS_TEAM);
        sendEmail(to, subject, text);
    }

    private void sendEmail(String to, String subject, String text) {
        try {
            MimeMessage mimeMessage = javaMailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, false, "UTF-8");
            
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, true); // true = HTML
            
            javaMailSender.send(mimeMessage);
            log.info("Sent email to: {}", to);
            
        } catch (MessagingException e) {
            log.error("Failed to send email", e);
            // 메일 발송 실패가 비즈니스 로직 전체를 롤백시키지 않도록 로그만 남기거나 
            // 필요 시 예외를 던져 처리할 수 있습니다.
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}
