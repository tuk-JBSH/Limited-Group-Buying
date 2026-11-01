package com.groupbuying.common.response;

import lombok.Getter;
import org.springframework.data.domain.Page;

import java.util.List;

/*
    §3.3 응답의 data 부분
    data: {
    "content": [ ... ], "pageNumber": 0,
    "pageSize": 20, "totalElements": 1,
    "totalPages": 1, "last": true
    }
 */
@Getter
public class PageResponse<T> {
    private final List<T> content;
    private final int pageNumber;
    private final int pageSize;
    private final long totalElements;
    private final int totalPages;
    private final boolean last;

    private PageResponse(List<T> content, int pageNumber, int pageSize,
                         long totalElements, int totalPages, boolean last) {
        this.content = content;
        this.pageNumber = pageNumber;
        this.pageSize = pageSize;
        this.totalElements = totalElements;
        this.totalPages = totalPages;
        this.last = last;
    }

    public static <T> PageResponse<T> from(Page<?> page, List<T> content) {
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
