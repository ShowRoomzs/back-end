package showroomz.api.admin.me.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.admin.me.docs.AdminMeControllerDocs;
import showroomz.api.admin.me.dto.AdminMeResponse;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@RestController
@RequestMapping("/v1/admin/me")
@RequiredArgsConstructor
public class AdminMeController implements AdminMeControllerDocs {

    private final SellerRepository sellers;

    @Override
    @GetMapping
    public AdminMeResponse me(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        return sellers.findById(principal.getUserId())
                .filter(admin -> admin.getRoleType() == RoleType.ADMIN)
                .map(admin -> new AdminMeResponse(admin.getId(),
                        admin.getName() == null || admin.getName().isBlank() ? "운영자" : admin.getName(),
                        admin.getEmail(), admin.getRoleType().name(), admin.getRoleType().getDisplayName()))
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS));
    }
}
