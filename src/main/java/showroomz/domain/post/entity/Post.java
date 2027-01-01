package showroomz.domain.post.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.post.type.PostDeleteReason;
import showroomz.domain.post.type.PostStatus;
import showroomz.domain.post.type.PostType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 쇼룸 게시물의 <b>공통 뿌리</b> (§24).
 *
 * <p>제목이 없다. 일반 게시물은 제목을 받지 않고(§24-3), 공구 게시물의 제목은 확장 테이블
 * {@code group_buy_post}에서 {@code NOT NULL}로 만든다. 뿌리에 nullable로 두면
 * "일반인데 제목이 들어온" 데이터를 DB가 막지 못한다.
 *
 * <p>상품 연결도 없다. 공구 게시물의 상품은 계약 상품 전부이고 {@code contract_item}에서 읽는다 —
 * 게시물 쪽에 상품을 따로 저장하지 않는다(30 설계 1-8). 예전 구현이 한 엔티티에 "이미지 모드 / 상품 모드"를 욱여넣고
 * {@code if (hasImage && hasProducts) throw}로 방어하던 자리는 {@link PostType} 판별자로 승격됐다.
 *
 * <p>클래스 이름을 {@code Post} 그대로 두는 이유 — 쇼룸 관리(§22-4)의 인기 콘텐츠·팔로잉 정렬이
 * 이 타입을 직접 참조한다. 테이블은 재생성하되 이름은 유지해 그쪽이 함께 무너지지 않게 한다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
        name = "post",
        indexes = {
                @Index(name = "idx_post_creator_status_published", columnList = "creator_id, status, published_at"),
                @Index(name = "idx_post_purge", columnList = "purge_at")
        }
)
public class Post extends BaseTimeEntity {

    /** §24-2 게시물당 최대 장수. DB 제약으로 표현할 수 없어 서비스에서 막는다 */
    public static final int MAX_IMAGE_COUNT = 20;

    /** §24-3 본문 최대 길이 */
    public static final int MAX_CONTENT_LENGTH = 2000;

    /** §24-2 허용 비율 하한 — 4:5(세로) */
    public static final BigDecimal MIN_ASPECT_RATIO = new BigDecimal("0.8000");

    /** §24-2 허용 비율 상한 — 1.91:1(가로) */
    public static final BigDecimal MAX_ASPECT_RATIO = new BigDecimal("1.9100");

    /** aspect_ratio DECIMAL(6,4) */
    private static final int ASPECT_RATIO_SCALE = 4;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "post_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "creator_id", nullable = false, updatable = false)
    private Creator creator;

    @Enumerated(EnumType.STRING)
    @Column(name = "post_type", nullable = false, length = 20, updatable = false)
    private PostType postType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PostStatus status;

    /** 본문 — 선택이다. 사진만 있는 게시물을 허용한다 (§24-3) */
    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    /**
     * 첫 사진 기준 가로/세로 비율 — 나머지 사진 전부에 같은 값이 적용된다 (§24-2 게시물 단위 통일).
     *
     * <p>소비자 피드가 <b>고정 높이 카드로 구현되면 안 되기 때문에</b> 서버가 이 값을 내려준다.
     * 크롭은 FE가 하고 서버는 결과가 허용 범위 안인지 검증만 한다.
     */
    @Column(name = "aspect_ratio", precision = 6, scale = 4)
    private BigDecimal aspectRatio;

    /** 작성 화면에서 비율을 「원본」으로 골랐는가 — 숫자만으로는 4:5 를 고른 것과 가릴 수 없다(다시 열 때 그대로 보인다). */
    @Column(name = "original_ratio", nullable = false)
    private boolean originalRatio = false;

    /** 노출 — 기획 용어를 그대로 쓴다(구 view_count). 인사이트는 카운터가 아니라 원천 로그로 계산한다 */
    @Column(name = "impression_count", nullable = false)
    private Long impressionCount = 0L;

    /** 좋아요 — 구 wishlist_count */
    @Column(name = "like_count", nullable = false)
    private Long likeCount = 0L;

