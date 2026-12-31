package showroomz.global.utils;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/** 업로드가 URL 만 저장하기 때문에 S3 키를 역산한다 — 업로드 쪽이 키를 URL 인코딩해 붙였으므로 여기서 되돌린다. */
public final class S3ObjectKeys {

    private S3ObjectKeys() {
    }

    /** CloudFront 를 쓰든 S3 기본 도메인을 쓰든 경로 부분은 같다. 알 수 없으면 null. */
    public static String fromUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            String path = URI.create(url).getPath();
            if (path == null || path.isBlank()) {
                return null;
            }
            String key = URLDecoder.decode(path.startsWith("/") ? path.substring(1) : path, StandardCharsets.UTF_8);
            return key.isBlank() ? null : key;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
