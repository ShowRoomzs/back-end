package showroomz.api.common.attachment.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.AttachmentSummary;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.domain.message.entity.MessageAttachment;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageAttachmentRepository;
import showroomz.domain.message.type.AttachmentStatus;
import showroomz.domain.message.type.AttachmentType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.global.config.properties.S3Properties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.AllowedAttachmentExtensions;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * §4 — S3 Presigned URL 직접 업로드. 파트너센터·쇼룸 스튜디오 양쪽이 공유한다(스레드 종류와 무관하게
 * 첨부 로직은 동일, §14-5). 각 role의 Thread 서비스가 "이 스레드가 내 것인지"를 먼저 검증한 뒤
 * 이 서비스에 위임한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MessageAttachmentService {

    private static final Duration PRESIGN_EXPIRY = Duration.ofMinutes(15);
    /** 다운로드는 발급 즉시 브라우저가 소비하므로 업로드보다 짧게 잡는다 — URL이 유출돼도 노출 창이 좁다. */
    private static final Duration DOWNLOAD_EXPIRY = Duration.ofMinutes(5);

    private final MessageAttachmentRepository attachmentRepository;
    private final S3Presigner s3Presigner;
    private final S3Client s3Client;
    private final S3Properties s3Properties;

    /** §4-1 ① — 확장자·개별 파일 크기를 먼저 검증하고 PENDING 행을 선(先)생성한다. */
    @Transactional
    public PresignResponse createPresignedUpload(MessageThread thread, ParticipantType uploaderType,
                                                  Long uploaderId, PresignRequest request) {
        AttachmentType type = AllowedAttachmentExtensions.resolve(request.getFileName());
        if (type == null) {
            throw new BusinessException(ErrorCode.ATTACHMENT_EXTENSION_NOT_ALLOWED);
        }
        // 개별 파일이 이미 500MB를 넘으면 §4-5의 합계 검증을 통과할 수 없으므로 여기서 즉시 거부한다.
        if (request.getSizeBytes() > AllowedAttachmentExtensions.MAX_TOTAL_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.ATTACHMENT_SIZE_EXCEEDED);
        }

        String extension = AllowedAttachmentExtensions.extensionOf(request.getFileName());
        String s3Key = "uploads/message/" + thread.getId() + "/" + UUID.randomUUID() + "." + extension;
        String fileUrl = buildFileUrl(s3Key);

        MessageAttachment attachment = attachmentRepository.save(MessageAttachment.pending(
                thread, uploaderType, uploaderId, type, s3Key, fileUrl,
                request.getFileName(), extension, request.getContentType(), request.getSizeBytes()));

        String uploadUrl = presign(s3Key, request.getContentType());
        return new PresignResponse(attachment.getId(), uploadUrl, request.getContentType(), PRESIGN_EXPIRY.toSeconds());
    }

    /**
     * 이미 올라간 객체를 대화방 첨부로 들인다(61 설계서 2-6 · 4-2) — 03a 보내기 창에서 받는 사람을 고르기 전에 올린 대기 첨부가
     * 이미 연결된 사람에게 가는 경우. 객체는 복사하지 않고 같은 키를 가리킨다(대기 첨부 행은 MOVED 로 바뀌어 정리 배치가 지우지 않는다).
     */
    @Transactional
    public MessageAttachment adoptUploaded(MessageThread thread, ParticipantType uploaderType, Long uploaderId, String s3Key,
                                           String originalName, String extension, String contentType, long sizeBytes) {
        AttachmentType type = AllowedAttachmentExtensions.resolve(originalName);
        MessageAttachment attachment = MessageAttachment.pending(thread, uploaderType, uploaderId,
                type == null ? AttachmentType.DOCUMENT : type, s3Key, buildFileUrl(s3Key), originalName, extension, contentType,
                sizeBytes);
        attachment.markUploaded(sizeBytes, contentType, null);
        return attachmentRepository.save(attachment);
    }

    /**
     * §4-1 ③ — HeadObject로 실제 업로드 크기·Content-Type을 재확인한다. 검증에 실패해도 예외를 던지지
     * 않고 REJECTED 상태로 응답한다 — 여기서 예외를 던지면 같은 트랜잭션의 markRejected()가 롤백돼
     * 버려야 할 PENDING 행이 그대로 남기 때문이다(REJECTED로 남겨야 감사·정리 대상이 된다, §4-6).
     */
    @Transactional
    public AttachmentSummary completeUpload(ParticipantType uploaderType, Long uploaderId,
                                             Long attachmentId, Integer durationSeconds) {
        MessageAttachment attachment = attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED));

        // 업로더 본인 소유인지만 확인하면 충분하다 — 첨부는 애초에 자신이 참가자인 스레드에서만
        // presign 발급이 가능했으므로(createPresignedUpload), 소유자 일치가 곧 스레드 접근 권한이다.
        if (attachment.getUploaderType() != uploaderType || !attachment.getUploaderId().equals(uploaderId)) {
            throw new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED);
        }
        if (!attachment.isPending()) {
            return toSummary(attachment);
        }

        UploadedObject object = verifyUploaded(attachment.getS3Key(), attachment.getAttachmentType());
        if (!object.valid()) {
            attachment.markRejected();
            return toSummary(attachment);
        }

        attachment.markUploaded(object.sizeBytes(), object.contentType(), durationSeconds);
        return toSummary(attachment);
    }

    /** @param valid false 면 크기 · 형식이 어긋나 객체를 이미 지웠다 */
    public record UploadedObject(boolean valid, long sizeBytes, String contentType) {
    }

    /** 실제로 올라온 크기 · 형식을 다시 본다 — 어긋나면 객체를 지우고 {@code valid = false}. */
    public UploadedObject verifyUploaded(String key, AttachmentType type) {
        HeadObjectResponse head;
        try {
            head = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(s3Properties.getBucket())
                    .key(key)
                    .build());
        } catch (NoSuchKeyException e) {
            // 업로드 자체가 안 된 상태 — 아직 아무 것도 확정된 게 없으므로 예외로 롤백해도 무방하다.
            throw new BusinessException(ErrorCode.ATTACHMENT_NOT_UPLOADED);
        }
        boolean sizeOk = head.contentLength() != null && head.contentLength() <= AllowedAttachmentExtensions.MAX_TOTAL_SIZE_BYTES;
        boolean typeOk = AllowedAttachmentExtensions.isContentTypeConsistent(type, head.contentType());
        if (!sizeOk || !typeOk) {
            deleteObjectSafely(key);
            return new UploadedObject(false, 0, head.contentType());
        }
        return new UploadedObject(true, head.contentLength(), head.contentType());
    }

    /**
     * §13-8 — 첨부 다운로드용 presigned GET URL 발급. 호출 전에 각 role의 Thread 서비스가 "이 스레드가
     * 내 것인지"를 검증한다(presign 발급과 동일한 분담) — 여기서는 스레드 참가자라면 상대가 보낸 첨부도
     * 받을 수 있다는 전제 아래, 그 위에 얹히는 첨부 자체의 조건만 본다.
     *
     * <p><b>fileUrl을 그대로 쓰지 않고 매번 새로 서명한다.</b> S3 키는 UUID라 fileUrl로 받으면 파일명이
     * `uuid.mp4`가 되고, 버킷/CloudFront가 비공개면 아예 열리지도 않는다. 서명 시점에
     * Content-Disposition을 심어야 브라우저가 원본 파일명으로 "저장"한다(미리보기가 아니라 다운로드 —
     * §13-8에서 문서는 예외 없이 전부 다운로드).
     */
    public AttachmentDownloadResponse createDownloadUrl(MessageAttachment attachment,
                                                          ParticipantType viewerType, Long viewerId) {
        requireDownloadable(attachment, viewerType, viewerId);
        return sign(attachment);
    }

    /**
     * 다운로드 URL 일괄 발급 — 첨부 하나든 메시지의 「전체 다운로드」든 같은 길이다. FE는 받은 URL마다 숨긴
     * {@code <a download>}를 차례로 눌러 S3에서 바로 받는다(서버 경유 · 서버 압축 없음).
     *
     * <p><b>전부 되거나 전부 안 된다.</b> 서명하기 전에 모두 검증한다 — 일부만 받으면 사용자는 몇 개가 빠졌는지
     * 모른 채 「전체 다운로드」를 끝낸 것으로 안다. 스레드 권한은 호출자(각 서피스의 Thread 서비스)가 먼저 본다.
     *
     * <p>5분 만료는 순차 다운로드에 문제가 되지 않는다 — presigned URL은 요청이 <b>시작되는</b> 시점에만 검증된다.
     */
    public List<AttachmentDownloadResponse> createDownloadUrls(List<MessageAttachment> attachments,
                                                               ParticipantType viewerType, Long viewerId) {
        attachments.forEach(attachment -> requireDownloadable(attachment, viewerType, viewerId));
        return attachments.stream().map(this::sign).toList();
    }

    /**
     * 일괄 다운로드 대상 — 요청 순서대로(중복은 처음 것만) 돌려준다. 하나라도 없으면 전체를 거절한다(403) —
     * 존재 여부를 따로 알려주면 남의 첨부 id를 더듬어 볼 수 있다.
     */
    public List<MessageAttachment> loadForDownload(List<Long> attachmentIds) {
        List<Long> ids = attachmentIds.stream().distinct().toList();
        Map<Long, MessageAttachment> byId = attachmentRepository.findAllByIdIn(ids).stream()
                .collect(Collectors.toMap(MessageAttachment::getId, Function.identity()));
        if (byId.size() != ids.size()) {
            throw new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED);
        }
        return ids.stream().map(byId::get).toList();
    }

    private void requireDownloadable(MessageAttachment attachment, ParticipantType viewerType, Long viewerId) {
        if (!attachment.isUploaded()) {
            throw new BusinessException(ErrorCode.ATTACHMENT_NOT_UPLOADED);
        }
        // 아직 메시지에 연결되지 않은 첨부(§4-5 전)는 올린 본인 외에는 볼 수 없다 — 같은 스레드 참가자라도
        // 상대가 "전송 버튼을 누르기 전"의 파일까지 받아갈 수 있으면 안 된다.
        if (!attachment.isSent() && !attachment.isUploadedBy(viewerType, viewerId)) {
            throw new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED);
        }
    }

    private AttachmentDownloadResponse sign(MessageAttachment attachment) {
        return downloadUrl(attachment.getId(), attachment.getS3Key(), attachment.getOriginalName(), attachment.getSizeBytes());
    }

    public AttachmentSummary toSummary(MessageAttachment attachment) {
        return new AttachmentSummary(
                attachment.getId(), attachment.getStatus(), attachment.getAttachmentType(),
                attachment.getFileUrl(), attachment.getOriginalName(), attachment.getExtension(),
                attachment.getSizeBytes(), attachment.getDurationSeconds(), attachment.getSortOrder());
    }

    /** 이 키로 올릴 URL — 전체 메시지처럼 첨부 행을 따로 두는 쪽도 쓴다. */
    public PresignResponse presignUpload(Long attachmentId, String key, String contentType) {
        return new PresignResponse(attachmentId, presign(key, contentType), contentType, PRESIGN_EXPIRY.toSeconds());
    }

    /** 원래 이름으로 내려받는 URL — 권한은 호출자가 본다. */
    public AttachmentDownloadResponse downloadUrl(Long attachmentId, String key, String originalName, Long sizeBytes) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(s3Properties.getBucket())
                .key(key)
                .responseContentDisposition(ContentDisposition.attachment()
                        .filename(originalName, StandardCharsets.UTF_8)
                        .build().toString())
                .build();
        PresignedGetObjectRequest presigned = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(DOWNLOAD_EXPIRY)
                .getObjectRequest(getObjectRequest)
                .build());
        return new AttachmentDownloadResponse(attachmentId, presigned.url().toString(), originalName, sizeBytes,
                DOWNLOAD_EXPIRY.toSeconds());
    }

    private String presign(String key, String contentType) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(s3Properties.getBucket())
                .key(key)
                .contentType(contentType)
                .build();
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(PRESIGN_EXPIRY)
                .putObjectRequest(putObjectRequest)
                .build();
        PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(presignRequest);
        return presigned.url().toString();
    }

    /**
     * §4-6 고아 정리 — 한 청크를 처리하고 다음 커서를 돌려준다. 스케줄러가 이 메서드를 반복 호출한다.
     *
     * <p><b>S3 객체를 먼저 지우고 성공했을 때만 행을 지운다.</b> 순서를 뒤집거나 실패해도 행을 지우면
     * S3 고아가 영구히 남아, 정확히 이 스케줄러가 존재하는 이유가 사라진다. 실패한 행은 그대로 두고
     * 다음 회차에 다시 시도한다.
     *
     * <p>청크마다 트랜잭션을 끊기 위해 스케줄러가 아니라 이 빈에 둔다 — 스케줄러 안에서 자기 자신을
     * 호출하면 프록시를 타지 않아 @Transactional이 걸리지 않는다.
     */
    @Transactional
    public PurgeChunk purgeOrphanChunk(AttachmentStatus status, LocalDateTime threshold,
                                        Long afterId, int chunkSize) {
        List<MessageAttachment> candidates = attachmentRepository.findOrphanCandidates(
                status, threshold, afterId, Pageable.ofSize(chunkSize));
        if (candidates.isEmpty()) {
            return new PurgeChunk(0, 0, afterId);
        }

        int deleted = 0;
        for (MessageAttachment attachment : candidates) {
            if (!deleteObject(attachment.getS3Key())) {
                continue;
            }
            attachmentRepository.delete(attachment);
            deleted++;
        }
        Long lastId = candidates.get(candidates.size() - 1).getId();
        return new PurgeChunk(candidates.size(), deleted, lastId);
    }

    /** scanned가 chunkSize보다 작으면 마지막 청크다. lastId는 다음 호출의 커서. */
    public record PurgeChunk(int scanned, int deleted, Long lastId) {
    }

    private void deleteObjectSafely(String key) {
        // 삭제 실패해도 응답 자체를 막지 않는다 — 고아 정리 스케줄러(§4-6)가 최종적으로 정리한다.
        deleteObject(key);
    }

    /** 삭제 성공 여부를 반환한다 — 정리 스케줄러 · 보존 기간 파기는 실패 시 행을 남겨야 하므로 결과를 알아야 한다. */
    public boolean deleteObject(String key) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(s3Properties.getBucket())
                    .key(key)
                    .build());
            return true;
        } catch (Exception e) {
            log.warn("첨부 객체 삭제 실패 - key: {}", key, e);
            return false;
        }
    }

    public String buildFileUrl(String key) {
        String encodedKey = URLEncoder.encode(key, StandardCharsets.UTF_8)
                .replaceAll("\\+", "%20")
                .replaceAll("%2F", "/");
        if (s3Properties.getCloudFrontDomain() != null && !s3Properties.getCloudFrontDomain().isEmpty()) {
            return "https://" + s3Properties.getCloudFrontDomain() + "/" + encodedKey;
        }
        return String.format("https://%s.s3.%s.amazonaws.com/%s",
                s3Properties.getBucket(), s3Properties.getRegion(), encodedKey);
    }
}
