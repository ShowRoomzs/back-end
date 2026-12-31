package showroomz.api.admin.common;

import com.querydsl.core.types.dsl.StringPath;
import com.querydsl.core.types.dsl.StringExpression;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.core.types.dsl.BooleanExpression;
import showroomz.domain.member.common.type.MemberType;

/**
 * 회원 목록 검색어 축 — 회원번호 접두사(BRD- · INF-)로 시작하면 회원번호 정확 일치(접두사 뒤가 숫자가 아니면 0건 — 오타 하나에 전체 목록이
 * 돌아오면 안 된다), 그 밖은 목록마다 정한 축(이름 · 담당자 · 연락처 등)을 한꺼번에 찾는다. 탈퇴한 회원은 이름과 번호로만 찾는다.
 *
 * @param memberId 회원번호 검색이면 id
 * @param text     텍스트 검색이면 다듬은 검색어
 * @param noMatch  결과가 반드시 0건(회원번호 형식 오류)
 */
public record AdminMemberListKeyword(Long memberId, String text, boolean noMatch) {

    /** 검색어에서 공백을 뺀 값 — 이름은 띄어쓰기를 무시하고 비교한다(1226 AF-32). */
    public String compact() {
        return text.replaceAll("\\s+", "");
    }

    /** 숫자 · 하이픈 · 공백뿐인 검색어의 숫자 — 연락처와 사업자등록번호 부분 일치. 그 밖의 검색어면 null. */
    public String digits() {
        return text.matches("[0-9\\-\\s]*[0-9][0-9\\-\\s]*") ? text.replaceAll("[^0-9]", "") : null;
    }

    /** 공백을 뺀 열이 검색어를 담는가 — 대소문자 무시. */
    public BooleanExpression matchesName(StringPath path) {
        return without(path, " ").containsIgnoreCase(compact());
    }

    /** 하이픈을 뺀 열이 검색어의 숫자를 담는가 — 숫자 검색이 아니면 null(조건 없음). */
    public BooleanExpression matchesDigits(StringPath path) {
        return digits() == null ? null : without(path, "-").contains(digits());
    }

    private static StringExpression without(StringPath path, String removed) {
        return Expressions.stringTemplate("replace({0}, {1}, '')", path, Expressions.constant(removed));
    }

    public static AdminMemberListKeyword of(MemberType type, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return new AdminMemberListKeyword(null, null, false);
        }
        if (MemberNumber.looksLike(type, keyword)) {
            Long id = MemberNumber.parseOrNull(type, keyword);
            return new AdminMemberListKeyword(id, null, id == null);
        }
        return new AdminMemberListKeyword(null, keyword.trim(), false);
    }
}
