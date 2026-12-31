package showroomz.global.service;

import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 입점 심사 결과 메일 4종 — 요청서 AF-26 「메일 문구」(2026-12-24 대표 결정). 제목 · 본문 · 버튼이 여기 한 곳에만 있다.
 *
 * <p>같은 줄에서 메일 HTML 과 어드민 통지 미리보기 글({@link #plainBody})을 함께 만든다 — 두 문안이 어긋나지 않게.
 */
public record OnboardingMail(String subject, String plainBody, String htmlBody) {

    private static final String SIGNATURE = "SHOWROOMZ 운영팀 드림";

    /** 1. 브랜드 승인. */
    public static OnboardingMail brandApproved(String brandName, String partnerLoginUrl) {
        return new Builder()
                .paragraph("안녕하세요, " + brandName + " 담당자님.")
                .paragraph("입점 심사가 완료되어 오늘부터 파트너센터를 이용하실 수 있습니다.",
                        "상품을 등록하고, 함께할 인플루언서에게 첫 공동구매를 제안해 보세요.")
                .button("파트너센터 시작하기", partnerLoginUrl)
                .paragraph("궁금한 점은 파트너센터 「연결·소통」의 운영팀 채널에 남겨 주시면 빠르게 도와드리겠습니다.")
                .build("[SHOWROOMZ] " + brandName + "의 입점을 환영합니다");
    }

    /** 2. 브랜드 반려 — 상세 사유는 적었을 때만 한 줄. */
    public static OnboardingMail brandRejected(String brandName, String reason, String reasonDetail, String partnerSignupUrl) {
        return new Builder()
                .paragraph("안녕하세요, " + brandName + " 담당자님.")
                .paragraph("SHOWROOMZ에 입점을 신청해 주셔서 감사합니다.", "아쉽게도 이번 신청은 아래 사유로 승인해 드리지 못했습니다.")
                .titled("반려 사유", reason, reasonDetail)
                .paragraph("내용을 보완해 지금 바로 다시 신청하실 수 있습니다.",
                        "제출하신 정보와 서류는 안전하게 삭제되어, 신청서는 처음부터 새로 작성해 주셔야 합니다.")
                .button("다시 신청하기", partnerSignupUrl)
                .build("[SHOWROOMZ] " + brandName + " 입점 심사 결과를 안내드립니다");
    }

    /** 3. 인플루언서 승인 — 제안 링크에서 수락하고 신청해 승인과 함께 수락된 제안이 있을 때만 「수락한 제안」이 붙는다. */
    public static OnboardingMail creatorApproved(String name, List<String> proposalBrands, String studioLoginUrl) {
        Builder builder = new Builder()
                .paragraph("안녕하세요, " + name + "님.")
                .paragraph("쇼룸 스튜디오 심사가 완료되어 오늘부터 이용하실 수 있습니다.",
                        "나만의 쇼룸을 꾸미고, 브랜드와 첫 공동구매를 시작해 보세요.");
        if (proposalBrands != null && !proposalBrands.isEmpty()) {
            builder.titled("수락한 제안", String.join(", ", proposalBrands) + " 브랜드 제안을 수락했어요");
        }
        return builder.button("쇼룸 스튜디오 시작하기", studioLoginUrl)
                .paragraph("궁금한 점은 쇼룸 스튜디오 「연결·소통」의 운영팀 채널에 남겨 주시면 빠르게 도와드리겠습니다.")
                .build("[SHOWROOMZ] " + name + "님, 쇼룸 스튜디오 이용이 승인되었습니다");
    }

    /** 4. 인플루언서 반려 — 통지용 사유만. 운영자의 상세 사유(내부 기록)는 받지 않는다. */
    public static OnboardingMail creatorRejected(String name, String noticeReason, String studioLoginUrl) {
        return new Builder()
                .paragraph("안녕하세요, " + name + "님.")
                .paragraph("쇼룸 스튜디오를 신청해 주셔서 감사합니다.", "아쉽게도 이번 신청은 아래 사유로 승인해 드리지 못했습니다.")
                .titled("반려 사유", noticeReason)
                .paragraph("내용을 확인하신 뒤 지금 바로 다시 신청하실 수 있습니다.")
                .button("다시 신청하기", studioLoginUrl)
                .build("[SHOWROOMZ] 쇼룸 스튜디오 심사 결과를 안내드립니다");
    }

    private static final class Builder {

        private final List<String> plain = new ArrayList<>();
        private final StringBuilder html = new StringBuilder(
                "<html><body style=\"font-family: sans-serif; line-height: 1.6; color: #222;\">");

        Builder paragraph(String... lines) {
            plain.add(String.join("\n", lines));
            html.append("<p>").append(escapedLines(List.of(lines))).append("</p>");
            return this;
        }

        /** 굵은 제목 + 줄. 빈 줄은 넣지 않는다. */
        Builder titled(String title, String... lines) {
            List<String> present = new ArrayList<>();
            for (String line : lines) {
                if (line != null && !line.isBlank()) {
                    present.add(line.strip());
                }
            }
            plain.add(title + "\n" + String.join("\n", present));
            html.append("<p><strong>").append(escape(title)).append("</strong><br/>").append(escapedLines(present)).append("</p>");
            return this;
        }

        Builder button(String label, String url) {
            plain.add("[" + label + "]");
            html.append("<p><a href=\"").append(escape(url))
                    .append("\" style=\"display:inline-block;padding:10px 18px;background:#111;color:#fff;"
                            + "text-decoration:none;border-radius:4px;\">").append(escape(label)).append("</a></p>");
            return this;
        }

        OnboardingMail build(String subject) {
            paragraph(SIGNATURE);
            // 이름 · 브랜드명은 신청자가 적은 값이다 — 제목에 줄바꿈이 섞이면 메일 헤더가 깨진다.
            return new OnboardingMail(subject.replaceAll("[\\r\\n]+", " "), String.join("\n\n", plain),
                    html.append("</body></html>").toString());
        }

        private static String escapedLines(List<String> lines) {
            return String.join("<br/>", lines.stream().map(line -> escape(line).replace("\n", "<br/>")).toList());
        }

        private static String escape(String text) {
            return HtmlUtils.htmlEscape(text);
        }
    }
}
