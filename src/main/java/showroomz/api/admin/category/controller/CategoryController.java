package showroomz.api.admin.category.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import showroomz.api.admin.category.DTO.CategoryDto;
import showroomz.api.admin.category.docs.AdminCategoryControllerDocs;
import showroomz.api.admin.category.service.CategoryService;

@RestController
@RequestMapping("/v1/admin")
@RequiredArgsConstructor
public class CategoryController implements AdminCategoryControllerDocs {

    private final CategoryService categoryService;

    @Override
    @PostMapping("/categories")
    public ResponseEntity<CategoryDto.CreateCategoryResponse> createCategory(
            @Valid @RequestBody CategoryDto.CreateCategoryRequest request) {
        CategoryDto.CreateCategoryResponse response = categoryService.createCategory(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    @PatchMapping("/categories/{categoryId}")
    public ResponseEntity<CategoryDto.UpdateCategoryResponse> updateCategory(
            @PathVariable("categoryId") Long categoryId,
            @Valid @RequestBody CategoryDto.UpdateCategoryRequest request) {
        CategoryDto.UpdateCategoryResponse response = categoryService.updateCategory(categoryId, request);
        return ResponseEntity.ok(response);
    }

    @Override
    @PostMapping("/categories/{categoryId}/move-products")
    public ResponseEntity<CategoryDto.MoveProductsResponse> moveProducts(
            @PathVariable("categoryId") Long categoryId,
            @Valid @RequestBody CategoryDto.MoveProductsRequest request) {
        return ResponseEntity.ok(categoryService.moveProducts(categoryId, request.targetCategoryId()));
    }

    @Override
    @DeleteMapping("/categories/{categoryId}")
    public ResponseEntity<?> deleteCategory(@PathVariable("categoryId") Long categoryId) {
        categoryService.deleteCategory(categoryId);
        return ResponseEntity.ok(java.util.Map.of("message", "카테고리가 성공적으로 삭제되었습니다."));
    }

}

