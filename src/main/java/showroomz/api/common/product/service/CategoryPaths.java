package showroomz.api.common.product.service;

import showroomz.domain.category.entity.Category;

import java.util.LinkedList;
import java.util.List;

/** 카테고리 경로 이름(대 › 중 › 소). */
public final class CategoryPaths {

    private CategoryPaths() {
    }

    public static List<String> names(Category category) {
        LinkedList<String> names = new LinkedList<>();
        for (Category c = category; c != null; c = c.getParent()) {
            names.addFirst(c.getName());
        }
        return names;
    }
}
