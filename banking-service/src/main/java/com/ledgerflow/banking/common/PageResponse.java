package com.ledgerflow.banking.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {

    public static <T> PageResponse<T> of(List<T> items, int page, int size, long totalItems) {
        return new PageResponse<>(items, page, size, totalItems, (int) ((totalItems + size - 1) / size));
    }

    public static <S, T> PageResponse<T> from(Page<S> page, Function<S, T> mapper) {
        return of(page.map(mapper).getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }
}
