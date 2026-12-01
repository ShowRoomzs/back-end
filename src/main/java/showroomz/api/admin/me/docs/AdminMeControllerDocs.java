package showroomz.api.admin.me.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import showroomz.api.admin.me.dto.AdminMeResponse;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.app.auth.DTO.ErrorResponse;

@Tag(name = "Admin - Me", description = "운영자 내 정보 API")
public interface AdminMeControllerDocs {

    @Operation(summary = "운영자 내 정보 (어-16)",
            description = """
                    로그인한 운영자의 이름 · 이메일 · 권한. 탑바 표시용이다.

                    **권한:** ADMIN
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공",
                    content = @Content(schema = @Schema(implementation = AdminMeResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패 · 운영자 계정이 아님",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    AdminMeResponse me(@Parameter(hidden = true) UserPrincipal principal);
}
