package showroomz.api.admin.inquiry.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import showroomz.api.admin.inquiry.type.AdminInquiryStatusFilter;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.inquiry.entity.QOneToOneInquiry;
import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.cs.type.CsCategory;
import showroomz.domain.member.user.entity.QUsers;
import showroomz.domain.order.entity.QOrder;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class AdminInquiryQueryRepository {

    private final JPAQueryFactory queryFactory;
    private final showroomz.domain.common.AdminDuePolicy duePolicy;

    private static final QOneToOneInquiry inquiry = QOneToOneInquiry.oneToOneInquiry;
    private static final QUsers user = QUsers.users;

    /**
     * 목록 (§17-2) — 접수일시 최신순, 유형 필터 + 작성자·문의 내용 통합 검색.
     *
     * @param userId 작성한 소비자 — 소비자 상세 「1:1 문의 전체 보기」 · 진행 중 칩 「열린 문의」 진입(56 C1). null 이면 전체
     */
    public Page<OneToOneInquiry> search(AdminInquiryStatusFilter statusFilter, CsCategory type,
                                        String keyword, Long userId, Pageable pageable) {
        BooleanBuilder where = createWhere(statusFilter, type, keyword, userId);
        if (statusFilter == AdminInquiryStatusFilter.TO_ANSWER) {
            return searchByDue(where, pageable);
        }

        List<OneToOneInquiry> content = queryFactory
                .selectFrom(inquiry)
                .join(inquiry.user, user).fetchJoin()
                .where(where)
                .orderBy(inquiry.createdAt.desc(), inquiry.id.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = queryFactory
                .select(inquiry.count())
                .from(inquiry)
                .join(inquiry.user, user)
                .where(where)
                .fetchOne();

        return new PageImpl<>(content, pageable, total != null ? total : 0L);
    }

    /** 상세의 ‹ 이전 · 다음 › — 현재 탭·필터의 목록 순서를 따른다 (§17-3) */
    public List<Long> findOrderedIds(AdminInquiryStatusFilter statusFilter, CsCategory type, String keyword,
                                     Long userId) {
        if (statusFilter == AdminInquiryStatusFilter.TO_ANSWER) {
            return toAnswerByDue(createWhere(statusFilter, type, keyword, userId)).stream().map(OneToOneInquiry::getId).toList();
        }
        return queryFactory
                .select(inquiry.id)
                .from(inquiry)
                .join(inquiry.user, user)
                .where(createWhere(statusFilter, type, keyword, userId))
                .orderBy(inquiry.createdAt.desc(), inquiry.id.desc())
                .fetch();
    }

    /**
     * 답변할 문의 — 답변 기한이 이른 순(68 계획 · AJ-26). 기한은 영업일로 계산하고 정지 소명 · 브랜드에 확인을 부탁한 문의는 더 길어 DB 에서
     * 줄 세울 수 없다. 답변을 기다리는 것만이라 많지 않아 모두 읽어 정렬한다. 나머지 탭은 접수 최신순이다.
     */
    private List<OneToOneInquiry> toAnswerByDue(BooleanBuilder where) {
        List<OneToOneInquiry> waiting = queryFactory.selectFrom(inquiry).join(inquiry.user, user).fetchJoin().where(where).fetch();
        Map<Long, java.time.LocalDateTime> dueAt = new java.util.HashMap<>();
        waiting.forEach(i -> dueAt.put(i.getId(), duePolicy.inquiryDueAt(i)));
        return waiting.stream().sorted(java.util.Comparator.comparing((OneToOneInquiry i) -> dueAt.get(i.getId()))
                .thenComparing(OneToOneInquiry::getCreatedAt).thenComparing(OneToOneInquiry::getId)).toList();
    }

    private Page<OneToOneInquiry> searchByDue(BooleanBuilder where, Pageable pageable) {
        List<OneToOneInquiry> all = toAnswerByDue(where);
        int from = (int) Math.min(pageable.getOffset(), all.size());
        return new PageImpl<>(all.subList(from, Math.min(from + pageable.getPageSize(), all.size())), pageable, all.size());
    }

    /** 탭 건수 — 상태 조건만 제외하고 유형·검색어 · 소비자는 그대로 반영한다 */
    public Map<InquiryStatus, Long> countByStatus(CsCategory type, String keyword, Long userId) {
        List<Tuple> rows = queryFactory
                .select(inquiry.status, inquiry.count())
                .from(inquiry)
                .join(inquiry.user, user)
                .where(createWhere(AdminInquiryStatusFilter.ALL, type, keyword, userId))
                .groupBy(inquiry.status)
                .fetch();

        Map<InquiryStatus, Long> counts = new EnumMap<>(InquiryStatus.class);
        for (InquiryStatus status : InquiryStatus.values()) {
            counts.put(status, 0L);
        }
        for (Tuple row : rows) {
            InquiryStatus status = row.get(inquiry.status);
            Long count = row.get(inquiry.count());
            if (status != null) {
                counts.put(status, count != null ? count : 0L);
            }
        }
        return counts;
    }

    private BooleanBuilder createWhere(AdminInquiryStatusFilter statusFilter, CsCategory type, String keyword,
                                       Long userId) {
        BooleanBuilder where = new BooleanBuilder();

        if (userId != null) {
            where.and(inquiry.user.id.eq(userId));
        }
        if (statusFilter != null && statusFilter.getStatus() != null) {
            where.and(inquiry.status.eq(statusFilter.getStatus()));
        }
        if (statusFilter == AdminInquiryStatusFilter.TO_ANSWER) {
            where.and(inquiry.claimId.isNull());
        }
        if (type != null) {
            where.and(inquiry.type.eq(type));
        }
        if (keyword != null && !keyword.isBlank()) {
            String trimmed = keyword.trim();
            BooleanBuilder match = new BooleanBuilder(inquiry.content.containsIgnoreCase(trimmed)
                    .or(user.name.containsIgnoreCase(trimmed))
                    .or(user.nickname.containsIgnoreCase(trimmed)));
            // 휴대폰(전체 번호나 뒤 4자리) · 문의번호 · 주문번호(68 계획 · AJ-26 ③)
            String digits = trimmed.replaceAll("[^0-9]", "");
            if (digits.length() == 4 || digits.length() >= 10) {
                var phone = com.querydsl.core.types.dsl.Expressions.stringTemplate("REPLACE({0}, '-', '')", user.phoneNumber);
                match.or(digits.length() == 4 ? phone.endsWith(digits) : phone.eq(digits));
            }
            Long numbered = inquiryIdOfNumber(trimmed);
            if (numbered != null) {
                match.or(inquiry.id.eq(numbered));
            }
            QOrder order = QOrder.order;
            match.or(inquiry.orderId.in(com.querydsl.jpa.JPAExpressions.select(order.id).from(order)
                    .where(order.orderNumber.equalsIgnoreCase(trimmed))));
            where.and(match);
        }
        return where;
    }

    /**
     * 문의번호 INQ-yyyyMMdd-NNN 의 문의 — 번호는 그날 접수한 문의 가운데 id 순번이다({@code OneToOneInquiryNumber}). 형식이 아니면 null.
     */
    private Long inquiryIdOfNumber(String keyword) {
        var matcher = java.util.regex.Pattern.compile("(?i)^INQ-(\\d{8})-(\\d{1,6})$").matcher(keyword);
        if (!matcher.matches()) {
            return null;
        }
        java.time.LocalDate day;
        try {
            day = java.time.LocalDate.parse(matcher.group(1), java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
        long sequence = Long.parseLong(matcher.group(2));
        if (sequence < 1) {
            return null;
        }
        java.time.LocalDateTime start = showroomz.global.utils.KstDates.startOfDay(day);
        List<Long> ids = queryFactory.select(inquiry.id).from(inquiry)
                .where(inquiry.createdAt.goe(start), inquiry.createdAt.lt(start.plusDays(1)))
                .orderBy(inquiry.id.asc()).offset(sequence - 1).limit(1).fetch();
        return ids.isEmpty() ? null : ids.get(0);
    }
}
