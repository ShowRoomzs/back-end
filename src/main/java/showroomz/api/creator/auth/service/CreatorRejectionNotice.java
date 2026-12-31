package showroomz.api.creator.auth.service;

import showroomz.api.admin.creator.type.CreatorRejectionReasonType;
import showroomz.global.service.OnboardingMail;

import java.time.LocalDate;

/**
 * 인플루언서 입점 반려 통지 — 1021 결정 노트 기-36 · 요청서 AF-24 · AF-26.
 *
 * <p>신청자에게 가는 사유({@code noticeLabel}) 하나만 담는다 — 정형 사유의 통지 라벨이고, 「기타」면 운영자가 신청자에게 보내려고 적은
 * 글이다. 내부 기록({@code rejectReasonDetail})은 담지 않는다. 어드민 「신청자 통지 미리보기」와 실제 발송 메일이 이 하나를 쓴다.
 */
public record CreatorRejectionNotice(CreatorRejectionReasonType reasonType, String noticeLabel, LocalDate rejectedOn,
                                     OnboardingMail mail) {

    public static CreatorRejectionNotice of(CreatorRejectionReasonType reasonType, String applicantNotice, String name,
                                            LocalDate rejectedOn, String studioLoginUrl) {
        String label = reasonType.noticeLabel(applicantNotice);
        return new CreatorRejectionNotice(reasonType, label, rejectedOn,
                OnboardingMail.creatorRejected(name, label, studioLoginUrl));
    }
}
