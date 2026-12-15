package com.motoparts.erp.dto;

import com.motoparts.erp.domain.Supplier;

import java.time.LocalDateTime;

public record SupplierView(
        Long id,
        String supplierCode,
        String name,
        String contactPerson,
        String phone,
        String email,
        String address,
        String creditRating,
        Integer status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static SupplierView from(Supplier supplier) {
        return new SupplierView(
                supplier.getId(),
                supplier.getSupplierCode(),
                supplier.getName(),
                supplier.getContactPerson(),
                supplier.getPhone(),
                supplier.getEmail(),
                supplier.getAddress(),
                supplier.getCreditRating(),
                supplier.getStatus(),
                supplier.getCreatedAt(),
                supplier.getUpdatedAt());
    }
}
