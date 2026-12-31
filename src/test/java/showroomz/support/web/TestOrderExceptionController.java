package showroomz.support.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.admin.transaction.dto.AdminOrderExceptionDto;
import showroomz.api.admin.transaction.service.AdminOrderExceptionService;
import showroomz.global.dto.PagingRequest;

/**
 * <b>테스트 전용</b> — 운영의 예외 관리 API(`/v1/admin/order-exceptions`)는 68 계획 · AH-18로 지웠다. 처리 지연 · 배송 예외 계산은 어드민 홈
 * 「주문 처리 지연 확인」 · 「교환 검수 기한 지남 확인」이 그대로 쓰므로, 그 계산을 보던 기존 테스트가 같은 주소로 읽도록 테스트 클래스패스에만 둔다.
 */
@RestController
@RequestMapping("/v1/admin/order-exceptions")
public class TestOrderExceptionController {

    private final AdminOrderExceptionService exceptionService;

    public TestOrderExceptionController(AdminOrderExceptionService exceptionService) {
        this.exceptionService = exceptionService;
    }

    @GetMapping
    public ResponseEntity<AdminOrderExceptionDto.ExceptionPage> getExceptions(
            @RequestParam(value = "tab", defaultValue = "DELAY") AdminOrderExceptionDto.ExceptionTab tab,
            @RequestParam(value = "kind", required = false) AdminOrderExceptionDto.ExceptionKind kind,
            @RequestParam(value = "keyword", required = false) String keyword,
            @ModelAttribute PagingRequest pagingRequest) {
        return ResponseEntity.ok(exceptionService.getExceptions(tab, kind, keyword, pagingRequest));
    }

    @GetMapping("/summary")
    public ResponseEntity<AdminOrderExceptionDto.ExceptionSummary> getSummary() {
        return ResponseEntity.ok(exceptionService.getSummary());
    }
}
