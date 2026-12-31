package showroomz.domain.faq.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.cs.type.CsCategory;
import showroomz.domain.faq.entity.Faq;

import java.util.List;

public interface FaqRepository extends JpaRepository<Faq, Long>, FaqRepositoryCustom {

    /** 순서만 바꾼다 — 벌크 UPDATE 라 수정일이 그대로다(68 계획 · AJ-33 ③). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE Faq f SET f.displayOrder = :displayOrder WHERE f.id = :id")
    int updateDisplayOrderOnly(@org.springframework.data.repository.query.Param("id") Long id,
                               @org.springframework.data.repository.query.Param("displayOrder") int displayOrder);

    List<Faq> findAllByIdIn(List<Long> ids);

    long countByCategory(CsCategory category);

    boolean existsByCategoryAndDisplayOrderInAndIdNotIn(CsCategory category, List<Integer> displayOrders, List<Long> ids);
}
