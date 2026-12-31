package showroomz.api.admin.groupbuy.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.entity.GroupBuyPost;
import showroomz.domain.groupbuy.type.GroupBuyPostReviewStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;

/** 시작 전 공구에 남은 일(68 계획 · AG-27 ③ · 시안 A2) — 무엇이 남아서 못 여는지 하나만 적는다. */
@Getter
@RequiredArgsConstructor
public enum BeforeOpenStep {
    TERMINATION_REVIEW("해지 요청 검토 중"),
    POST_SUBMIT("게시물 등록 대기"),
    OPEN_APPROVAL("오픈 승인 대기"),
    POST_RESUBMIT("게시물 다시 등록 대기"),
    STOCK_CONFIRM("준비 물량 확인 대기"),
    READY("준비 완료");

    private final String label;

    /** @return 준비 중 · 준비 완료가 아니면 null */
    public static BeforeOpenStep of(GroupBuy groupBuy, GroupBuyPost post, boolean terminationRequested) {
        if (groupBuy.getStatus() != GroupBuyStatus.PREPARING && groupBuy.getStatus() != GroupBuyStatus.READY) {
            return null;
        }
        if (terminationRequested) {
            return TERMINATION_REVIEW;
        }
        if (groupBuy.getStatus() == GroupBuyStatus.READY) {
            return READY;
        }
        GroupBuyPostReviewStatus review = post == null ? GroupBuyPostReviewStatus.DRAFT : post.getReviewStatus();
        return switch (review) {
            case DRAFT -> POST_SUBMIT;
            case PENDING -> OPEN_APPROVAL;
            case REJECTED -> POST_RESUBMIT;
            case APPROVED -> groupBuy.isStockConfirmed() ? READY : STOCK_CONFIRM;
        };
    }
}
