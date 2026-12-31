package showroomz.global.privacy;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** 목록 응답에 나온 회원 id 와 파일 응답 여부를 요청에 적어 둔다 — 기록은 {@link PrivacyAccessInterceptor} 가 한다. 응답은 바꾸지 않는다. */
@RestControllerAdvice
public class PrivacyAccessTargets implements ResponseBodyAdvice<Object> {

    static final String LIST_IDS = PrivacyAccessTargets.class.getName() + ".ids";
    static final String FILE = PrivacyAccessTargets.class.getName() + ".file";

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return find(returnType) != null;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType contentType,
                                  Class<? extends HttpMessageConverter<?>> converterType, ServerHttpRequest request,
                                  ServerHttpResponse response) {
        if (request instanceof ServletServerHttpRequest servlet) {
            if (body instanceof byte[]) {
                servlet.getServletRequest().setAttribute(FILE, Boolean.TRUE);
            } else {
                servlet.getServletRequest().setAttribute(LIST_IDS, idsOf(body, find(returnType).id()));
            }
        }
        return body;
    }

    static PrivacyAccess find(MethodParameter handler) {
        PrivacyAccess onMethod = handler.getMethodAnnotation(PrivacyAccess.class);
        return onMethod != null ? onMethod : handler.getContainingClass().getAnnotation(PrivacyAccess.class);
    }

    /** 목록 줄의 id — 필드 이름이 다르면 {@code id} 를 본다. 목록이 아니면 빈 문자열. */
    static String idsOf(Object body, String idName) {
        if (body == null || !(read(body, "content") instanceof Collection<?> rows)) {
            return "";
        }
        return rows.stream().filter(Objects::nonNull)
                .map(row -> {
                    Object id = read(row, idName);
                    return id != null ? id : read(row, "id");
                })
                .filter(Objects::nonNull).map(String::valueOf).distinct().collect(Collectors.joining(","));
    }

    private static Object read(Object target, String name) {
        for (String accessor : List.of(name, "get" + Character.toUpperCase(name.charAt(0)) + name.substring(1))) {
            try {
                Method method = target.getClass().getMethod(accessor);
                method.setAccessible(true);
                return method.invoke(target);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 다음 이름으로
            }
        }
        return null;
    }
}
