package showroomz.domain.member.creator.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import showroomz.domain.member.creator.type.ResidentRegistrationNumber;
import showroomz.global.utils.PersonalDataCipher;

/**
 * 주민등록번호의 암호를 푸는 <b>유일한</b> 곳(68 계획 3-3 · 요청서 AI-34 ② · 결정 7-41). 운영자는 최고관리자도 주민등록번호를 볼 수 없다.
 *
 * <p>푸는 쓰임은 셋뿐이다 — ① 브랜드의 원천세 신고 자료 엑셀(AI-32) ② 원천징수영수증 만들기({@code WithholdingReceiptGenerator})
 * ③ 본인인증 생년월일과 비교(AK-42 · AF-60 — 결과만 내리고 번호는 내리지 않는다). 다른 곳에서 {@link PersonalDataCipher#decrypt} 로
 * 주민등록번호를 풀면 {@code ResidentNumberDecryptionScopeTest} 가 실패한다. 푼 값은 화면 응답 · 로그 · 오류 메시지에 넣지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResidentNumberDecryptor {

    private final PersonalDataCipher cipher;

    /** ① 원천세 신고 자료 엑셀 — 비밀번호를 다시 확인한 브랜드만(AI-32). */
    public String forWithholdingReport(String residentNumberEnc) {
        return decrypt(residentNumberEnc);
    }

    /** ② 원천징수영수증 PDF. */
    public String forWithholdingReceipt(String residentNumberEnc) {
        return decrypt(residentNumberEnc);
    }

    /**
     * ③ 생년월일 비교 — 「MATCH」 · 「MISMATCH」, 비교할 수 없으면 null. 번호는 밖으로 내보내지 않는다.
     */
    public String birthdayCheck(String residentNumberEnc, String birthday) {
        if (residentNumberEnc == null) {
            return null;
        }
        try {
            Boolean match = ResidentRegistrationNumber.birthdayMatches(decrypt(residentNumberEnc), birthday);
            return match == null ? null : match ? "MATCH" : "MISMATCH";
        } catch (RuntimeException e) {
            log.warn("주민등록번호 생년월일 대조 실패 — 대조 없이 내린다 ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    private String decrypt(String residentNumberEnc) {
        return residentNumberEnc == null ? null : cipher.decrypt(residentNumberEnc);
    }
}
