package showroomz.global.service;

import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 입점 심사 밖의 안내 메일 5종 — 요청서 AF-62 「메일 문구」(2027-01-02). 제목 · 본문 · 버튼이 여기 한 곳에만 있다.
 * 입점 심사 결과 4종은 {@link OnboardingMail}.
 */
public record NoticeMail(String subject, String plainBody, String htmlBody) {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");

    /** 5. 로그인 이메일 변경 — 바꾸기 전 이메일로 보낸다. */
    static NoticeMail loginEmailChanged(String brandName, String newEmail, LocalDateTime changedAt, String opsEmail) {
        return of("[SHOWROOMZ] 파트너센터 로그인 이메일이 변경되었습니다", new MailBody()
                .paragraph("안녕하세요, " + brandOr(brandName) + " 담당자님.")
                .paragraph("파트너센터 로그인 이메일이 아래와 같이 변경되었습니다.", "이제 새 이메일로 로그인해 주세요.")
                .titled("새 로그인 이메일", newEmail, KstDates.toKst(changedAt).format(DATE_TIME) + " 변경")
                .paragraph("직접 변경하지 않으셨다면 " + opsEmail + "로 바로 알려 주세요. 확인 후 계정을 보호해 드리겠습니다."));
    }

    /** 6. 브랜드 탈퇴 승인. */
    static NoticeMail brandWithdrawn(String brandName, LocalDateTime processedAt) {
        String name = brandOr(brandName);
        return of("[SHOWROOMZ] " + name + "의 탈퇴가 완료되었습니다", new MailBody()
                .paragraph("안녕하세요, " + name + " 담당자님.")
                .paragraph("신청하신 파트너센터 탈퇴가 " + date(processedAt) + "에 완료되었습니다.")
                .titled("탈퇴 후 안내",
                        "· 파트너센터에 더 이상 로그인하실 수 없습니다.",
                        "· 상품과 공구 게시물은 모두 비공개로 전환되었습니다.",
                        "· 거래 기록은 법에서 정한 기간 동안 보관한 뒤 삭제합니다.",
                        "· 같은 사업자등록번호로 다시 가입하실 수 있지만, 이전 데이터는 이어지지 않습니다.")
                .paragraph("그동안 SHOWROOMZ와 함께해 주셔서 감사합니다."));
    }

    /** 7. 인플루언서 탈퇴 승인 — 소비자 계정은 그대로다. */
    static NoticeMail creatorWithdrawn(String showroomName, LocalDateTime processedAt) {
        String name = creatorOr(showroomName);
        return of("[SHOWROOMZ] " + name + "님의 쇼룸 스튜디오 탈퇴가 완료되었습니다", new MailBody()
                .paragraph("안녕하세요, " + name + "님.")
                .paragraph("신청하신 쇼룸 스튜디오 탈퇴가 " + date(processedAt) + "에 완료되었습니다.")
                .titled("탈퇴 후 안내",
                        "· 쇼룸 스튜디오에 더 이상 로그인하실 수 없고, 쇼룸은 소비자에게 보이지 않습니다.",
                        "· SHOWROOMZ 앱은 지금 계정으로 계속 이용하실 수 있습니다.",
                        "· 계약과 정산 기록은 법에서 정한 기간 동안 보관한 뒤 삭제합니다.",
                        "· 다시 활동하시려면 쇼룸 스튜디오를 새로 신청해 주세요.")
                .paragraph("그동안 SHOWROOMZ와 함께해 주셔서 감사합니다."));
    }

    /** 8. 탈퇴 반려(브랜드) — 운영팀 안내는 적었을 때만 한 줄. */
    static NoticeMail brandWithdrawalRejected(String brandName, String reason, String note, String accountUrl) {
        return withdrawalRejected(brandOr(brandName) + " 담당자님", "파트너센터", reason, note, accountUrl);
    }

    /** 8. 탈퇴 반려(인플루언서). */
    static NoticeMail creatorWithdrawalRejected(String showroomName, String reason, String note, String accountUrl) {
        return withdrawalRejected(creatorOr(showroomName) + "님", "쇼룸 스튜디오", reason, note, accountUrl);
    }

    /** 9. 재발송비 미결제 안내 — 「마지막 안내일부터 N개월」은 소비자 약관 제24조가 정한 고지 내용이라 빼면 안 된다. */
    static NoticeMail claimStorage(String productName, int seq, int amount, LocalDateTime notifiedAt, int storageMonths,
                                   String claimUrl) {
        return of("[SHOWROOMZ] 재발송비를 결제해 주세요 (" + seq + "차 안내)", new MailBody()
                .paragraph("안녕하세요, SHOWROOMZ입니다.")
                .paragraph("반품·교환이 반려된 상품의 재발송비가 아직 결제되지 않았습니다.", "결제해 주시면 상품을 다시 보내 드립니다.")
                .paragraph("상품 " + productName, "재발송비 " + String.format("%,d", amount) + "원", "안내한 날 " + date(notifiedAt))
                .paragraph("마지막 안내일부터 " + storageMonths + "개월이 지나도 결제되지 않으면 상품이 폐기될 수 있습니다.")
                .button("재발송비 결제하기", claimUrl, MailBody.CONSUMER_BUTTON));
    }

    private static NoticeMail withdrawalRejected(String addressee, String service, String reason, String note, String accountUrl) {
        return of("[SHOWROOMZ] 탈퇴 신청 결과를 안내드립니다", new MailBody()
                .paragraph("안녕하세요, " + addressee + ".")
                .paragraph("신청하신 " + service + " 탈퇴는 아래 사유로 처리해 드리지 못했습니다.", "계정은 지금처럼 그대로 이용하실 수 있습니다.")
                .titled("반려 사유", reason, note)
                .paragraph("내용을 확인하신 뒤 「기본정보 관리」에서 다시 신청하실 수 있습니다.")
                .button("기본정보 관리로 이동", accountUrl, MailBody.BUSINESS_BUTTON));
    }

    private static NoticeMail of(String subject, MailBody body) {
        body.sign();
        return new NoticeMail(MailBody.subject(subject), body.plain(), body.html());
    }

    private static String date(LocalDateTime serverTime) {
        return KstDates.toKst(serverTime).format(DATE);
    }

    private static String brandOr(String name) {
        return name == null || name.isBlank() ? "브랜드" : name;
    }

    private static String creatorOr(String name) {
        return name == null || name.isBlank() ? "인플루언서" : name;
    }
}
