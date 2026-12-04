package showroomz.domain.terms.type;

/**
 * 약관 본문 형식(12-03 수정요청 D-2). 화면은 이 값으로 그리는 방법을 고른다.
 *
 * <ul>
 *   <li>{@link #TEXT} — 일반 텍스트. HTML 저장 이전에 등록된 버전이다(본문은 수정할 수 없어 옮기지 않았다). 줄바꿈을 살려 글자 그대로 보인다.</li>
 *   <li>{@link #HTML} — 허용 태그만 남긴 HTML({@code TermsContentSanitizer}). 이후 등록되는 버전은 전부 이 형식이다.</li>
 * </ul>
 */
public enum TermsContentFormat {
    TEXT,
    HTML
}
