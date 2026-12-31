package showroomz.global.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import showroomz.global.config.properties.S3Properties;
import showroomz.global.utils.S3ObjectKeys;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;

import java.util.Optional;

/** 올린 파일(S3)의 정보를 읽는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class StoredFileReader {

    private final S3Client s3Client;
    private final S3Properties s3Properties;

    /** 파일 크기(바이트) — 우리가 올린 파일이 아니거나 읽지 못하면 비어 있다. */
    public Optional<Long> sizeOf(String url) {
        String key = S3ObjectKeys.fromUrl(url);
        if (key == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(s3Properties.getBucket()).key(key).build()).contentLength());
        } catch (Exception e) {
            log.warn("파일 크기를 읽지 못했다 - key={}", key, e);
            return Optional.empty();
        }
    }
}
