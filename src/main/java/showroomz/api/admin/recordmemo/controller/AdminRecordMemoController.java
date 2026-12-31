package showroomz.api.admin.recordmemo.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import showroomz.api.admin.recordmemo.docs.AdminRecordMemoControllerDocs;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.api.admin.recordmemo.service.AdminRecordMemoService;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@RestController
@RequestMapping("/v1/admin/record-memos")
@RequiredArgsConstructor
public class AdminRecordMemoController implements AdminRecordMemoControllerDocs {

    private final AdminRecordMemoService memoService;

    @Override
    @GetMapping("/{targetType}/{targetId}")
    public AdminRecordMemoDto.MemoPage memos(@PathVariable RecordMemoTarget targetType, @PathVariable Long targetId,
                                             @ModelAttribute PagingRequest paging,
                                             @AuthenticationPrincipal UserPrincipal principal) {
        return memoService.page(targetType, targetId, paging, operator(principal));
    }

    @Override
    @PostMapping("/{targetType}")
    public AdminRecordMemoDto.CreateResponse create(@PathVariable RecordMemoTarget targetType,
                                                    @Valid @RequestBody AdminRecordMemoDto.CreateRequest request,
                                                    @AuthenticationPrincipal UserPrincipal principal) {
        return memoService.create(targetType, request, operator(principal));
    }

    private static Long operator(UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        return principal.getUserId();
    }
}
