package com.motoparts.erp.dto;

import com.motoparts.erp.domain.OrderDetail;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 订单明细检索视图，带上所属订单的关键字段。 */
public record OrderDetailSearchView(
        Long detailId,
        Long orderId,
        String orderNumber,
        Integer orderStatus,
        LocalDateTime orderTime,
        Long partId,
        String partCode,
        String partName,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal amount,
        String remark
) {

    public static OrderDetailSearchView from(OrderDetail detail) {
        return new OrderDetailSearchView(
                detail.getId(),
                detail.getOrder().getId(),
                detail.getOrder().getOrderNumber(),
                detail.getOrder().getStatus(),
                detail.getOrder().getOrderTime(),
                detail.getPart().getId(),
                detail.getPart().getPartCode(),
                detail.getPart().getName(),
                detail.getQuantity(),
                detail.getUnitPrice(),
                detail.getAmount(),
                detail.getRemark());
    }
}
