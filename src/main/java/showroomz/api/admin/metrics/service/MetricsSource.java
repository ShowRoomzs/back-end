package showroomz.api.admin.metrics.service;

import showroomz.api.admin.metrics.type.MetricsTaskKind;
import showroomz.domain.metrics.repository.MetricsQueryRepository.ClaimLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Event;
import showroomz.domain.metrics.repository.MetricsQueryRepository.GroupBuyLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Onboarding;
import showroomz.domain.metrics.repository.MetricsQueryRepository.PaidLine;
import showroomz.domain.metrics.repository.MetricsQueryRepository.Signup;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 한 구간 [from, to) 의 원천 행(68 계획 3-12) — 한 번 읽어 두고, 숫자 · 막대 · 표는 {@link MetricsSlice} 가 이 안에서 잘라 센다. 막대마다
 * 쿼리하지 않으려는 것이다.
 *
 * @param openedAt      인플루언서 → 구간 끝까지 공구를 연 시각들
 * @param establishedAt 브랜드 → 구간 끝까지 계약을 성립시킨 시각들
 * @param paidAt        소비자 → 구간 끝까지 결제한 시각들(구간 안에 결제한 소비자만)
 * @param firstFollows  「인플루언서 id:소비자 id」 → 가장 이른 팔로우
 * @param results       구간 안에 종료된 공구의 판매 결과
 * @param followers     시각 → 인플루언서별 팔로워 수
 */
record MetricsSource(LocalDateTime from, LocalDateTime to, List<PaidLine> lines, List<Event> deliveries,
                     List<ClaimLine> claims, Map<Long, GroupBuyLine> groupBuys, Map<Long, List<LocalDateTime>> openedAt,
                     Map<Long, List<LocalDateTime>> establishedAt, Map<Long, List<LocalDateTime>> paidAt,
                     Map<String, LocalDateTime> firstFollows, List<Signup> signups, List<Onboarding> onboarding,
                     List<Task> tasks, Map<Long, Result> results, Map<Long, String> brandNames,
                     Map<Long, String> creatorNames, Followers followers) {

    /**
     * 운영자가 처리를 끝낸 할 일.
     *
     * @param businessDays 접수일 다음 날부터 처리일까지의 영업일 수(같은 날 처리 = 0)
     */
    record Task(MetricsTaskKind kind, LocalDateTime receivedAt, LocalDateTime handledAt, boolean late, int businessDays) {
    }

    /**
     * 종료된 공구의 결과 — 공구 전체 기준.
     *
     * @param minQuantity 계약의 최소 물량 합 — 정하지 않은 상품이 있으면 {@code null}
     * @param reward      정산된 리워드 · 정산 전이면 리워드율로 추정
     * @param roi         거래액 ÷ (리워드 + 고정 지급비) — 비용이 0 이면 {@code null}
     */
    record Result(Integer minQuantity, long sold, long gross, long reward, long fixedFee, Double roi) {

        boolean judged() {
            return minQuantity != null && minQuantity > 0;
        }

        boolean achieved() {
            return judged() && sold >= minQuantity;
        }
    }

    /** 팔로워 수는 시각마다 다르다 — 필요한 시각만 한 번씩 읽는다. */
    static final class Followers {

        private final Function<LocalDateTime, Map<Long, Long>> reader;
        private final Map<LocalDateTime, Map<Long, Long>> byTime = new ConcurrentHashMap<>();

        Followers(Function<LocalDateTime, Map<Long, Long>> reader) {
            this.reader = reader;
        }

        Map<Long, Long> at(LocalDateTime at) {
            return byTime.computeIfAbsent(at, reader);
        }
    }
}
