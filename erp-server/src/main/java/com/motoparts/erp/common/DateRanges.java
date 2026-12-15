package com.motoparts.erp.common;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 统一解析 MCP 传来的日期参数：支持 yyyy-MM-dd 和 yyyy-MM-ddTHH:mm:ss。 */
public final class DateRanges {

    private static final DateTimeFormatter SPACE_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DateRanges() {
    }

    public static LocalDateTime start(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return parse(value.trim(), false);
    }

    public static LocalDateTime endExclusive(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return parse(value.trim(), true);
    }

    private static LocalDateTime parse(String value, boolean exclusive) {
        if (value.length() <= 10) {
            LocalDate date = LocalDate.parse(value);
            return exclusive ? date.plusDays(1).atStartOfDay() : date.atStartOfDay();
        }
        String normalized = value.contains("T") ? value : value.replace(' ', 'T');
        return LocalDateTime.parse(normalized);
    }
}
