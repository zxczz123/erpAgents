package com.motoparts.erp.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreatePartRequest(
        @NotBlank(message = "partCode 不能为空")
        @Size(max = 64) String partCode,
        @NotBlank(message = "name 不能为空")
        @Size(max = 128) String name,
        @Size(max = 128) String model,
        @Size(max = 255) String specification,
        @Size(max = 16) String unit,
        @NotNull(message = "purchasePrice 不能为空")
        @DecimalMin(value = "0", message = "purchasePrice 不能为负数") BigDecimal purchasePrice,
        @DecimalMin(value = "0", message = "suggestedRetailPrice 不能为负数") BigDecimal suggestedRetailPrice,
        Integer stockWarningValue,
        Long supplierId,
        @Size(max = 64) String category,
        @Size(max = 500) String description
) {
}
