package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.type.RefundTaskOrigin;
import showroomz.domain.order.type.RefundTaskStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 환불 관리 「처리할 일」 · 「기다리는 중」(68 계획 3-9 · AH-30 ①) — 목록 · 왼쪽 메뉴 숫자 · 홈 할 일이 모두 이 리더 하나를 쓴다.
 * 자동 환불은 커밋 직후 나가므로 대기 상태로 머물지 않는다 — 여기에는 넣지 않는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminRefundTodoReader {

    public enum Kind {
        /** 운영자가 보낸 환불 — 아직 나가지 않았다. */
        EXECUTE("환불하기"),
        /** 자동 환불이 2번 실패했거나 운영자가 보낸 뒤 실패했다. */
        RETRY("다시 보내기"),
        /** 계좌 송금 — 소비자가 환불계좌를 등록했다. */
        TRANSFER("계좌로 보내기"),
        /** PG 결과를 아직 모른다. */
        PG_CHECKING("PG 결과 확인 중"),
        /** 소비자가 환불계좌를 아직 등록하지 않았다. */
        ACCOUNT_WAITING("계좌 등록 전");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        /** 운영자가 할 일인가 — 아니면 「기다리는 중」. */
        public boolean isTodo() {
            return this == EXECUTE || this == RETRY || this == TRANSFER;
        }
    }

    /** @param dueAt 환불 기한 — 계좌 등록 전이면 null */
    public record Row(Kind kind, OrderRefundTask task, LocalDateTime dueAt) {
    }

    private final OrderRefundTaskRepository refundTaskRepository;
    private final AdminRefundDue refundDue;

    /** 할 일 + 기다리는 중 — 기한이 가까운 순, 기한이 없는 것은 맨 아래. */
    public List<Row> read() {
        List<Row> rows = new ArrayList<>();
        for (OrderRefundTask task : refundTaskRepository.findUnfinishedForAdmin()) {
            LocalDateTime dueAt = refundDue.dueAt(task);
            rows.add(new Row(kindOf(task, dueAt), task, dueAt));
        }
        rows.sort(Comparator.comparing(Row::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(row -> row.task().getId()));
        return rows;
    }

    public List<Row> todos() {
        return read().stream().filter(row -> row.kind().isTodo()).toList();
    }

    /** 끝난 환불(완료 · 거절)과 곧 자동으로 나갈 환불은 null. */
    static Kind kindOf(OrderRefundTask task, LocalDateTime dueAt) {
        RefundTaskStatus status = task.getStatus();
        if (status == RefundTaskStatus.FAILED) {
            return Kind.RETRY;
        }
        if (status == RefundTaskStatus.EXECUTING) {
            return Kind.PG_CHECKING;
        }
        if (status != RefundTaskStatus.PENDING || task.getOrigin() != RefundTaskOrigin.OPERATOR) {
            return null;
        }
        return !task.isBankTransfer() ? Kind.EXECUTE : dueAt == null ? Kind.ACCOUNT_WAITING : Kind.TRANSFER;
    }
}
