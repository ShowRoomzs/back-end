package showroomz.domain.member.common.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 회원별 할 일을 종류마다 한 번에 센다(1226 3-10) — 회원 수와 무관하게 종류당 쿼리 하나다. 조건은 호출하는 리더가 준다.
 */
@Repository
public class MemberTodoQueryRepository {

    @PersistenceContext
    private EntityManager em;

    /**
     * @param member  회원 id 식
     * @param id      건 식 — 겹치지 않게 센다
     * @param basis   기한의 기준 시각 식. 가장 이른 값을 읽는다
     * @param source  FROM 부터 WHERE 까지
     * @param members 이 회원들만. null 이면 전부
     * @return [회원 id, 건수, 가장 작은 건 id, 가장 이른 기준 시각]
     */
    public List<Object[]> group(String member, String id, String basis, String source, Collection<Long> members,
                                Map<String, Object> params) {
        if (members != null && members.isEmpty()) {
            return List.of();
        }
        TypedQuery<Object[]> query = em.createQuery("SELECT " + member + ", COUNT(DISTINCT " + id + "), MIN(" + id + "), MIN(" + basis
                + ") " + source + (members == null ? "" : " AND " + member + " IN :members") + " GROUP BY " + member, Object[].class);
        return run(query, members, params);
    }

    /** 건마다 한 줄 — 기한이 두 값 중 이른 쪽이거나, 묶기 전에 자바로 판정해야 하는 종류. */
    public List<Object[]> rows(String select, String member, String source, Collection<Long> members, Map<String, Object> params) {
        if (members != null && members.isEmpty()) {
            return List.of();
        }
        TypedQuery<Object[]> query = em.createQuery("SELECT " + select + " " + source
                + (members == null ? "" : " AND " + member + " IN :members"), Object[].class);
        return run(query, members, params);
    }

    private static List<Object[]> run(TypedQuery<Object[]> query, Collection<Long> members, Map<String, Object> params) {
        params.forEach(query::setParameter);
        if (members != null) {
            query.setParameter("members", members);
        }
        return query.getResultList();
    }
}
