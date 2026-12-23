package showroomz.global.error.exception;

import lombok.Getter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 코드 · 문장에 더해 화면이 바로 쓸 값(칸별 오류 목록 · 판정 결과)을 함께 내리는 오류(61 설계서 3-2 · 3-4). 응답은
 * {@code { code, message, ...details }} — 일반 {@link BusinessException} 응답에 키만 더한 모양이다.
 */
@Getter
public class DetailedBusinessException extends BusinessException {

    private final Map<String, Object> details;

    public DetailedBusinessException(ErrorCode errorCode, String message, Map<String, Object> details) {
        super(errorCode, message);
        this.details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public DetailedBusinessException(ErrorCode errorCode, Map<String, Object> details) {
        this(errorCode, errorCode.getMessage(), details);
    }
}
