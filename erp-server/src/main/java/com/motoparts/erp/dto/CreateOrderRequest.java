package com.motoparts.erp.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record CreateOrderRequest(
        @NotBlank(message = "orderNumber 不能为空")
        @Size(max = 64) String orderNumber,
        @NotNull(message = "totalAmount 不能为空")
        @DecimalMin(value = "0", message = "totalAmount 不能为负数") BigDecimal totalAmount,
        Integer status,
        @Size(max = 500) String remark,
        @NotEmpty(message = "orderDetail 至少需要一条明细")
        List<@Valid OrderItemRequest> orderDetail
) {

    public record OrderItemRequest(
            @NotNull(message = "partId 不能为空") Long partId,
            @NotNull(message = "quantity 不能为空")
            @Min(value = 1, message = "quantity 必须大于 0") Integer quantity,
            @NotNull(message = "unitPrice 不能为空")
            @DecimalMin(value = "0", message = "unitPrice 不能为负数") BigDecimal unitPrice,
            @Size(max = 255) String remark
    ) {
    }
}