    /** 작성중 → 게시중 전환 시각. <b>재게시해도 갱신하지 않는다</b> — 게시일은 처음 세상에 나온 때다 */
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    /**
     * 게시 후 마지막 본문 수정 시각 — 본문·사진(공구는 제목·본문)을 고친 때만 찍는다.
     *
     * <p>{@code modified_at}(auditing)은 좋아요·노출 수·노출 상태가 바뀔 때도 갱신돼 「수정됨」의 근거가 못 된다.
     * 게시 전 임시저장·제출은 찍지 않는다 — 소비자가 본 적 없는 글의 수정이다.
     */
    @Column(name = "edited_at")
    private LocalDateTime editedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "delete_reason", length = 32)
    private PostDeleteReason deleteReason;

    /** 비공개 보관 만료 — 이후 파기 배치가 행·이미지·S3 객체를 물리 삭제한다 (§24-6) */
    @Column(name = "purge_at")
    private LocalDateTime purgeAt;

    /**
     * 사진 — {@code sort_order} 0번이 대표 사진이다 (§24-2).
     *
     * <p>순서 재배열은 부분 UPDATE가 아니라 <b>전체 교체</b>로 처리한다. {@code (post_id, sort_order)}
     * 유니크 때문에 (1,2,3) → (2,1,3) 같은 중간 상태에서 충돌이 나는데, 장수가 20 이하라
     * 지우고 다시 넣는 비용이 무시할 만하다.
     */
    @OneToMany(mappedBy = "post", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<PostImage> images = new ArrayList<>();

    private Post(Creator creator, PostType postType, PostStatus status, String content, BigDecimal aspectRatio) {
        this.creator = creator;
        this.postType = postType;
        this.status = status;
        this.content = content;
        this.aspectRatio = normalizeRatio(aspectRatio);
        this.impressionCount = 0L;
        this.likeCount = 0L;
    }

    /** 임시저장으로 시작한다 — 사진 1장 또는 본문 1자만 있으면 성립한다 (§24-3) */
    public static Post draft(Creator creator, String content, BigDecimal aspectRatio) {
        return new Post(creator, PostType.GENERAL, PostStatus.DRAFT, content, aspectRatio);
    }

    /** 곧바로 게시한다 — 사진이 최소 1장 있어야 한다 (§24-3) */
    public static Post published(Creator creator, String content, BigDecimal aspectRatio, LocalDateTime now) {
        Post post = new Post(creator, PostType.GENERAL, PostStatus.PUBLISHED, content, aspectRatio);
        post.publishedAt = now;
        return post;
    }

    /**
     * 공구 게시물의 뿌리 — 사진·비율이 없고({@code aspectRatio = null}) 비노출(DRAFT)로 시작한다(31 설계 2-1).
     * 제목·심사 상태는 확장 테이블 {@code group_buy_post}가 가진다.
     *
     * <p>{@code creator}는 요청자가 아니라 <b>공구의 인플루언서</b>를 넘긴다 — 소유의 원천을 공구에 두어야
     * 게시물과 공구의 주인이 어긋날 경로가 없다.
     */
    public static Post groupBuyDraft(Creator creator, String content) {
        return new Post(creator, PostType.GROUP_BUY, PostStatus.DRAFT, content, null);
    }

    /**
     * 공구 게시물의 노출 투영 — {@code GroupBuyPostExposure.sync}만 부른다(31 설계 0-3 · 2-9).
     * 게시일은 처음 노출될 때만 찍는다 — 숨김 해제 후 재노출해도 피드 정렬이 튀지 않는다.
     */
    public void changeGroupBuyExposure(PostStatus target, LocalDateTime now) {
        this.status = target == PostStatus.PUBLISHED ? publishedOrPrivate() : target;
        if (target == PostStatus.PUBLISHED && this.publishedAt == null) {
            this.publishedAt = now;
        }
    }

    /**
     * 본문·비율 수정. 사진 교체는 {@link #replaceImages(List)}가 따로 맡는다 — 일반 게시물 수정은 둘을 함께 부르므로
     * 수정 시각은 여기서 한 번 찍는다. 이미 게시된 적이 있을 때만 찍는다({@link #editedAt}).
     */
    public void updateContent(String content, BigDecimal aspectRatio, LocalDateTime now) {
        this.content = content;
        this.aspectRatio = normalizeRatio(aspectRatio);
        if (this.publishedAt != null) {
            this.editedAt = now;
        }
    }

    public void changeOriginalRatio(boolean originalRatio) {
        this.originalRatio = originalRatio;
    }

    /** 소비자에게 보이는 「마지막 수정 시각」 — 게시 후 수정이 없으면 게시 시각이다. */
    public LocalDateTime getLastModifiedAt() {
        return this.editedAt != null ? this.editedAt : this.publishedAt;
    }

    /**
     * 사진 전체 교체 — 순서 재배열·추가·삭제가 모두 이 한 경로로 들어온다.
     * 넘긴 목록의 인덱스가 곧 {@code sort_order}이고 0번이 대표 사진이 된다.
     */
    public void replaceImages(List<PostImage> newImages) {
        this.images.clear();
        if (newImages == null) {
            return;
        }
        for (int i = 0; i < newImages.size(); i++) {
            PostImage image = newImages.get(i);
            image.attachTo(this, i);
            this.images.add(image);
        }
    }

    /** 작성중 → 게시중. 게시 시각은 처음 한 번만 찍는다 */
    public void publish(LocalDateTime now) {
        this.status = PostStatus.PUBLISHED;
        if (this.publishedAt == null) {
            this.publishedAt = now;
        }
    }

    /** 운영자 조치 — 노출 중지 (§24-5) */
    public void suspend() {
        this.status = PostStatus.SUSPENDED;
    }

    /** 이의 신청 접수 — 이 상태에서만 삭제가 금지된다 (§24-5) */
    public void startReview() {
        this.status = PostStatus.UNDER_REVIEW;
    }

    /**
     * 이의 신청 승인 → 재게시.
     *
     * <p>좋아요·인사이트 복원 로직이 <b>따로 없다.</b> 중지 기간에도 카운터를 깎지 않고 로그를
     * 지우지 않으므로 상태만 되돌리면 그대로 복원된다 (§24-5). 그 사이 탈퇴한 인플루언서면 다시 보이지 않고 비공개가 된다(AF-16).
     */
    public void republish() {
        this.status = publishedOrPrivate();
    }

    private PostStatus publishedOrPrivate() {
        return creator != null && creator.isWithdrawn() ? PostStatus.PRIVATE : PostStatus.PUBLISHED;
    }

    /**
     * 영구 삭제 — 인플루언서 기준의 삭제다 (§24-6).
     *
     * <p>행을 지우지 않는다. 목록·쇼룸·인사이트에서 사라지고 본인은 복구할 수 없되, 서버는
     * {@code purgeAt}까지 비공개로 보관하고 그동안은 운영자 콘솔에서만 조회된다.
     */
    public void softDelete(PostDeleteReason reason, LocalDateTime now, LocalDateTime purgeAt) {
        this.status = PostStatus.DELETED;
        this.deleteReason = reason;
        this.deletedAt = now;
        this.purgeAt = purgeAt;
    }

    public void increaseImpressionCount() {
        this.impressionCount++;
    }

    public void increaseLikeCount() {
        this.likeCount++;
    }

    public void decreaseLikeCount() {
        if (this.likeCount > 0) {
            this.likeCount--;
        }
    }

    public boolean isOwnedBy(Long creatorId) {
        return creatorId != null && this.creator.getId().equals(creatorId);
    }

    public boolean isDeleted() {
        return this.status == PostStatus.DELETED;
    }

    public boolean isGeneral() {
        return this.postType == PostType.GENERAL;
    }

    public boolean isVisibleToConsumer() {
        return this.status.isVisibleToConsumer();
    }

    /** 대표 사진 — 첫 장이다. 쇼룸 격자 썸네일이자 게시물 비율의 기준 (§24-2) */
    public PostImage getRepresentativeImage() {
        return this.images.isEmpty() ? null : this.images.get(0);
    }

    public int getImageCount() {
        return this.images.size();
    }

    /** 저장 전 비율을 컬럼 스케일(DECIMAL(6,4))에 맞춘다 — 범위 검증은 서비스가 앞에서 끝낸다 */
    private static BigDecimal normalizeRatio(BigDecimal ratio) {
        return ratio == null ? null : ratio.setScale(ASPECT_RATIO_SCALE, RoundingMode.HALF_UP);
    }
}
