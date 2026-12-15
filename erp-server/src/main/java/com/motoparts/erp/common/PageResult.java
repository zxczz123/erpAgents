package com.motoparts.erp.common;

import org.springframework.data.domain.Page;

import java.util.List;

/** 分页结构，字段与 MCP 工具文档一致：records/total/current/size/pages。 */
public record PageResult<T>(List<T> records, long total, long current, long size, long pages) {

    public static <E, T> PageResult<T> of(Page<E> page, List<T> records) {
        return new PageResult<>(records, page.getTotalElements(), page.getNumber() + 1L,
                page.getSize(), page.getTotalPages());
    }

    public static <T> PageResult<T> of(List<T> records, long total, long current, long size) {
        long pages = size <= 0 ? 0 : (total + size - 1) / size;
        return new PageResult<>(records, total, current, size, pages);
    }
}
