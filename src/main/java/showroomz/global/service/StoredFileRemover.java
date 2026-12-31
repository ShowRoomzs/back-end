package showroomz.global.service;

import java.util.Collection;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import showroomz.global.config.properties.S3Properties;
import showroomz.global.utils.S3ObjectKeys;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

/**
 * 개인정보 파기 — 올린 파일의 원본(S3)을 지운다(AF-1). 하나가 실패해도 멈추지 않고 로그로 남긴다: DB 의 값은 이미 지웠고, 파일 하나 때문에
 * 파기 전체를 되돌리면 보관 기간이 지난 정보가 더 남는다. 되돌릴 수 없으므로 DB 커밋 뒤에 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StoredFileRemover {

    private final S3Client s3Client;
    private final S3Properties s3Properties;

    public void removeAll(Collection<String> urls) {
        urls.stream().filter(Objects::nonNull).filter(url -> !url.isBlank()).distinct().forEach(this::remove);
    }

    private void remove(String url) {
        String key = S3ObjectKeys.fromUrl(url);
        if (key == null) {
            log.warn("파기 대상 파일의 S3 키를 알 수 없어 건너뛴다");
            return;
        }
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(s3Properties.getBucket()).key(key).build());
        } catch (Exception e) {
            log.error("파기 대상 파일 삭제 실패 - key={}", key, e);
        }
    }
}
