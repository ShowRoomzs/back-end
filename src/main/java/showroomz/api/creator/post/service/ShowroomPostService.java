package showroomz.api.creator.post.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.creator.post.DTO.PostDto;
import showroomz.api.creator.post.type.PostSaveAction;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.service.CreatorSanctionGuard;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.post.entity.Post;
import showroomz.domain.post.entity.PostAppeal;
import showroomz.domain.post.entity.PostImage;
import showroomz.domain.post.entity.PostOriginalDownload;
import showroomz.domain.post.entity.PostSuspension;
import showroomz.domain.post.policy.PostPolicies;
import showroomz.domain.post.repository.PostAppealRepository;
import showroomz.domain.post.repository.PostImageRepository;
import showroomz.domain.post.repository.PostOriginalDownloadRepository;
import showroomz.domain.post.repository.PostRepository;
import showroomz.domain.post.repository.PostSuspensionRepository;
import showroomz.domain.post.service.PostNotificationService;
import showroomz.domain.post.type.PostAppealStatus;
import showroomz.domain.post.type.PostDeleteReason;
import showroomz.domain.post.type.PostNotificationEvent;
import showroomz.domain.post.type.PostStatus;
import showroomz.domain.post.type.SuspensionResolution;
import showroomz.global.config.properties.PostProperties;
import showroomz.global.dto.PaginationInfo;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 쇼룸 스튜디오 「게시물」 (§24) — 인플루언서가 자기 콘텐츠를 만들고 관리하는 화면의 서버 쪽.
 *
 * <p>이 서비스가 지키는 규칙 세 가지.
 *
 * <ol>
 *   <li><b>버튼 활성 조건을 서버도 검증한다.</b> FE는 "에러 문구 없이 비활성만"으로 표현하지만(§24-3),
 *       서버까지 막지 않으면 API 직접 호출로 빈 게시물이 생긴다. FE가 그 상태에 도달할 일이 없으므로
 *       서버가 거절해도 문구 정책과 충돌하지 않는다.</li>
 *   <li><b>삭제는 상태 전이다.</b> §24-6의 "영구 삭제"는 인플루언서 기준의 삭제이고, 서버는
 *       보관 기간이 끝날 때까지 비공개로 들고 있는다. 물리 삭제는 파기 배치만 한다.</li>
 *   <li><b>자율 숨김이 없다.</b> 인플루언서가 스스로 내리는 방법은 삭제뿐이므로(§24-1)
 *       노출 여부를 켜고 끄는 API를 만들지 않는다.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShowroomPostService {

    /** 목록 카드의 본문 미리보기 길이 — 제목이 없으므로 이 조각이 게시물을 알아보는 단서다 */
    private static final int CONTENT_PREVIEW_LENGTH = 40;

    /** 상태 탭 4종 (§24-1) — 전체 탭은 status = null로 표현한다 */
    private static final List<PostStatus> TAB_STATUSES =
            List.of(PostStatus.PUBLISHED, PostStatus.SUSPENDED, PostStatus.DRAFT);

    private final PostRepository postRepository;
    private final PostImageRepository postImageRepository;
    private final PostSuspensionRepository postSuspensionRepository;
    private final PostAppealRepository postAppealRepository;
    private final CreatorRepository creatorRepository;
    private final PostPolicies postPolicies;
    private final PostNotificationService postNotificationService;
    private final PostProperties postProperties;
    private final CreatorSanctionGuard sanctionGuard;
    private final PostOriginalDownloadRepository postOriginalDownloadRepository;

    // ------------------------------------------------------------------ 작성·수정

    @Transactional
    public PostDto.PostIdResponse createPost(Long userId, PostDto.SavePostRequest request) {
        Creator creator = getMyCreator(userId);
        List<PostDto.PostImageRequest> images = safeImages(request.getImages());

        validateSaveable(request.getAction(), images, request.getContent());
        if (request.getAction() == PostSaveAction.PUBLISH) {
            // 계정 정지 중 새 게시물 등록 차단(§51-1 · 53 설계서 4-2) — 임시저장은 막지 않는다.
            sanctionGuard.requireCanPublishPost(creator);
        }

        LocalDateTime now = LocalDateTime.now();
        BigDecimal aspectRatio = resolveAspectRatio(images);
        Post post = request.getAction() == PostSaveAction.PUBLISH
                ? Post.published(creator, request.getContent(), aspectRatio, now)
                : Post.draft(creator, request.getContent(), aspectRatio);

        post.changeOriginalRatio(Boolean.TRUE.equals(request.getOriginalRatio()));
        post.replaceImages(toImageEntities(images));
        if (request.getAction() == PostSaveAction.PUBLISH) {
            postPolicies.of(post).validateForPublish(post);
        }

        Post saved = postRepository.save(post);

        if (request.getAction() == PostSaveAction.PUBLISH) {
            notifyFollowers(saved);
        }
        return PostDto.PostIdResponse.of(saved);
    }

    /**
     * 수정 — 사진은 <b>전체 교체</b>다.
     *
     * <p>추가·삭제·순서 변경을 각각의 엔드포인트로 나누지 않는다. 화면이 그리는 것은 언제나
     * "지금 이 순서의 사진들"이고, {@code (post_id, sort_order)} 유니크 때문에 부분 갱신은
     * 중간 상태에서 충돌한다.
     */
    @Transactional
    public PostDto.PostIdResponse updatePost(Long userId, Long postId, PostDto.SavePostRequest request) {
        Creator creator = getMyCreator(userId);
        Post post = getMyPost(creator, postId);
        List<PostDto.PostImageRequest> images = safeImages(request.getImages());

        // 중지·심사 중에는 수정할 수 없다 — 심사 대상이 도중에 바뀌면 안 된다(§24-5)
        postPolicies.of(post).validateEditable(post);
        validateSaveable(request.getAction(), images, request.getContent());

        post.updateContent(request.getContent(), resolveAspectRatio(images), LocalDateTime.now());
        if (request.getOriginalRatio() != null) {
            post.changeOriginalRatio(request.getOriginalRatio());
        }
        replaceImages(post, images);

        boolean publishing = request.getAction() == PostSaveAction.PUBLISH;
        boolean firstPublish = post.getStatus() == PostStatus.DRAFT && publishing;
        if (firstPublish) {
            sanctionGuard.requireCanPublishPost(creator);
        }

        // 이미 게시중인 게시물은 action이 임시저장이어도 계속 노출된다 — 그래서 게시 조건을 다시 확인한다.
        // 확인하지 않으면 사진을 전부 뺀 저장이 통과해 소비자 피드에 사진 없는 카드가 남는다(§24-3).
        if (publishing || post.getStatus() == PostStatus.PUBLISHED) {
            postPolicies.of(post).validateForPublish(post);
        }
        if (publishing) {
            post.publish(LocalDateTime.now());
        }

        // 게시 후 수정은 팔로워 알림을 재발송하지 않는다(§24-3) — 처음 나갈 때만 통지한다
        if (firstPublish) {
            notifyFollowers(post);
        }
        return PostDto.PostIdResponse.of(post);
    }

    /** 작성중 → 게시중. 목록 카드의 「게시하기」가 부르는 자리다 */
    @Transactional
    public PostDto.PostIdResponse publish(Long userId, Long postId) {
        Creator creator = getMyCreator(userId);
        Post post = getMyPost(creator, postId);

        if (post.getStatus() != PostStatus.DRAFT) {
            throw new BusinessException(post.getStatus() == PostStatus.PUBLISHED
                    ? ErrorCode.POST_ALREADY_PUBLISHED
                    : ErrorCode.POST_NOT_EDITABLE);
        }

        sanctionGuard.requireCanPublishPost(creator);
        postPolicies.of(post).validateForPublish(post);
        post.publish(LocalDateTime.now());
        notifyFollowers(post);

        return PostDto.PostIdResponse.of(post);
    }

    /**
     * 삭제 — 되돌릴 수 없고 좋아요 수도 함께 사라진다(§24-3 모달 고지).
     *
     * <p>중지 기간 중의 본인 삭제는 <b>허용</b>한다. 다투고 싶지 않은 인플루언서에게 출구가 필요하고,
     * 기한을 기다려 자동 삭제되는 것을 보고만 있게 하면 자기 콘텐츠에 대한 통제권을 빼앗는 셈이다.
     * 다만 심사 중에는 막는다 — 신청 후 도중에 지우면 처리 결과가 붕 뜬다(§24-5).
     */
    @Transactional
    public void deletePost(Long userId, Long postId) {
        Creator creator = getMyCreator(userId);
        Post post = getMyPost(creator, postId);

        if (!post.getStatus().isDeletable()) {
            throw new BusinessException(ErrorCode.POST_NOT_DELETABLE);
        }

        LocalDateTime now = LocalDateTime.now();
        // 진행 중인 조치가 있었다면 함께 닫는다 — 열린 채로 두면 기한 만료 배치가 이미 지운 것을 또 집는다
        postSuspensionRepository.findFirstByPost_IdAndResolutionIsNullOrderBySuspendedAtDesc(postId)
                .ifPresent(suspension -> suspension.resolve(SuspensionResolution.DELETED_BY_SELF, now));

        post.softDelete(PostDeleteReason.SELF, now, now.plusMonths(postProperties.getRetentionMonths()));

        postNotificationService.notify(post, PostNotificationEvent.DELETED_BY_SELF,
                PostNotificationService.payload(
                        "deletedAt", now.toString(),
                        "retentionMonths", postProperties.getRetentionMonths()));
    }

    // ------------------------------------------------------------------ 조회

    /**
     * 목록 — 상태 탭 건수를 <b>같은 트랜잭션에서</b> 함께 내려준다 (§24-1).
     *
     * <p>탭 4개를 각각 호출하면 요청이 4배가 되고, 탭을 옮길 때마다 숫자가 흔들린다.
     */
    public PostDto.PostPageResponse getPostList(Long userId, PostStatus status, PagingRequest pagingRequest) {
        Creator creator = getMyCreator(userId);
        Pageable pageable = pagingRequest.toPageable();

        Page<Post> page = postRepository.findStudioPosts(creator.getId(), status, pageable);
        List<Long> postIds = page.getContent().stream().map(Post::getId).toList();

        Map<Long, List<String>> imagesByPost = imagesByPost(postIds);
        Map<Long, PostSuspension> suspensions = openSuspensions(page.getContent());

        List<PostDto.PostListItem> content = page.getContent().stream()
                .map(post -> {
                    List<String> imageUrls = imagesByPost.getOrDefault(post.getId(), List.of());
                    PostSuspension suspension = suspensions.get(post.getId());
                    return PostDto.PostListItem.builder()
                            .postId(post.getId())
                            .status(post.getStatus())
                            .imageUrls(imageUrls)
                            .imageCount(imageUrls.size())
                            .contentPreview(preview(post.getContent()))
                            .impressionCount(post.getImpressionCount())
                            .likeCount(post.getLikeCount())
                            .publishedAt(post.getPublishedAt())
                            .createdAt(post.getCreatedAt())
                            .appealDeadline(suspension == null ? null : suspension.getAppealDeadline())
                            .suspendedAt(suspension == null ? null : suspension.getSuspendedAt())
                            .build();
                })
                .toList();

        return PostDto.PostPageResponse.builder()
                .content(content)
                .pageInfo(new PaginationInfo(page))
                .statusCounts(statusCounts(creator.getId()))
                .build();
    }

    public PostDto.PostDetailResponse getPost(Long userId, Long postId) {
        Creator creator = getMyCreator(userId);
        Post post = postRepository.findByIdWithImages(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        requireOwnedAndAlive(post, creator);

        PostSuspension suspension = postSuspensionRepository
                .findFirstByPost_IdAndResolutionIsNullOrderBySuspendedAtDesc(postId)
                .orElse(null);
        PostAppeal appeal = postAppealRepository.findByPost_Id(postId).orElse(null);

        return PostDto.PostDetailResponse.builder()
                .postId(post.getId())
                .status(post.getStatus())
                .content(post.getContent())
                .aspectRatio(post.getAspectRatio())
                .originalRatio(post.isOriginalRatio())
                .images(toImageResponses(post.getImages()))
                .impressionCount(post.getImpressionCount())
                .likeCount(post.getLikeCount())
                .publishedAt(post.getPublishedAt())
                .createdAt(post.getCreatedAt())
                .modifiedAt(post.getModifiedAt())
                .editable(post.getStatus().isEditable())
                .deletable(post.getStatus().isDeletable())
                .suspension(toSuspensionResponse(suspension, appeal))
                .appeal(toAppealResponse(appeal))
                .build();
    }

    // ------------------------------------------------------------------ 이의 신청 · 원본

    /**
     * 이의 신청 (§24-5) — 게시물당 1회.
     *
     * <p>중복은 DB 유니크가 최종적으로 막는다. 여기서 먼저 검사하는 것은 사용자에게
     * 도메인 메시지를 돌려주기 위해서지, 동시 요청을 막기 위해서가 아니다.
     */
    @Transactional
    public PostDto.AppealResponse submitAppeal(Long userId, Long postId, PostDto.AppealRequest request) {
        Creator creator = getMyCreator(userId);
        Post post = getMyPost(creator, postId);

        if (post.getStatus() != PostStatus.SUSPENDED) {
            throw new BusinessException(ErrorCode.POST_NOT_SUSPENDED);
        }
        if (postAppealRepository.existsByPost_Id(postId)) {
            throw new BusinessException(ErrorCode.POST_APPEAL_ALREADY_SUBMITTED);
        }

        LocalDateTime now = LocalDateTime.now();
        PostSuspension suspension = postSuspensionRepository
                .findFirstByPost_IdAndResolutionIsNullOrderBySuspendedAtDesc(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_SUSPENDED));
        if (!suspension.isAppealable(now)) {
            throw new BusinessException(ErrorCode.POST_APPEAL_DEADLINE_PASSED);
        }

        PostAppeal appeal = postAppealRepository.save(
                new PostAppeal(suspension, post, request.getContent(), now));
        post.startReview();

        postNotificationService.notify(post, PostNotificationEvent.APPEAL_RECEIVED,
                PostNotificationService.payload(
                        "appealId", appeal.getId(),
                        "submittedAt", now.toString(),
                        "expectedReviewBusinessDays", postProperties.getAppealReviewBusinessDays()));

        return toAppealResponse(appeal);
    }

    /**
     * 원본 내려받기 (§24-6) — 반려 통지 후 유예 기간 동안 <b>본인만</b> 받을 수 있다.
     *
     * <p>크롭본이 아니라 원본을 주는 이유 — 인플루언서가 자기 콘텐츠의 원본을 잃는 상황이
     * 분쟁으로 이어진다. 그래서 파기 시점까지 {@code original_url}을 함께 보관한다.
     *
     * <p>삭제된 게시물을 유예 중에 받아 가면 기록을 남긴다 — 어드민 삭제 경위의 「작성자 내려받기 N회」이고
     * 「내 사진을 돌려 달라」 문의의 답이다(§54-6). 살아 있는 게시물의 원본 조회는 상세 화면의 일부라 남기지 않는다.
     */
    @Transactional
    public PostDto.OriginalImagesResponse getOriginalImages(Long userId, Long postId) {
        Creator creator = getMyCreator(userId);
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        if (!post.isOwnedBy(creator.getId())) {
            throw new BusinessException(ErrorCode.POST_ACCESS_DENIED);
        }

        LocalDateTime now = LocalDateTime.now();
        PostAppeal appeal = postAppealRepository.findByPost_Id(postId).orElse(null);
        boolean rejectedWithinGrace = appeal != null
                && appeal.getStatus() == PostAppealStatus.REJECTED
                && appeal.isWithinGracePeriod(now);

        // 살아 있는 게시물은 상세 화면에서 원본을 그대로 볼 수 있으므로, 이 경로는 내려간 게시물을 위한 것이다.
        if (!rejectedWithinGrace && post.isDeleted()) {
            throw new BusinessException(ErrorCode.POST_ORIGINAL_DOWNLOAD_UNAVAILABLE);
        }

        List<PostImage> images = postImageRepository.findByPost_IdOrderBySortOrderAsc(postId);
        if (rejectedWithinGrace && post.isDeleted()) {
            postOriginalDownloadRepository.save(new PostOriginalDownload(
                    postId, creator.getId(), appeal.getId(), images.size(), now));
        }
        return PostDto.OriginalImagesResponse.builder()
                .graceUntil(appeal == null ? null : appeal.getGraceUntil())
                .images(toImageResponses(images))
                .build();
    }

    // ------------------------------------------------------------------ 내부

    /**
     * 버튼 활성 조건 (§24-3).
     *
     * <ul>
     *   <li>임시저장 — 사진 1장 <b>또는</b> 본문 1자. 무엇이든 남길 게 있어야 저장이 성립한다</li>
     *   <li>게시하기 — 사진 최소 1장 (이 검증은 {@code PostPolicy}가 맡는다)</li>
     * </ul>
     */
    private void validateSaveable(PostSaveAction action, List<PostDto.PostImageRequest> images, String content) {
        if (images.size() > Post.MAX_IMAGE_COUNT) {
            throw new BusinessException(ErrorCode.POST_IMAGE_LIMIT_EXCEEDED);
        }
        if (content != null && content.length() > Post.MAX_CONTENT_LENGTH) {
            throw new BusinessException(ErrorCode.POST_CONTENT_TOO_LONG);
        }
        if (action == PostSaveAction.DRAFT && images.isEmpty() && (content == null || content.isBlank())) {
            throw new BusinessException(ErrorCode.POST_EMPTY);
        }
    }

    /**
     * 게시물 비율 — <b>첫 번째 사진</b>의 가로/세로가 나머지 전부에 적용된다 (§24-2 게시물 단위 통일).
     *
     * <p>크롭은 FE가 하고 서버는 결과가 허용 범위(1.91:1 ~ 4:5) 안인지 확인만 한다.
     * 서버에 이미지 처리 파이프라인을 새로 들이지 않기 위한 경계다.
     */
    private BigDecimal resolveAspectRatio(List<PostDto.PostImageRequest> images) {
        if (images.isEmpty()) {
            return null;
        }
        PostDto.PostImageRequest first = images.get(0);
        BigDecimal ratio = BigDecimal.valueOf(first.getWidth())
                .divide(BigDecimal.valueOf(first.getHeight()), 4, RoundingMode.HALF_UP);

        if (ratio.compareTo(Post.MIN_ASPECT_RATIO) < 0 || ratio.compareTo(Post.MAX_ASPECT_RATIO) > 0) {
            throw new BusinessException(ErrorCode.POST_ASPECT_RATIO_OUT_OF_RANGE);
        }
        return ratio;
    }

    /**
     * 이미 저장된 게시물의 사진 교체 — 지우기와 넣기 사이에 <b>플러시가 반드시 들어간다.</b>
     *
     * <p>{@code (post_id, sort_order)} 유니크 때문이다. 한 플러시에 맡기면 하이버네이트가 INSERT를
     * 고아 DELETE보다 먼저 내보내므로, 새 0번이 아직 살아 있는 옛 0번과 부딪혀 커밋이 통째로
     * 터진다. 순서를 바꾸든 장수를 줄이든 <b>사진을 건드리는 모든 수정</b>이 여기에 걸린다.
     *
     * <p>작성({@code createPost})에는 필요 없다 — 지울 행이 애초에 없다.
     */
    private void replaceImages(Post post, List<PostDto.PostImageRequest> images) {
        post.replaceImages(List.of());
        postRepository.flush();
        post.replaceImages(toImageEntities(images));
    }

    private List<PostImage> toImageEntities(List<PostDto.PostImageRequest> images) {
        return images.stream()
                .map(image -> new PostImage(
                        image.getImageUrl(), image.getOriginalUrl(),
                        image.getWidth(), image.getHeight(), image.getFileSize()))
                .collect(Collectors.toList());
    }

    private static List<PostDto.PostImageResponse> toImageResponses(List<PostImage> images) {
        return images.stream()
                .map(image -> PostDto.PostImageResponse.builder()
                        .sortOrder(image.getSortOrder())
                        .imageUrl(image.getImageUrl())
                        .originalUrl(image.getOriginalUrl())
                        .width(image.getWidth())
                        .height(image.getHeight())
                        .build())
                .toList();
    }

    private PostDto.SuspensionResponse toSuspensionResponse(PostSuspension suspension, PostAppeal appeal) {
        if (suspension == null) {
            return null;
        }
        boolean appealable = appeal == null && suspension.isAppealable(LocalDateTime.now());
        return PostDto.SuspensionResponse.builder()
                .suspensionId(suspension.getId())
                .reasonCode(suspension.getReasonCode())
                .reasonLabel(suspension.getReasonCode().getLabel())
                .reasonDetail(suspension.getReasonDetail())
                .policyRef(suspension.getPolicyRef())
                .suspendedAt(suspension.getSuspendedAt())
                .suspendedBy(suspension.getSuspendedBy())
                .appealDeadline(suspension.getAppealDeadline())
                .appealable(appealable)
                .build();
    }

    private PostDto.AppealResponse toAppealResponse(PostAppeal appeal) {
        if (appeal == null) {
            return null;
        }
        return PostDto.AppealResponse.builder()
                .appealId(appeal.getId())
                .status(appeal.getStatus())
                .content(appeal.getContent())
                .submittedAt(appeal.getSubmittedAt())
                .reviewedAt(appeal.getReviewedAt())
                .reviewComment(appeal.getReviewComment())
                .graceUntil(appeal.getGraceUntil())
                .expectedReviewBusinessDays(postProperties.getAppealReviewBusinessDays())
                .build();
    }

    private List<PostDto.StatusCount> statusCounts(Long creatorId) {
        Map<PostStatus, Long> counts = new EnumMap<>(PostStatus.class);
        for (Object[] row : postRepository.countByCreatorGroupedByStatus(creatorId)) {
            counts.put((PostStatus) row[0], ((Number) row[1]).longValue());
        }
        List<PostDto.StatusCount> result = new ArrayList<>();
        result.add(new PostDto.StatusCount(null, "전체", counts.values().stream().mapToLong(Long::longValue).sum()));
        for (PostStatus status : TAB_STATUSES) {
            // 탭이 담는 상태는 PostStatus가 안다 — 목록 쿼리도 같은 답을 쓴다(§24-5 심사 중은 노출 중지 탭)
            long count = status.tabMembers().stream()
                    .mapToLong(member -> counts.getOrDefault(member, 0L))
                    .sum();
            result.add(new PostDto.StatusCount(status, label(status), count));
        }
        return result;
    }

    private static String label(PostStatus status) {
        return switch (status) {
            case DRAFT -> "작성중";
            case PUBLISHED -> "게시 중";
            case SUSPENDED, UNDER_REVIEW -> "노출 중지";
            case PRIVATE -> "비공개";
            case DELETED -> "삭제됨";
        };
    }

    /** 목록 한 페이지의 사진을 한 번에 읽어 게시물별로 묶는다 — S1 카드 넘김용 imageUrls와 imageCount를 같이 채운다 */
    private Map<Long, List<String>> imagesByPost(List<Long> postIds) {
        if (postIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return postImageRepository.findByPostIdsOrdered(postIds).stream()
                .collect(Collectors.groupingBy(
                        image -> image.getPost().getId(),
                        Collectors.mapping(PostImage::getImageUrl, Collectors.toList())));
    }

    /**
     * 목록 카드에 남은 기한을 함께 보여주기 위한 값 — 중지·심사 중인 게시물만 <b>한 번에</b> 조회한다.
     *
     * <p>게시물마다 물으면 노출 중지가 많은 페이지에서 조회가 페이지 크기만큼 늘어난다. 조치가
     * 여러 번 쌓인 게시물은 조치 시각 오름차순으로 받아 덮어쓰므로 가장 최근 건이 남는다.
     */
    private Map<Long, PostSuspension> openSuspensions(List<Post> posts) {
        List<Long> postIds = posts.stream()
                .filter(post -> post.getStatus() == PostStatus.SUSPENDED
                        || post.getStatus() == PostStatus.UNDER_REVIEW)
                .map(Post::getId)
                .toList();
        if (postIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Long, PostSuspension> open = new HashMap<>();
        for (PostSuspension suspension : postSuspensionRepository.findOpenByPostIds(postIds)) {
            open.put(suspension.getPost().getId(), suspension);
        }
        return open;
    }

    private static String preview(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String flattened = content.replaceAll("\\s+", " ").trim();
        return flattened.length() <= CONTENT_PREVIEW_LENGTH
                ? flattened
                : flattened.substring(0, CONTENT_PREVIEW_LENGTH) + "…";
    }

    private static List<PostDto.PostImageRequest> safeImages(List<PostDto.PostImageRequest> images) {
        return images == null ? List.of() : images.stream().filter(Objects::nonNull).toList();
    }

    /**
     * 팔로워 신규 게시물 알림 (§24-8 ⓗ).
     *
     * <p>여기서는 이력만 남긴다. 실제 FCM 발송은 {@code PostNotificationDispatcher}가
     * <b>이 트랜잭션이 커밋된 뒤</b> 별도 스레드에서 한다 — 롤백된 게시물의 알림이 나가지 않게,
     * 그리고 팔로워 수만 명의 발송이 이 API의 응답을 붙들지 않게 하기 위해서다.
     */
    private void notifyFollowers(Post post) {
        postNotificationService.notify(post, PostNotificationEvent.PUBLISHED_TO_FOLLOWERS,
                PostNotificationService.payload("publishedAt", String.valueOf(post.getPublishedAt())));
    }

    private Creator getMyCreator(Long userId) {
        return creatorRepository.findByUser_Id(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }

    private Post getMyPost(Creator creator, Long postId) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        requireOwnedAndAlive(post, creator);
        return post;
    }

    /**
     * 삭제된 게시물은 본인에게도 없는 것으로 보인다 — 별도 화면을 두지 않는다(§24-6).
     *
     * <p>공구 게시물도 이 API에는 없는 것으로 보인다(31 설계 0-6 ①). 여기로 들어오면 승인대기 잠금을 우회해
     * 본문을 바꾸거나 사진을 붙이거나 원문을 지울 수 있다 — 공구 게시물 쓰기는 {@code /v1/creator/group-buys}만 한다.
     */
    private void requireOwnedAndAlive(Post post, Creator creator) {
        if (!post.isOwnedBy(creator.getId())) {
            throw new BusinessException(ErrorCode.POST_ACCESS_DENIED);
        }
        if (post.isDeleted() || !post.isGeneral()) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
    }
}
