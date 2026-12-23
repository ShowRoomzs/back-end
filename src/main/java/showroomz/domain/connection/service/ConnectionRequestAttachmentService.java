package showroomz.domain.connection.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.repository.ConnectionRequestAttachmentRepository;
import showroomz.domain.connection.type.ConnectionRequestAttachmentStatus;
import showroomz.global.config.properties.S3Properties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 연결 요청 첨부(61 설계서 2-6 · B3) — presign 때 PENDING 행 → 브라우저가 S3 로 직접 PUT → complete 에서 HeadObject 로 실제 크기 · 타입을
 * 다시 본다 → UPLOADED 만 요청에 붙는다. 메시지 첨부(500MB · 20개)와 규칙이 달라 따로 둔다: <b>PDF · JPG · PNG · 1개 20MB · 요청당 3개</b>.
 *
 * <p>받는 사람을 고르기 전에도 올릴 수 있어(03a 보내기 창) 처음에는 요청이 없다. 24시간 안에 요청에 붙지 않으면 정리 배치가 지운다.
 * 처리함의 요청(취소 · 거절 · 기한 지남)에 붙은 첨부는 지우지 않는다(Y-6).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConnectionRequestAttachmentService {

    public static final int MAX_COUNT = 3;
    public static final long MAX_SIZE_BYTES = 20L * 1024 * 1024;
    public static final Duration PRESIGN_EXPIRY = Duration.ofMinutes(15);
    public static final Duration DOWNLOAD_EXPIRY = Duration.ofMinutes(5);

    /** 타입 → 키 확장자. 파일 이름의 확장자도 이 중 하나여야 한다(jpeg 는 jpg 로 본다). */
    static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
            "application/pdf", "pdf",
            "image/jpeg", "jpg",
            "image/png", "png");

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private final ConnectionRequestAttachmentRepository attachmentRepository;
    private final S3Presigner s3Presigner;
    private final S3Client s3Client;
    private final S3Properties s3Properties;

    public record PresignResult(Long attachmentId, String uploadUrl, String requiredContentType, long expiresInSeconds) {
    }

    public record DownloadResult(Long attachmentId, String downloadUrl, String originalName, Long sizeBytes,
                                 long expiresInSeconds) {
    }

    @Transactional
    public PresignResult presign(Long marketId, String fileName, String contentType, Long sizeBytes, LocalDateTime now) {
        String extension = validate(fileName, contentType, sizeBytes);
        String key = "connection-requests/" + marketId + "/" + KstDates.toKstDate(now).format(MONTH) + "/"
                + UUID.randomUUID() + "." + extension;
        ConnectionRequestAttachment saved = attachmentRepository.save(ConnectionRequestAttachment.pending(
                marketId, key, fileName.strip(), extension, contentType, sizeBytes));
        PutObjectRequest put = PutObjectRequest.builder()
                .bucket(s3Properties.getBucket()).key(key).contentType(contentType).build();
        String url = s3Presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(PRESIGN_EXPIRY).putObjectRequest(put).build()).url().toString();
        return new PresignResult(saved.getId(), url, contentType, PRESIGN_EXPIRY.toSeconds());
    }

    /**
     * 업로드 확인 — 규칙 밖이면 예외 없이 REJECTED 로 남긴다(예외로 롤백하면 버릴 PENDING 행이 그대로 남는다 · 메시지 첨부와 같은 이유).
     * 객체가 아직 없으면 400 {@code ATTACHMENT_NOT_UPLOADED}.
     */
    @Transactional
    public ConnectionRequestAttachment complete(Long marketId, Long attachmentId, LocalDateTime now) {
        ConnectionRequestAttachment attachment = getOwned(marketId, attachmentId);
        if (!attachment.isPending()) {
            return attachment;
        }
        HeadObjectResponse head;
        try {
            head = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(s3Properties.getBucket()).key(attachment.getS3Key()).build());
        } catch (NoSuchKeyException e) {
            throw new BusinessException(ErrorCode.ATTACHMENT_NOT_UPLOADED);
        }
        boolean sizeOk = head.contentLength() != null && head.contentLength() > 0 && head.contentLength() <= MAX_SIZE_BYTES;
        boolean typeOk = head.contentType() != null
                && ALLOWED_CONTENT_TYPES.getOrDefault(head.contentType().toLowerCase(Locale.ROOT), "").equals(attachment.getExtension());
        if (!sizeOk || !typeOk) {
            deleteObject(attachment.getS3Key());
            attachment.markRejected();
            return attachment;
        }
        attachment.markUploaded(head.contentLength(), head.contentType(), now);
        return attachment;
    }

    /**
     * 요청에 붙인다 — 내가 올린 · 확인된(UPLOADED) · 아직 어디에도 안 붙은 첨부만, 3개까지, 보낸 순서대로. 호출하는 쪽 트랜잭션 안에서 돈다.
     */
    @Transactional
    public List<ConnectionRequestAttachment> attach(ConnectionRequest request, Long marketId, List<Long> attachmentIds) {
        List<ConnectionRequestAttachment> loaded = loadAttachable(marketId, attachmentIds);
        for (int i = 0; i < loaded.size(); i++) {
            loaded.get(i).attachTo(request, i);
        }
        return loaded;
    }

    /** 붙이기 전 검사만 — 잠금을 잡기 전에 잘못된 입력을 먼저 돌려보낸다. */
    public List<ConnectionRequestAttachment> loadAttachable(Long marketId, List<Long> attachmentIds) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return List.of();
        }
        if (attachmentIds.size() > MAX_COUNT || new HashSet<>(attachmentIds).size() != attachmentIds.size()) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID, "첨부는 3개까지 올릴 수 있어요.");
        }
        List<ConnectionRequestAttachment> result = new ArrayList<>();
        for (Long id : attachmentIds) {
            ConnectionRequestAttachment a = getOwned(marketId, id);
            if (!a.isUploaded()) {
                throw new BusinessException(ErrorCode.ATTACHMENT_NOT_UPLOADED);
            }
            if (a.isAttached()) {
                throw new BusinessException(ErrorCode.ATTACHMENT_ALREADY_ATTACHED);
            }
            result.add(a);
        }
        return result;
    }

    public List<ConnectionRequestAttachment> findByRequest(Long requestId) {
        return attachmentRepository.findByRequest_IdOrderBySortOrderAsc(requestId);
    }

    public List<ConnectionRequestAttachment> findByRequests(Collection<Long> requestIds) {
        return requestIds.isEmpty() ? List.of() : attachmentRepository.findByRequest_IdInOrderBySortOrderAsc(requestIds);
    }

    public ConnectionRequestAttachment get(Long attachmentId) {
        return attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED));
    }

    /** 원래 이름으로 내려받게 서명한다(메시지 첨부와 같은 방식). 권한 판정은 호출하는 쪽이 한다. */
    public DownloadResult download(ConnectionRequestAttachment attachment) {
        GetObjectRequest get = GetObjectRequest.builder()
                .bucket(s3Properties.getBucket()).key(attachment.getS3Key())
                .responseContentDisposition(ContentDisposition.attachment()
                        .filename(attachment.getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .build();
        String url = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(DOWNLOAD_EXPIRY).getObjectRequest(get).build()).url().toString();
        return new DownloadResult(attachment.getId(), url, attachment.getOriginalName(), attachment.getSizeBytes(),
                DOWNLOAD_EXPIRY.toSeconds());
    }

    public record PurgeChunk(int scanned, int deleted, Long lastId) {
    }

    /** 정리 배치 한 덩어리 — S3 삭제가 실패한 행은 남겨 다음 회차가 다시 본다. */
    @Transactional
    public PurgeChunk purgeOrphanChunk(LocalDateTime threshold, Long afterId, int chunkSize) {
        List<ConnectionRequestAttachment> candidates = attachmentRepository.findOrphanCandidates(
                List.of(ConnectionRequestAttachmentStatus.PENDING, ConnectionRequestAttachmentStatus.UPLOADED,
                        ConnectionRequestAttachmentStatus.REJECTED),
                threshold, afterId, Pageable.ofSize(chunkSize));
        if (candidates.isEmpty()) {
            return new PurgeChunk(0, 0, afterId);
        }
        int deleted = 0;
        for (ConnectionRequestAttachment a : candidates) {
            if (!deleteObject(a.getS3Key())) {
                continue;
            }
            attachmentRepository.delete(a);
            deleted++;
        }
        return new PurgeChunk(candidates.size(), deleted, candidates.get(candidates.size() - 1).getId());
    }

    static String validate(String fileName, String contentType, Long sizeBytes) {
        if (fileName == null || fileName.isBlank() || contentType == null || sizeBytes == null) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID);
        }
        String extension = ALLOWED_CONTENT_TYPES.get(contentType.toLowerCase(Locale.ROOT));
        String nameExt = extensionOf(fileName);
        if ("jpeg".equals(nameExt)) {
            nameExt = "jpg";
        }
        if (extension == null || !extension.equals(nameExt)) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID, "PDF · JPG · PNG 파일만 올릴 수 있어요.");
        }
        if (sizeBytes <= 0 || sizeBytes > MAX_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID, "파일 하나는 20MB까지 올릴 수 있어요.");
        }
        return extension;
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).strip().toLowerCase(Locale.ROOT);
    }

    private ConnectionRequestAttachment getOwned(Long marketId, Long attachmentId) {
        ConnectionRequestAttachment a = get(attachmentId);
        if (!a.getMarketId().equals(marketId)) {
            throw new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED);
        }
        return a;
    }

    private boolean deleteObject(String key) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(s3Properties.getBucket()).key(key).build());
            return true;
        } catch (Exception e) {
            log.warn("연결 요청 첨부 객체 삭제 실패 - key: {}", key, e);
            return false;
        }
    }
}
