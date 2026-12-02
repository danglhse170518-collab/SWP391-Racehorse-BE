package com.rtms.response;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/** Stable JSON shape for paged lists, so the frontend does not depend on Spring's Page format. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {

    /** page is 0-based, as in Spring Data. */
    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(page.getContent().stream().map(mapper).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
