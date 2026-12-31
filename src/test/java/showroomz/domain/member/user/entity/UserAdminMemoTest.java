package showroomz.domain.member.user.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 소비자 관리자 메모(§25-6) — 저장하면 아무도 고치거나 지울 수 없다(68 계획 AF-59). 「내가 쓴 메모」 판정만 남는다. 옛 단일 메모 이관 행
 * (작성자 없음)은 누구의 메모도 아니다(V204).
 */
class UserAdminMemoTest {

    private static final long AUTHOR = 7L;
    private static final long OTHER = 8L;
    private static final LocalDateTime WRITTEN = LocalDateTime.of(2026, 10, 10, 9, 0);

    @Test
    @DisplayName("작성자 본인만 「내가 쓴 메모」다")
    void authorIsMine() {
        UserAdminMemo memo = UserAdminMemo.write(1L, AUTHOR, "김운영", "반품 사유 반복", WRITTEN);

        assertThat(memo.isAuthor(AUTHOR)).isTrue();
        assertThat(memo.isAuthor(OTHER)).isFalse();
    }

    @Test
    @DisplayName("이관 메모(작성자 없음)는 누구의 메모도 아니다")
    void migratedMemoHasNoAuthor() {
        UserAdminMemo memo = UserAdminMemo.write(1L, null, "이전 단일 메모(작성자 미기록)", "블랙리스트 의심", WRITTEN);

        assertThat(memo.isAuthor(AUTHOR)).isFalse();
        assertThat(memo.isAuthor(null)).isFalse();
    }
}
