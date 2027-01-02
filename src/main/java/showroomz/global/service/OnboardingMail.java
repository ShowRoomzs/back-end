package showroomz.global.service;

import java.util.List;

/**
 * 입점 심사 결과 메일 4종 — 요청서 AF-26 「메일 문구」(2026-12-24 대표 결정). 제목 · 본문 · 버튼이 여기 한 곳에만 있다.
 *
 * <p>같은 줄에서 메일 HTML 과 어드민 통지 미리보기 글({@link #plainBody})을 함께 만든다 — 두 문안이 어긋나지 않게.
 */
public record OnboardingMail(String subject, String plainBody, String htmlBody) {

    /** 1. 브랜드 승인. */
    public static OnboardingMail brandApproved(String brandName, String partnerLoginUrl) {
        return of("[SHOWROOMZ] " + brandName + "의 입점을 환영합니다", new MailBody()
                .paragraph("안녕하세요, " + brandName + " 담당자님.")
                .paragraph("입점 심사가 완료되어 오늘부터 파트너센터를 이용하실 수 있습니다.",
                        "상품을 등록하고, 함께할 인플루언서에게 첫 공동구매를 제안해 보세요.")
                .button("파트너센터 시작하기", partnerLoginUrl, MailBody.BUSINESS_BUTTON)
                .paragraph("궁금한 점은 파트너센터 「연결·소통」의 운영팀 채널에 남겨 주시면 빠르게 도와드리겠습니다."));
    }

    /** 2. 브랜드 반려 — 상세 사유는 적었을 때만 한 줄. */
    public static OnboardingMail brandRejected(String brandName, String reason, String reasonDetail, String partnerSignupUrl) {
        return of("[SHOWROOMZ] " + brandName + " 입점 심사 결과를 안내드립니다", new MailBody()
                .paragraph("안녕하세요, " + brandName + " 담당자님.")
                .paragraph("SHOWROOMZ에 입점을 신청해 주셔서 감사합니다.", "아쉽게도 이번 신청은 아래 사유로 승인해 드리지 못했습니다.")
                .titled("반려 사유", reason, reasonDetail)
                .paragraph("내용을 보완해 지금 바로 다시 신청하실 수 있습니다.",
                        "제출하신 정보와 서류는 안전하게 삭제되어, 신청서는 처음부터 새로 작성해 주셔야 합니다.")
                .button("다시 신청하기", partnerSignupUrl, MailBody.BUSINESS_BUTTON));
    }

    /** 3. 인플루언서 승인 — 제안 링크에서 수락하고 신청해 승인과 함께 수락된 제안이 있을 때만 「수락한 제안」이 붙는다. */
    public static OnboardingMail creatorApproved(String name, List<String> proposalBrands, String studioLoginUrl) {
        MailBody body = new MailBody()
                .paragraph("안녕하세요, " + name + "님.")
                .paragraph("쇼룸 스튜디오 심사가 완료되어 오늘부터 이용하실 수 있습니다.",
                        "나만의 쇼룸을 꾸미고, 브랜드와 첫 공동구매를 시작해 보세요.");
        if (proposalBrands != null && !proposalBrands.isEmpty()) {
            body.titled("수락한 제안", String.join(", ", proposalBrands) + " 브랜드 제안을 수락했어요");
        }
        body.button("쇼룸 스튜디오 시작하기", studioLoginUrl, MailBody.BUSINESS_BUTTON)
                .paragraph("궁금한 점은 쇼룸 스튜디오 「연결·소통」의 운영팀 채널에 남겨 주시면 빠르게 도와드리겠습니다.");
        return of("[SHOWROOMZ] " + name + "님, 쇼룸 스튜디오 이용이 승인되었습니다", body);
    }

    /** 4. 인플루언서 반려 — 통지용 사유만. 운영자의 상세 사유(내부 기록)는 받지 않는다. */
    public static OnboardingMail creatorRejected(String name, String noticeReason, String studioLoginUrl) {
        return of("[SHOWROOMZ] 쇼룸 스튜디오 심사 결과를 안내드립니다", new MailBody()
                .paragraph("안녕하세요, " + name + "님.")
                .paragraph("쇼룸 스튜디오를 신청해 주셔서 감사합니다.", "아쉽게도 이번 신청은 아래 사유로 승인해 드리지 못했습니다.")
                .titled("반려 사유", noticeReason)
                .paragraph("내용을 확인하신 뒤 지금 바로 다시 신청하실 수 있습니다.")
                .button("다시 신청하기", studioLoginUrl, MailBody.BUSINESS_BUTTON));
    }

    private static OnboardingMail of(String subject, MailBody body) {
        body.sign();
        return new OnboardingMail(MailBody.subject(subject), body.plain(), body.html());
    }
}
