package showroomz.domain.member.creator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.member.creator.type.ResidentRegistrationNumber;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 주민등록번호의 암호를 푸는 곳은 {@code ResidentNumberDecryptor} 한 곳뿐(68 계획 3-3 · AI-34 ②) — 다른 소스가 주민등록번호 암호문을
 * {@code decrypt} 로 풀면 실패한다. 생년월일 비교 규칙(AK-42)도 함께 본다.
 */
@DisplayName("AI-34 ② · AK-42 — 주민등록번호 복호화 지점 · 생년월일 비교")
class ResidentNumberDecryptionScopeTest {

    private static final Pattern DECRYPT_RRN = Pattern.compile(
            "decrypt(OrNull)?\\(\\s*[^)]*(ResidentRegistrationNumberEnc|ResidentNumberEnc|residentNumberEnc)");

    @Test
    @DisplayName("주민등록번호 암호문을 푸는 소스는 ResidentNumberDecryptor 하나")
    void onlyDecryptorDecrypts() throws IOException {
        Path root = Path.of("src/main/java");
        List<String> offenders;
        try (Stream<Path> files = Files.walk(root)) {
            offenders = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.getFileName().toString().equals("ResidentNumberDecryptor.java"))
                    .filter(p -> {
                        try {
                            return DECRYPT_RRN.matcher(Files.readString(p, StandardCharsets.UTF_8)).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .map(Path::toString).toList();
        }
        assertThat(offenders).isEmpty();
    }

    @Test
    @DisplayName("AK-42 — 7번째 숫자로 세기를 정해 본인인증 생년월일과 비교 · 비교할 수 없으면 null")
    void birthdayMatches() {
        assertThat(ResidentRegistrationNumber.birthdayMatches("9001011234567", "19900101")).isTrue();
        assertThat(ResidentRegistrationNumber.birthdayMatches("0501013234567", "2005-01-01")).isTrue();
        assertThat(ResidentRegistrationNumber.birthdayMatches("9001015234567", "19900101")).isTrue();
        assertThat(ResidentRegistrationNumber.birthdayMatches("9001011234567", "19900102")).isFalse();
        assertThat(ResidentRegistrationNumber.birthdayMatches("9001013234567", "19900101")).isFalse();
        assertThat(ResidentRegistrationNumber.birthdayMatches("9001011234567", null)).isNull();
        assertThat(ResidentRegistrationNumber.birthdayMatches(null, "19900101")).isNull();
    }
}
