package showroomz.api.seller.proposal.controller;

import org.springframework.security.core.context.SecurityContextHolder;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

final class CurrentSeller {

    private CurrentSeller() {
    }

    static String email() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (!(principal instanceof UserPrincipal userPrincipal)) {
            throw new BusinessException(ErrorCode.INVALID_AUTH_INFO);
        }
        return userPrincipal.getUsername();
    }
}
