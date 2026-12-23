package showroomz.domain.filter.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.filter.entity.CategoryFilter;

import java.util.List;

public interface CategoryFilterRepository extends JpaRepository<CategoryFilter, Long> {
    List<CategoryFilter> findByCategory_CategoryId(Long categoryId);

    /** 필터가 걸린 카테고리 — 목록 조회가 카테고리마다 질의하지 않게 거른다. */
    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT cf.category.categoryId FROM CategoryFilter cf")
    java.util.Set<Long> findCategoryIdsWithFilters();
    void deleteByFilter_Id(Long filterId);
    void deleteByCategory_CategoryId(Long categoryId);
}
