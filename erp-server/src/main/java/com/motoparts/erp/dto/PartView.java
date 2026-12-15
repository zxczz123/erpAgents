package com.motoparts.erp.dto;

import com.motoparts.erp.domain.Part;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PartView(
        Long id,
        String partCode,
        String name,
        String model,
        String specification,
        String unit,
        BigDecimal purchasePrice,
        BigDecimal suggestedRetailPrice,
        Integer stockWarningValue,
        Long supplierId,
        String category,
        String description,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static PartView from(Part part) {
        return new PartView(
                part.getId(),
                part.getPartCode(),
                part.getName(),
                part.getModel(),
                part.getSpecification(),
                part.getUnit(),
                part.getPurchasePrice(),
                part.getSuggestedRetailPrice(),
                part.getStockWarningValue(),
                part.getSupplierId(),
                part.getCategory(),
                part.getDescription(),
                part.getCreatedAt(),
                part.getUpdatedAt());
    }
}
