package showroomz.api.creator.auth.service;

import lombok.Getter;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

/** 심사 중인 신청자의 스튜디오 로그인 — 403 {@code ACCOUNT_NOT_APPROVED}. 로그인에 실린 초대 코드를 그 신청에 묶을 수 있게 누구인지 함께 넘긴다. */
@Getter
public class PendingApplicantLoginException extends BusinessException {

    private final Long userId;

    public PendingApplicantLoginException(Long userId) {
        super(ErrorCode.ACCOUNT_NOT_APPROVED);
        this.userId = userId;
    }
}
