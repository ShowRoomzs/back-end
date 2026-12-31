package showroomz.global.privacy;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 개인정보가 나오는 어드민 컨트롤러 표시(AF-42 · 안전성 확보조치 기준 제8조) — 붙이면 {@link PrivacyAccessInterceptor} 가 성공한 요청마다
 * {@code admin_privacy_access_log} 에 한 줄을 남긴다. GET 은 조회, 파일 응답은 내려받기, 나머지는 수정이다.
 *
 * <p>대상 id 는 경로 변수에서, 없으면 응답 목록의 각 줄에서 읽는다. 둘 다 없는 요청(선택지 · 건수 요약)은 누구의 정보도 아니라 남기지 않는다.
 * 개인정보가 나오는 화면을 새로 만들면 이 표시를 붙인다.
 */
@Documented
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface PrivacyAccess {

    PrivacyTarget value();

    /** 대상 id 의 이름 — 경로 변수와 목록 줄의 필드가 같은 이름이다. */
    String id();

    /** 대상 id 를 특정할 수 없어도 남긴다 — 여러 사람의 값이 든 파일(원천세 자료). */
    boolean always() default false;
}
