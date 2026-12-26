package com.motoparts.erp.dto;

import com.motoparts.erp.domain.OrderDetail;
import com.motoparts.erp.domain.PurchaseOrder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderView(
        Long id,
        String orderNumber,
        BigDecimal totalAmount,
        Integer status,
        String remark,
        LocalDateTime orderTime,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<OrderDetailView> orderDetail
) {

    public static OrderView from(PurchaseOrder order, boolean withDetails) {
        List<OrderDetailView> details = withDetails
                ? order.getOrderDetail().stream().map(OrderDetailView::from).toList()
                : null;
        return new OrderView(
                order.getId(),
                order.getOrderNumber(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getRemark(),
                order.getOrderTime(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                details);
    }

    public record OrderDetailView(
            Long id,
            Long partId,
            String partCode,
            String partName,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal amount,
            String remark
    ) {

        public static OrderDetailView from(OrderDetail detail) {
            return new OrderDetailView(
                    detail.getId(),
                    detail.getPart().getId(),
                    detail.getPart().getPartCode(),
                    detail.getPart().getName(),
                    detail.getQuantity(),
                    detail.getUnitPrice(),
                    detail.getAmount(),
                    detail.getRemark());
        }
    }
}
