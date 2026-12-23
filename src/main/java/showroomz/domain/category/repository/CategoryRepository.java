package showroomz.domain.category.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import showroomz.domain.category.entity.Category;

import java.util.List;
import java.util.Optional;

@Repository
public interface CategoryRepository extends JpaRepository<Category, Long> {
    Optional<Category> findByCategoryId(Long categoryId);
    Optional<Category> findByName(String name);
    boolean existsByName(String name);
    /** 같은 부모 아래 같은 이름 — 다른 중분류에는 같은 소분류 이름이 있을 수 있다(로션 · 샴푸). 옛 목록은 보지 않는다. */
    @Query("select count(c) > 0 from Category c where c.name = :name and c.legacy = false "
            + "and ((:parentId is null and c.parent is null) or c.parent.categoryId = :parentId)")
    boolean existsByNameInParent(@Param("name") String name, @Param("parentId") Long parentId);

    boolean existsByParent(Category parent);

    List<Category> findByParent(Category parent);

    @Query("select c.categoryId as id, c.parent.categoryId as parentId from Category c")
    List<CategoryIdParentId> findAllIdWithParentId();

    interface CategoryIdParentId {
        Long getId();
        Long getParentId();
    }
}

