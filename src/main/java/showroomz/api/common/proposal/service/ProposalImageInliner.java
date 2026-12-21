package showroomz.api.common.proposal.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import showroomz.global.config.properties.S3Properties;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 로고 · 상품 썸네일을 data URI 로(61 설계서 8-2) — 렌더러는 외부 요청을 모두 막는다. 우리 S3 · CDN 주소만 받고, 2MB 를 넘거나 실패하면
 * null(문서는 「상품 이미지」 자리표시). 서버가 임의 주소로 요청을 보내지 않게(SSRF) 호스트를 고정 목록으로 거른다.
 */
@Slf4j
@Component
public class ProposalImageInliner {

    static final int MAX_BYTES = 2 * 1024 * 1024;

    private final Set<String> allowedHosts = new HashSet<>();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public ProposalImageInliner(S3Properties s3, @Value("${proposal.pdf.extra-image-hosts:}") String extraHosts) {
        if (s3.getBucket() != null && !s3.getBucket().isBlank()) {
            allowedHosts.add((s3.getBucket() + ".s3." + s3.getRegion() + ".amazonaws.com").toLowerCase(Locale.ROOT));
            allowedHosts.add((s3.getBucket() + ".s3.amazonaws.com").toLowerCase(Locale.ROOT));
        }
        if (s3.getCloudFrontDomain() != null && !s3.getCloudFrontDomain().isBlank()) {
            allowedHosts.add(s3.getCloudFrontDomain().toLowerCase(Locale.ROOT));
        }
        for (String h : extraHosts.split(",")) {
            if (!h.isBlank()) {
                allowedHosts.add(h.strip().toLowerCase(Locale.ROOT));
            }
        }
    }

    public String toDataUri(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(url.strip());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || !allowedHosts.contains(uri.getHost().toLowerCase(Locale.ROOT))) {
                return null;
            }
            HttpResponse<InputStream> res = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            String type = res.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
            try (InputStream in = res.body()) {
                if (res.statusCode() != 200 || !type.startsWith("image/")) {
                    return null;
                }
                byte[] bytes = in.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) {
                    return null;
                }
                return "data:" + type.split(";")[0].strip() + ";base64," + Base64.getEncoder().encodeToString(bytes);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("제안서 PDF 이미지 받기 실패 - url: {}", url, e);
            return null;
        }
    }
}
