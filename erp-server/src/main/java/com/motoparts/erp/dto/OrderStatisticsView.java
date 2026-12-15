package com.motoparts.erp.dto;

import java.math.BigDecimal;
import java.util.Map;

public record OrderStatisticsView(
        long totalOrders,
        BigDecimal totalAmount,
        Map<Integer, Long> statusCounts,
        Map<Integer, BigDecimal> statusAmounts
) {
}
