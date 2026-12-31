package showroomz.api.admin.metrics.type;

import lombok.Getter;
import showroomz.domain.metrics.repository.MetricsQueryRepository.TaskSource;

import java.util.List;

/** 「기한 안에 처리」가 재는 할 일 11가지(AI-40 ④ · 어드민 21 「할 일별」 순서) — 기한은 {@code AdminDuePolicy} 가 정한다. */
@Getter
public enum MetricsTaskKind {
    INQUIRY("1:1 문의 답변", TaskSource.INQUIRY),
    POST_REPORT("신고 게시물 검토", TaskSource.POST_REPORT),
    APPLICATION("입점 심사", TaskSource.SELLER_APPLICATION, TaskSource.CREATOR_APPLICATION),
    OPEN_REVIEW("오픈 승인", TaskSource.OPEN_REVIEW),
    CHANGE_REQUEST("변경 요청", TaskSource.CHANGE_REQUEST),
    CONTRACT_REVIEW("계약 검토", TaskSource.CONTRACT_REVIEW),
    PRODUCT_INQUIRY_DELETE("상품 문의 삭제 요청", TaskSource.PRODUCT_INQUIRY_DELETE),
    STOP_REQUEST("중단 · 조기 마감 · 해지 요청", TaskSource.GROUP_BUY_STOP, TaskSource.CONTRACT_TERMINATION),
    CLAIM_DISPUTE("반품 이의 판정", TaskSource.CLAIM_DISPUTE),
    POST_APPEAL("게시물 이의 신청", TaskSource.POST_APPEAL),
    WITHDRAWAL("탈퇴 승인", TaskSource.BRAND_WITHDRAWAL, TaskSource.CREATOR_WITHDRAWAL);

    private final String label;
    private final List<TaskSource> sources;

    MetricsTaskKind(String label, TaskSource... sources) {
        this.label = label;
        this.sources = List.of(sources);
    }

    /** 평균 걸린 시간을 「시간」으로 적는가 — 1:1 문의만. 나머지는 영업일이다. */
    public boolean inHours() {
        return this == INQUIRY;
    }
}
