package com.luminous.dto.api;

import com.luminous.model.Category;

public record CategoryResponse(Integer id, String name, String description) {

    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getId(), category.getName(), category.getDescription());
    }
}
