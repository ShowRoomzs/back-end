package showroomz.domain.post.type;

/** 처리한 게시물의 마지막 처리(68 계획 · AJ-39). 같은 시각이면 앞에 적은 것이 이긴다. */
public enum PostHandledResult {
    DELETED("삭제됨"),
    RESTORED("다시 노출"),
    SUSPENDED("노출 중지"),
    REPORTS_CLOSED("신고 종료");

    private final String label;

    PostHandledResult(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
