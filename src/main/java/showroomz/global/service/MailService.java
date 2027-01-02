package showroomz.global.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import showroomz.global.config.properties.CompanyProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {

    private final JavaMailSender javaMailSender;
    private final MailLinks mailLinks;
    private final CompanyProperties companyProperties;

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
    public void sendLoginEmailChangedNotice(String oldEmail, String newEmail, String brandName, LocalDateTime changedAt) {
        send(oldEmail, NoticeMail.loginEmailChanged(brandName, newEmail, changedAt, companyProperties.getCs().getEmail()));
    }

    /** 탈퇴 결과 메일의 받는 쪽(55 계획서 M10 · 51 설계서 8절 D-3) — 문안은 {@link NoticeMail} 이 만든다. */
    public enum WithdrawalAudience {
        BRAND, CREATOR
    }

    /** §51-5 탈퇴 승인 통지 — 시안 4-I 「결과는 이메일로 안내됩니다」. 수신처는 파기 전에 읽은 주소다. */
    @Async
    public void sendMemberWithdrawalApprovedEmail(String to, WithdrawalAudience audience, String memberName,
                                                  LocalDateTime processedAt) {
        send(to, audience == WithdrawalAudience.BRAND
                ? NoticeMail.brandWithdrawn(memberName, processedAt)
                : NoticeMail.creatorWithdrawn(memberName, processedAt));
    }

    /** §51-5 탈퇴 반려 통지 — 사유 · 운영자 안내가 가공 없이 실린다. 바로 다시 신청할 수 있다. */
    @Async
    public void sendMemberWithdrawalRejectedEmail(String to, WithdrawalAudience audience, String memberName,
                                                  String reasonLabel, String note) {
        send(to, audience == WithdrawalAudience.BRAND
                ? NoticeMail.brandWithdrawalRejected(memberName, reasonLabel, note, mailLinks.partnerAccount())
                : NoticeMail.creatorWithdrawalRejected(memberName, reasonLabel, note, mailLinks.studioAccount()));
    }

    /** 반려 상품 재발송비 미결제 고지(12-03_1 수정요청 C · 약관 제24조③) — 앱 알림과 같은 회차에 보낸다. 버튼은 그 건의 상세를 연다. */
    @Async
    public void sendClaimStorageNotice(String to, Long claimId, String productName, int seq, int amount,
                                       LocalDateTime notifiedAt, int storageMonths) {
        send(to, NoticeMail.claimStorage(productName, seq, amount, notifiedAt, storageMonths, mailLinks.claimDetail(claimId)));
    }

    private void send(String to, NoticeMail mail) {
        sendEmail(to, mail.subject(), mail.htmlBody());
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
