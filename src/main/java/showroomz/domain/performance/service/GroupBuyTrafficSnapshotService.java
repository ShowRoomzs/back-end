package showroomz.domain.performance.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.entity.GroupBuyPost;
import showroomz.domain.groupbuy.repository.GroupBuyPostRepository;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.member.creator.repository.CreatorFollowEventRepository;
import showroomz.domain.member.creator.service.FollowerTimeline;
import showroomz.domain.performance.entity.GroupBuyProductViewSnapshot;
import showroomz.domain.performance.entity.GroupBuyTrafficSnapshot;
import showroomz.domain.performance.repository.GroupBuyProductViewSnapshotRepository;
import showroomz.domain.performance.repository.GroupBuyTrafficSnapshotRepository;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 공구 성과 유입 확정값 저장(12-03new 수정요청 I-5) — 공구 기간이 끝난 종결 공구의 쇼룸 방문 · 상품 상세 조회 · 게시물 노출 숫자를 원본 로그에서
 * 세어 저장한다. 성과 리더와 같은 {@link GroupBuyTrafficCounter} 를 쓴다. 기간이 끝난 뒤에는 그 기간의 로그가 더 생기지 않으므로 값이 바뀌지 않는다.
 */
@Service
@RequiredArgsConstructor
public class GroupBuyTrafficSnapshotService {

    /** 한 번에 저장하는 공구 수 — 호출자가 빈 결과가 나올 때까지 되풀이한다. */
    public static final int BATCH_SIZE = 50;

    static final Set<GroupBuyStatus> CLOSED = EnumSet.of(GroupBuyStatus.ENDED, GroupBuyStatus.SETTLED,
            GroupBuyStatus.SUSPENDED, GroupBuyStatus.TERMINATED);

    private final GroupBuyTrafficSnapshotRepository snapshotRepository;
    private final GroupBuyProductViewSnapshotRepository productViewSnapshotRepository;
    private final GroupBuyPostRepository groupBuyPostRepository;
    private final CreatorFollowEventRepository followEventRepository;
    private final GroupBuyTrafficCounter trafficCounter;
    private final GroupBuyTrafficBreakdown breakdown;
    private final GroupBuyRepository groupBuyRepository;

    /** @return 이번에 저장한 공구 수 — {@link #BATCH_SIZE} 보다 작으면 남은 대상이 없다 */
    @Transactional
    public int captureClosed(LocalDateTime now) {
        List<GroupBuy> targets = snapshotRepository.findClosedWithoutSnapshot(CLOSED, now, PageRequest.of(0, BATCH_SIZE));
        for (GroupBuy groupBuy : targets) {
            capture(groupBuy, now);
        }
        return targets.size();
    }

    /**
     * 일별 · 시간대 확정값 백필(61 수정계획 8-2) — 이 기능 전에 확정값만 저장된 공구를, 원본이 남아 있는 동안 나눠 저장한다.
     * 기간 · 게시물은 확정값에 저장된 것을 쓴다.
     *
     * @param floor 원본이 남아 있는 가장 이른 시각 — 이보다 먼저 시작한 공구는 숫자가 일부만 남아 건너뛴다
     * @return 이번에 나눈 공구 수 — {@link #BATCH_SIZE} 보다 작으면 남은 대상이 없다
     */
    @Transactional
    public int backfillBreakdown(LocalDateTime floor, LocalDateTime now) {
        List<GroupBuyTrafficSnapshot> targets = snapshotRepository.findWithoutBreakdown(floor, PageRequest.of(0, BATCH_SIZE));
        for (GroupBuyTrafficSnapshot snapshot : targets) {
            Long creatorId = groupBuyRepository.findById(snapshot.getGroupBuyId())
                    .map(g -> g.getCreator().getId()).orElse(null);
            if (creatorId != null) {
                Long postId = groupBuyPostRepository.findByGroupBuyId(snapshot.getGroupBuyId())
                        .map(GroupBuyPost::getPostId).orElse(null);
                breakdown.capture(snapshot.getGroupBuyId(), creatorId, postId, snapshot.getWindowFrom(), snapshot.getWindowTo());
            }
            snapshot.markBreakdown(now);
        }
        return targets.size();
    }

    private void capture(GroupBuy groupBuy, LocalDateTime now) {
        Long groupBuyId = groupBuy.getId();
        Long creatorId = groupBuy.getCreator().getId();
        LocalDateTime from = groupBuy.getStartAt();
        LocalDateTime to = groupBuy.getEndedAt() != null ? groupBuy.getEndedAt() : groupBuy.getEndAt();
        Long postId = groupBuyPostRepository.findByGroupBuyId(groupBuyId).map(GroupBuyPost::getPostId).orElse(null);
        FollowerTimeline timeline = new FollowerTimeline(followEventRepository.findTimeline(creatorId, now));

        GroupBuyTrafficCounter.Counts counts = trafficCounter.count(groupBuyId, creatorId, postId, from, to, timeline);
        GroupBuyTrafficSnapshot snapshot = snapshotRepository.save(
                GroupBuyTrafficSnapshot.of(groupBuyId, from, to, counts.traffic(), postId, counts.post(), now));
        breakdown.capture(groupBuyId, creatorId, postId, from, to);
        snapshot.markBreakdown(now);
        for (Map.Entry<Long, long[]> entry : counts.productViews().entrySet()) {
            productViewSnapshotRepository.save(new GroupBuyProductViewSnapshot(groupBuyId, entry.getKey(),
                    entry.getValue()[0], entry.getValue()[1]));
        }
    }
}
