package showroomz.api.seller.category.service;

import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.category.DTO.CategoryDto;
import showroomz.domain.category.entity.Category;
import showroomz.domain.category.repository.CategoryRepository;
import showroomz.domain.category.service.CategoryHierarchyService;

import java.util.List;

@Service("sellerCategoryService")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryHierarchyService categoryHierarchyService;

    /**
     * 전체 카테고리 목록 조회
     * 판매자가 상품 등록 시 고를 수 있는 카테고리 — 옛 카테고리는 빼고, 소분류에는 고시 양식을 붙인다(64 설계서 5절).
     */
    public List<CategoryDto.CategoryResponse> getAllCategories() {
        List<Category> all = categoryRepository.findAll();
        Set<Long> parents = all.stream().filter(c -> c.getParent() != null)
                .map(c -> c.getParent().getCategoryId()).collect(Collectors.toSet());
        return all.stream()
                .filter(category -> !category.isLegacy())
                .sorted(Comparator.comparing((Category c) -> c.getOrder() == null ? Integer.MAX_VALUE : c.getOrder())
                        .thenComparing(Category::getCategoryId))
                .map(category -> convertToResponse(category, !parents.contains(category.getCategoryId())))
                .toList();
    }

    /**
     * Category 엔티티를 CategoryResponse DTO로 변환
     */
    private CategoryDto.CategoryResponse convertToResponse(Category category, boolean leaf) {
        return CategoryDto.CategoryResponse.builder()
                .categoryId(category.getCategoryId())
                .name(category.getName())
                .order(category.getOrder())
                .iconUrl(category.getIconUrl())
                .parentId(category.getParent() != null ? category.getParent().getCategoryId() : null)
                .notice(!leaf ? null : new CategoryDto.NoticeInfo(category.noticeTypeOrDefault(),
                        category.noticeTypeOrDefault().getLabel(), category.getAlternativeNoticeType(),
                        category.getNoticeGuide(), category.getNoticeExtraRule()))
                .build();
    }
    
    /**
     * 특정 카테고리 ID의 모든 하위 카테고리 ID 리스트를 재귀적으로 조회
     * (자신 포함)
     * @param categoryId 카테고리 ID
     * @return 자신과 모든 하위 카테고리 ID 리스트
     */
    public List<Long> getAllSubCategoryIds(Long categoryId) {
        return categoryHierarchyService.getAllSubCategoryIds(categoryId);
    }
}
